package com.ninecsdev.wallpaperchanger.logic.delivery

import android.app.WallpaperManager
import android.content.Context
import com.ninecsdev.wallpaperchanger.util.Log
import com.ninecsdev.wallpaperchanger.data.WallpaperRepository
import com.ninecsdev.wallpaperchanger.data.local.AppDataStore
import com.ninecsdev.wallpaperchanger.logic.rotation.RotationSlotResolver
import com.ninecsdev.wallpaperchanger.data.local.WallpaperRecordStore
import com.ninecsdev.wallpaperchanger.logic.atmosphere.AtmosphereDelivery
import com.ninecsdev.wallpaperchanger.logic.atmosphere.WallpaperModeResolver
import com.ninecsdev.wallpaperchanger.logic.render.WallpaperRenderer
import com.ninecsdev.wallpaperchanger.model.RotationSlot
import com.ninecsdev.wallpaperchanger.model.WallpaperImage
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperDestination
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperMode
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperScreen
import com.ninecsdev.wallpaperchanger.model.enums.screens
import com.ninecsdev.wallpaperchanger.util.Bitmaps
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Named for when the image lands, so callers never need to know the modes. [SHOWN]: on screen now,
 * advance the rotation. [DEFERRED]: shown later or held, do NOT advance until the delivery channel
 * confirms. [ALREADY_LIVE]: that image is already on screen; advancing would burn the image being prepared.
 */
enum class DeliveryOutcome { SHOWN, DEFERRED, ALREADY_LIVE, FAILED }

/**
 * Mode-aware router. In effective atmosphere mode it must never call setStream: that would
 * replace the live wallpaper and end the mode. Effective mode is resolved on every call, so a stale
 * ATMOSPHERE desire with the engine unset still takes the static path.
 */
@Singleton
class WallpaperDelivery @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val appDataStore: AppDataStore,
    private val wallpaperRecordStore: WallpaperRecordStore,
    private val repository: WallpaperRepository,
    private val wallpaperBuffer: WallpaperBuffer,
    private val renderer: WallpaperRenderer,
    private val wallpaperModeResolver: WallpaperModeResolver,
    private val atmosphereDelivery: AtmosphereDelivery,
    private val rotationSlotResolver: RotationSlotResolver
) {
    private companion object {
        const val TAG = "WallpaperDelivery"
    }

    /**
     * The desired-but-not-effective mismatch is legitimate, but it is also what a stale or failed
     * liveness read looks like, in which case the static write silently evicts our live wallpaper.
     * The two are indistinguishable from inside, so this logs.
     */
    private suspend fun warnIfDesiringAtmosphere(path: String) {
        if (appDataStore.getWallpaperMode() != WallpaperMode.ATMOSPHERE) return

        Log.w(
            TAG,
            "$path: atmosphere is desired but the engine does not read as the system wallpaper; " +
                "taking the static path, which replaces the engine if it was in fact live."
        )
    }

    /** The global default wallpaper, on the screens that rotate. */
    suspend fun applyDefaultWallpaper(): Boolean {
        val defaultWallpaper = repository.getDefaultWallpaper() ?: return false
        return applyWallpaper(defaultWallpaper, rotationSlotResolver.effectiveDestination())
    }

    /** Puts an image from outside the rotation on [address]; in effective atmosphere the engine takes it, whatever the address. */
    // TODO tests: see vault note tests/Atmosphere Delivery Tests.md
    suspend fun applyWallpaper(wallpaper: WallpaperImage, address: WallpaperDestination): Boolean = withContext(Dispatchers.IO) {
        if (!wallpaper.isAvailable) return@withContext false

        val cropRule = repository.cropRuleFor(wallpaper)

        if (wallpaperModeResolver.effectiveMode() == WallpaperMode.ATMOSPHERE) {
            // Goes through the engine: setStream would evict it and end the mode
            val render = renderer.renderForAtmosphere(wallpaper, cropRule) ?: return@withContext false

            return@withContext try {
                atmosphereDelivery.deliverRender(render, wallpaper.id).also { delivered ->
                    if (delivered) Log.i(TAG, "Applied wallpaper ${wallpaper.id} through atmosphere source.")
                }
            } finally {
                render.bitmap.recycle()
            }
        }

        warnIfDesiringAtmosphere("applyWallpaper")

        var unshaded: ByteArray? = null
        val rendered = renderer.renderForStatic(
            wallpaper,
            cropRule,
            onLock = address != WallpaperDestination.HOME,
            beforeShade = if (address == WallpaperDestination.BOTH) { clean -> unshaded = Bitmaps.encodeForWallpaper(clean) } else null
        ) ?: return@withContext false

        return@withContext try {
            val encoded = Bitmaps.encodeForWallpaper(rendered)
            if (encoded == null) {
                Log.e(TAG, "Could not encode wallpaper ${wallpaper.id} for $address.")
                return@withContext false
            }

            val home = unshaded
            val writes = if (home == null) listOf(encoded to address.toFlags())
            else listOf(encoded to WallpaperManager.FLAG_LOCK, home to WallpaperManager.FLAG_SYSTEM)
            val manager = WallpaperManager.getInstance(appContext)
            // the system refused and setStream failed
            if (!writes.all { (bytes, flags) -> manager.setStream(ByteArrayInputStream(bytes), null, true, flags) != 0 }) {
                Log.e(TAG, "The system refused wallpaper ${wallpaper.id} for $address.")
                return@withContext false
            }

            wallpaperRecordStore.setAppliedWallpaperId(address.screens, wallpaper.id)

            Log.i(TAG, "Applied wallpaper ${wallpaper.id} to $address.")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to apply wallpaper ${wallpaper.id} to $address", e)
            false
        } finally {
            rendered.recycle()
        }
    }

    /** Applies the image prepared for [slot] to the screens it writes. */
    // TODO tests: see vault note tests/Atmosphere Delivery Tests.md
    suspend fun applyBufferWallpaper(slot: RotationSlot): DeliveryOutcome = withContext(Dispatchers.IO) {
        if (wallpaperModeResolver.effectiveMode() == WallpaperMode.ATMOSPHERE) {
            // Keyed on ids rather than on timing: an unknown buffer id (null, written while a refill
            // is in flight) never matches, so this can never decide to sit out forever.
            val record = wallpaperRecordStore.snapshot()
            val bufferedId = record.of(WallpaperScreen.LOCK).bufferedWallpaperId
            if (bufferedId != null && bufferedId == record.liveAtmosphereWallpaperId) {
                Log.i(TAG, "Buffered image $bufferedId is already live; not delivering or advancing.")
                return@withContext DeliveryOutcome.ALREADY_LIVE
            }

            // A copy plus a reload broadcast, never setStream (that would replace the live wallpaper).
            // Shown later or held, hence DEFERRED
            val delivered = atmosphereDelivery.deliverPrepared(slot.collectionId)
            return@withContext if (delivered) {
                DeliveryOutcome.DEFERRED
            } else {
                DeliveryOutcome.FAILED
            }
        }

        warnIfDesiringAtmosphere("applyBufferWallpaper")
        val destination = slot.address
        try {
            val manager = WallpaperManager.getInstance(appContext)
            val record = wallpaperRecordStore.snapshot()
            val buffered = record.of(slot.screen)
            val bufferedId = buffered.bufferedWallpaperId

            // A one-image collection prepares the render it last applied. While nobody has written
            // those screens since, it is on them already: shown, with nothing to write.
            val alreadyApplied = buffered.bufferedRenderKey != null && destination.screens.all { screen ->
                val applied = record.of(screen)
                applied.appliedRenderKey == buffered.bufferedRenderKey && applied.appliedPlatformId == manager.getWallpaperId(screen.flag)
            }
            if (alreadyApplied) {
                Log.i(TAG, "The prepared image is already on $destination; nothing to write.")
                return@withContext DeliveryOutcome.SHOWN
            }

            val prepared = wallpaperBuffer.openPrepared(slot.screen) ?: return@withContext DeliveryOutcome.FAILED
            // Lock first: once the lock screen has its own image, the home write leaves it alone
            val unshadedHome = if (destination == WallpaperDestination.BOTH) wallpaperBuffer.openUnshadedHome() else null
            val writes = if (unshadedHome == null) listOf(prepared to destination.toFlags())
            else listOf(prepared to WallpaperManager.FLAG_LOCK, unshadedHome to WallpaperManager.FLAG_SYSTEM)

            // The platform write and our record of it are one step
            val written = withContext(NonCancellable) {
                val ok = try {
                    writes.all { (stream, flags) -> manager.setStream(stream, null, true, flags) != 0 }
                } finally {
                    writes.forEach { (stream, _) -> stream.close() }
                }

                if (ok) {
                    wallpaperRecordStore.setAppliedWallpaperId(
                        screens = destination.screens,
                        wallpaperId = bufferedId,
                        renderKey = buffered.bufferedRenderKey,
                        platformIds = destination.screens.associateWith { manager.getWallpaperId(it.flag) }
                    )
                }
                ok
            }

            // the system refused and setStream failed
            if (!written) {
                Log.e(TAG, "The system refused prepared wallpaper $bufferedId for $destination.")
                return@withContext DeliveryOutcome.FAILED
            }

            Log.i(TAG, "Applied prepared wallpaper $bufferedId to $destination.")
            DeliveryOutcome.SHOWN
        } catch (e: Exception) {
            Log.e(TAG, "Failed to stream the prepared image to $destination", e)
            DeliveryOutcome.FAILED
        }
    }

    private val WallpaperScreen.flag: Int
        get() = if (this == WallpaperScreen.LOCK) WallpaperManager.FLAG_LOCK else WallpaperManager.FLAG_SYSTEM

    private fun WallpaperDestination.toFlags(): Int = when (this) {
        WallpaperDestination.LOCK -> WallpaperManager.FLAG_LOCK
        WallpaperDestination.HOME -> WallpaperManager.FLAG_SYSTEM
        // As WallpaperManager checks the bits we do an OR to activate both (01 or 10 = 11)
        WallpaperDestination.BOTH -> WallpaperManager.FLAG_LOCK or WallpaperManager.FLAG_SYSTEM
    }
}
