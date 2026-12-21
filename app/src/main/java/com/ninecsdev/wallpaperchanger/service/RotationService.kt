package com.ninecsdev.wallpaperchanger.service

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import com.ninecsdev.wallpaperchanger.util.Log
import com.ninecsdev.wallpaperchanger.data.WallpaperRepository
import com.ninecsdev.wallpaperchanger.data.local.AppDataStore
import com.ninecsdev.wallpaperchanger.logic.atmosphere.WallpaperModeResolver
import com.ninecsdev.wallpaperchanger.logic.lifecycle.ServiceLifecycle
import com.ninecsdev.wallpaperchanger.logic.lifecycle.ServiceLifecycleTracker
import com.ninecsdev.wallpaperchanger.logic.rotation.RotationCoordinator
import com.ninecsdev.wallpaperchanger.logic.rotation.Magazine
import com.ninecsdev.wallpaperchanger.logic.rotation.RotationOutcome
import com.ninecsdev.wallpaperchanger.logic.rotation.RotationScheduler
import com.ninecsdev.wallpaperchanger.logic.rotation.RotationSlotResolver
import com.ninecsdev.wallpaperchanger.logic.atmosphere.protocol.AtmosphereProtocol
import com.ninecsdev.wallpaperchanger.model.LifecycleVerdict
import com.ninecsdev.wallpaperchanger.model.ServiceIntent
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds
import javax.inject.Inject

/** Foreground service that keeps the rotation triggers ([ScreenStateReceiver], the scheduler) and the notification alive. */
@AndroidEntryPoint
class RotationService : Service() {

    private val tag = "RotationService"
    @Inject lateinit var notificationHelper: NotificationHelper
    @Inject lateinit var repository: WallpaperRepository
    @Inject lateinit var magazine: Magazine
    @Inject lateinit var lifecycleTracker: ServiceLifecycleTracker
    @Inject lateinit var serviceLifecycle: ServiceLifecycle
    @Inject lateinit var appDataStore: AppDataStore
    @Inject lateinit var rotationCoordinator: RotationCoordinator
    @Inject lateinit var rotationScheduler: RotationScheduler
    @Inject lateinit var rotationSlotResolver: RotationSlotResolver
    @Inject lateinit var wallpaperModeResolver: WallpaperModeResolver

    private var screenStateReceiver: BroadcastReceiver? = null
    private var atmosphereDisplayedReceiver: BroadcastReceiver? = null
    private var notificationJob: Job? = null
    private var switchJob: Job? = null
    private var stopJob: Job? = null
    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    companion object {
        const val ACTION_STOP_SERVICE = "com.ninecsdev.wallpaperchanger.ACTION_STOP_SERVICE"
    }

    override fun onCreate() {
        super.onCreate()
        lifecycleTracker.markAlive()
        Log.d(tag, "Service Created")
        notificationHelper.createChannel()
        startLifecycleActionCollector()
        registerAtmosphereDisplayedReceiver()
    }

    private fun startLifecycleActionCollector() {
        serviceScope.launch { serviceLifecycle.lifecycleActions.collect(::applyLifecycleAction) }
    }

    private fun applyLifecycleAction(action: LifecycleVerdict) {
        when (action) {
            is LifecycleVerdict.RunActive -> {
                Log.i(tag, "Engine active")
                startRotationTriggers()
            }
            // A pause suspends rotation and leaves the screen as it is.
            is LifecycleVerdict.RunPaused -> {
                Log.i(tag, "Engine paused")
                stopRotationTriggers()
            }
            is LifecycleVerdict.RunPausedQuiet -> {
                Log.i(tag, "Engine paused (Do Not Disturb)")
                stopRotationTriggers()
            }
            is LifecycleVerdict.Abort -> handleStopCommand()
            // A stop under way ends the service itself
            is LifecycleVerdict.Rejected -> Log.i(tag, "Rotation triggers not armed: ${action.reason}")
            LifecycleVerdict.Accepted, LifecycleVerdict.NoChange -> Unit
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            startForeground(
                NotificationHelper.NOTIFICATION_ID,
                notificationHelper.build(requireNotNull(notificationHelper.textFor(NotificationContent.Initializing)))
            )
        } catch (e: Exception) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                e is ForegroundServiceStartNotAllowedException) {
                Log.w(tag, "Cannot start foreground: app not exempted from battery optimization.", e)
                stopSelf()
                return START_NOT_STICKY
            }
            throw e
        }

        if (intent?.action == ACTION_STOP_SERVICE) {
            handleStopCommand()
            return START_NOT_STICKY
        }

        serviceScope.launch {
            val startup = serviceLifecycle.onIntent(
                ServiceIntent.ServiceStarting(
                    hasActiveCollection = repository.getLockCollection() != null,
                    policy = appDataStore.getBatterySaverPolicy()
                )
            )

            when (startup) {
                is LifecycleVerdict.Rejected -> {
                    Log.w(tag, "Start refused: ${startup.reason}")
                    // A stop under way ends the service itself, once its revert is done
                    if (stopJob == null) stopSelf()
                    return@launch
                }
                is LifecycleVerdict.Abort -> {
                    Log.w(tag, "Abort startup: nothing to rotate, or Battery Saver forbids it.")
                    handleStopCommand()
                    return@launch
                }
                LifecycleVerdict.RunActive, LifecycleVerdict.RunPaused, LifecycleVerdict.RunPausedQuiet,
                LifecycleVerdict.Accepted, LifecycleVerdict.NoChange -> Unit
            }

            // Blocks until the first buffer is prepared, so Running is only reported once a wallpaper is ready to apply.
            magazine.start(serviceScope)
            Log.i(
                tag,
                "Rotation ready: " + rotationSlotResolver.current().joinToString { "${it.address} from collection ${it.collectionId}" } +
                    ", ${appDataStore.getRotationPolicy()}, mode ${appDataStore.getWallpaperMode()} " +
                    "(effective ${wallpaperModeResolver.effectiveMode()}), zoom fix ${appDataStore.getWallpaperZoomFix()}"
            )

            startNotificationCollector()
            // Outlives a pause: a switch is the user asking, so it shows even when rotation is paused
            startSwitchCollector()

            // Re-asks: the engine took seconds to come up and Battery Saver may have arrived meanwhile.
            applyLifecycleAction(serviceLifecycle.onIntent(ServiceIntent.EngineReady))
        }

        return START_STICKY
    }

    // TODO tests: see vault note tests/Notification Rendering Tests.md
    private fun startNotificationCollector() {
        notificationJob?.cancel()
        notificationJob = serviceScope.launch {
            combine(
                serviceLifecycle.lifecycleIntent,
                rotationSlotResolver.slots,
                repository.getAllCollections()
            ) { state, slots, collections ->
                notificationContentFor(state, slots.mapNotNull { slot -> collections.find { it.id == slot.collectionId } })
            }
                .map { notificationHelper.textFor(it) }
                .distinctUntilChanged()
                .collect { text -> text?.let(notificationHelper::post) }
        }
    }

    private fun handleStopCommand() {
        if (serviceLifecycle.onIntent(ServiceIntent.TeardownBegan) is LifecycleVerdict.NoChange) return
        Log.i(tag, "Stopping service via command.")
        // Stops a late notify() from outliving stopForeground(STOP_FOREGROUND_REMOVE) as an
        // undismissable notification with no service behind it.
        notificationJob?.cancel()
        stopRotationTriggers()
        switchJob?.cancel()

        stopJob = serviceScope.launch {
            revertToDefaultIfRequested()
            stopSelf()
        }
    }

    /** Non-cancellable so a scope teardown cannot leave the last rotated image standing. */
    private suspend fun revertToDefaultIfRequested() {
        withContext(NonCancellable) {
            if (appDataStore.shouldRevertToDefault()) rotationCoordinator.revertToDefault()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.i(tag, "Service Destroyed. Cleaning up.")

        stopRotationTriggers()
        atmosphereDisplayedReceiver?.let { unregisterReceiver(it) }

        // Cancel the scope first so the engine's collector stops before its state is cleared.
        serviceScope.cancel()
        magazine.clearMagazine()
        stopForeground(STOP_FOREGROUND_REMOVE)

        lifecycleTracker.markDead()
        serviceLifecycle.onIntent(ServiceIntent.TeardownFinished)
    }

    private fun startRotationTriggers() {
        if (screenStateReceiver != null) return

        val receiver = ScreenStateReceiver(serviceScope)
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        registerReceiver(receiver, filter, RECEIVER_NOT_EXPORTED)
        screenStateReceiver = receiver

        rotationScheduler.setScreenOn((getSystemService(POWER_SERVICE) as PowerManager).isInteractive)
        rotationScheduler.start(serviceScope)
    }

    private fun startSwitchCollector() {
        switchJob?.cancel()
        switchJob = serviceScope.launch(Dispatchers.IO) {
            // Slots that were ready when the service started are not switches
            var previous = magazine.readySlots.first()
            magazine.readySlots.collect { ready ->
                val switched = ready - previous
                previous = ready

                for (slot in switched) {
                    // Detached like the scheduler's rotation: a pause cancels the wait, never a half-done apply
                    while (serviceScope.async { rotationCoordinator.applySwitch(slot) }.await() == RotationOutcome.ALREADY_RUNNING) {
                        delay(RotationCoordinator.ALREADY_RUNNING_RETRY_DELAY_MS.milliseconds)
                    }
                }
            }
        }
    }

    /**
     * Hands the engine's "delivered image was shown" signal to [RotationCoordinator]. Display is
     * asynchronous and may never happen, so advancement waits for this confirmation.
     */
    private fun registerAtmosphereDisplayedReceiver() {
        if (atmosphereDisplayedReceiver != null) return

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                serviceScope.launch { rotationCoordinator.confirmDeferredDisplay() }
            }
        }
        registerReceiver(
            receiver,
            IntentFilter(AtmosphereProtocol.ACTION_DISPLAYED),
            RECEIVER_NOT_EXPORTED
        )
        atmosphereDisplayedReceiver = receiver
    }

    private fun stopRotationTriggers() {
        rotationScheduler.stop()

        val receiver = screenStateReceiver ?: return
        unregisterReceiver(receiver)
        screenStateReceiver = null
    }

    override fun onBind(intent: Intent): IBinder? = null
}
