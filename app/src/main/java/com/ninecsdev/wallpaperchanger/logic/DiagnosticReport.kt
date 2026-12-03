package com.ninecsdev.wallpaperchanger.logic

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.DocumentsContract
import androidx.core.app.NotificationManagerCompat
import com.ninecsdev.wallpaperchanger.data.WallpaperRepository
import com.ninecsdev.wallpaperchanger.data.local.AppDataStore
import com.ninecsdev.wallpaperchanger.logic.rotation.effectiveDestination
import com.ninecsdev.wallpaperchanger.data.source.WallpaperSources
import com.ninecsdev.wallpaperchanger.logic.atmosphere.WallpaperModeResolver
import com.ninecsdev.wallpaperchanger.logic.lifecycle.ServiceLifecycle
import com.ninecsdev.wallpaperchanger.model.WallpaperCollection
import com.ninecsdev.wallpaperchanger.util.Log
import com.ninecsdev.wallpaperchanger.util.LogFile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

/** A plain-text bug report: the app's state, its recent process exits, its own log and its logcat, saved wherever the user picks. */
@Singleton
class DiagnosticReport @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val appDataStore: AppDataStore,
    private val repository: WallpaperRepository,
    private val wallpaperSources: WallpaperSources,
    private val serviceLifecycle: ServiceLifecycle,
    private val wallpaperModeResolver: WallpaperModeResolver
) {
    companion object {
        private const val TAG = "DiagnosticReport"
        const val MIME_TYPE = "text/plain"
        private const val EXIT_HISTORY = 10

        fun suggestedFileName(): String = "nwall-diagnostics-${ZonedDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))}.txt"
    }

    /** Returns false if the report could not be written, after removing the empty document the picker created. */
    suspend fun write(target: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            val output = appContext.contentResolver.openOutputStream(target) ?: throw IOException("Could not open $target")
            output.buffered().use { out ->
                out.write(header(ZonedDateTime.now()).toByteArray())
                out.write("==== App log ====\n".toByteArray())
                LogFile.copyTo(out)
                out.write("\n==== Logcat ====\n".toByteArray())
                dumpLogcat(out)
            }
            true
        } catch (e: IOException) {
            Log.e(TAG, "Could not write the diagnostic report", e)
            try {
                DocumentsContract.deleteDocument(appContext.contentResolver, target)
            } catch (cleanup: Exception) {
                Log.w(TAG, "Could not remove the partial report", cleanup)
            }
            false
        }
    }

    private suspend fun header(now: ZonedDateTime): String {
        val packageInfo = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
        val power = appContext.getSystemService(PowerManager::class.java)
        val activity = appContext.getSystemService(ActivityManager::class.java)
        val lock = repository.getLockCollection()
        val home = repository.getHomeCollection()
        val mediaAccess = when {
            wallpaperSources.hasPartialMediaAccess() -> "partial"
            wallpaperSources.hasMediaAccess() -> "full"
            else -> "none"
        }
        val destination = appDataStore.getWallpaperDestination()


        return buildString {
            appendLine("NWall diagnostics")
            appendLine("Generated: ${now.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)}")
            appendLine("App: ${packageInfo.versionName} (${packageInfo.longVersionCode})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), build ${Build.DISPLAY}")
            appendLine("Service: ${serviceLifecycle.serviceState.value ?: "unresolved"}")
            appendLine("Wallpaper mode: desired ${appDataStore.getWallpaperMode()}, effective ${wallpaperModeResolver.effectiveMode()}")
            appendLine("Destination: set $destination, effective ${effectiveDestination(destination, lock?.id, home?.id)}")
            appendLine("Zoom fix: ${appDataStore.getWallpaperZoomFix()}")
            appendLine("Clock shade: ${appDataStore.getClockShade()}")
            appendLine("Rotation: ${appDataStore.getRotationPolicy()}")
            appendLine("Battery saver policy: ${appDataStore.getBatterySaverPolicy()}, skip on DND: ${appDataStore.getSkipOnDnd()}")
            appendLine("Battery optimization exempt: ${power.isIgnoringBatteryOptimizations(appContext.packageName)}")
            appendLine("Background restricted: ${activity.isBackgroundRestricted}")
            appendLine("Notifications enabled: ${NotificationManagerCompat.from(appContext).areNotificationsEnabled()}")
            appendLine("Media access: $mediaAccess")
            // Named per screen whenever they differ; in effective atmosphere only the lock collection rotates
            if (lock?.id == home?.id) {
                appendLine("Active collection: ${describe(lock)}")
            } else {
                appendLine("Lock collection: ${describe(lock)}")
                appendLine("Home collection: ${describe(home)}")
            }
            appendLine()
            append(exitHistory(activity))
            appendLine()
        }
    }

    /** Why the process last died is what a log cannot say: a dead process writes nothing. */
    private fun exitHistory(activity: ActivityManager): String = buildString {
        val exits = activity.getHistoricalProcessExitReasons(appContext.packageName, 0, EXIT_HISTORY)
        appendLine(if (exits.isEmpty()) "Process exits: none on record" else "Process exits, newest first:")
        exits.forEach { exit ->
            val at = Instant.ofEpochMilli(exit.timestamp).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
            append("  $at ${reasonName(exit.reason)}, status ${exit.status}, importance ${exit.importance}")
            appendLine(exit.description?.let { ": $it" }.orEmpty())
        }
    }

    // The two newest reasons are compile-time constants, so naming them is safe below their API level
    @SuppressLint("InlinedApi")
    private fun reasonName(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
        ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
        ApplicationExitInfo.REASON_CRASH -> "CRASH"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
        ApplicationExitInfo.REASON_ANR -> "ANR"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INITIALIZATION_FAILURE"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "PERMISSION_CHANGE"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQUESTED"
        ApplicationExitInfo.REASON_USER_STOPPED -> "USER_STOPPED"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCY_DIED"
        ApplicationExitInfo.REASON_FREEZER -> "FREEZER"
        ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE -> "PACKAGE_STATE_CHANGE"
        ApplicationExitInfo.REASON_PACKAGE_UPDATED -> "PACKAGE_UPDATED"
        else -> "reason $reason"
    }

    private suspend fun describe(collection: WallpaperCollection?): String {
        if (collection == null) return "none"
        val images = repository.getImagesForCollection(collection.id).first()
        val bySource = images.groupingBy { it.sourceType }.eachCount().entries.joinToString { "${it.key} ${it.value}" }
        return "${collection.type}, ${images.size} images, ${images.count { !it.isAvailable }} unavailable ($bySource)"
    }

    // An app may read its own log lines without any permission. Kept beside the app log for the crash
    // buffer and for what the platform and the libraries log under this uid
    private fun dumpLogcat(out: OutputStream) {
        try {
            val process = ProcessBuilder("logcat", "-d", "-v", "threadtime", "-b", "main,system,crash")
                .redirectErrorStream(true)
                .start()
            process.inputStream.bufferedReader().forEachLine { out.write("${LogFile.redact(it)}\n".toByteArray()) }
            process.waitFor()
        } catch (e: IOException) {
            out.write("Logcat unavailable: $e\n".toByteArray())
        }
    }
}
