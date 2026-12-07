package com.ninecsdev.wallpaperchanger.logic.delivery

import android.content.Context
import android.graphics.Bitmap
import com.ninecsdev.wallpaperchanger.util.Log
import com.ninecsdev.wallpaperchanger.data.local.WallpaperRecordStore
import com.ninecsdev.wallpaperchanger.logic.atmosphere.WallpaperModeResolver
import com.ninecsdev.wallpaperchanger.logic.atmosphere.protocol.AtmosphereSource
import com.ninecsdev.wallpaperchanger.logic.render.WallpaperRenderer
import com.ninecsdev.wallpaperchanger.logic.rotation.RotationSlotResolver
import com.ninecsdev.wallpaperchanger.model.WallpaperImage
import com.ninecsdev.wallpaperchanger.model.enums.CropRule
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperDestination
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperMode
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperScreen
import com.ninecsdev.wallpaperchanger.util.Bitmaps
import com.ninecsdev.wallpaperchanger.util.writeAtomically
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

sealed class BufferPreparationResult {
    object Success : BufferPreparationResult()

    /**
     * [definitive]: the source is provably gone (deleted, permission revoked), so the file is marked
     * unavailable; otherwise the image is just skipped this rotation.
     */
    data class Failure(val definitive: Boolean) : BufferPreparationResult()
}

/**
 * Owns what is prepared for each screen's next rotation; a rotation that writes both screens prepares
 * on the lock screen's. There only one shape exists at a time (a WebP buffer for static, a staged
 * container with seeds for atmosphere), so which file exists records which mode prepared it. The home
 * screen's is always a WebP buffer, since only the lock screen's rotation feeds the engine. A static
 * buffer for both screens that carries the clock shade comes with a copy without it for the home screen.
 */
@Singleton
class WallpaperBuffer @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val wallpaperRecordStore: WallpaperRecordStore,
    private val modeResolver: WallpaperModeResolver,
    private val renderer: WallpaperRenderer,
    private val rotationSlotResolver: RotationSlotResolver
) {
    private companion object {
        const val TAG = "WallpaperBuffer"
        const val COMPRESSION_QUALITY = 95 // Quality left high as only 1 image per screen will exist at any time
    }

    private fun getBufferFile(screen: WallpaperScreen): File = File(appContext.cacheDir, "buffer_next${screen.suffix}.webp")

    private fun getTempFile(screen: WallpaperScreen): File = File(appContext.cacheDir, "buffer_temp${screen.suffix}.webp")

    private val WallpaperScreen.suffix: String get() = if (this == WallpaperScreen.LOCK) "" else "_home"

    private val unshadedFile: File get() = File(appContext.cacheDir, "buffer_next_unshaded.webp")

    private val unshadedTempFile: File get() = File(appContext.cacheDir, "buffer_temp_unshaded.webp")

    /** Files a cache clear must leave alone, finished and in-flight. */
    fun bufferFiles(): Set<File> = WallpaperScreen.entries.flatMapTo(mutableSetOf(unshadedFile, unshadedTempFile)) { listOf(getBufferFile(it), getTempFile(it)) }

    /** Null when nothing usable is prepared. */
    suspend fun preparedCollectionId(screen: WallpaperScreen): Long? = wallpaperRecordStore.snapshot().of(screen).bufferedCollectionId

    /** The artifact may stay on disk but belongs to no rotation. */
    suspend fun forgetPrepared(screen: WallpaperScreen) = wallpaperRecordStore.setBufferedWallpaper(screen, null, null)

    /**
     * Null when nothing is prepared; the caller owns the stream. The lock screen's falls back to the staged atmosphere
     * delivery (engine framing) if the engine stopped being the system wallpaper; the next refill fixes the shape.
     */
    suspend fun openPrepared(screen: WallpaperScreen): InputStream? = withContext(Dispatchers.IO) {
        val buffer = getBufferFile(screen)
        if (buffer.exists()) return@withContext buffer.inputStream()
        if (screen != WallpaperScreen.LOCK) return@withContext null

        val staged = AtmosphereSource.readPending(appContext.filesDir)
        if (staged == null) {
            Log.w(TAG, "Nothing prepared to apply. Is the service initialized?")
            return@withContext null
        }

        Log.w(TAG, "No static buffer; applying the staged atmosphere delivery, framed for the engine.")
        ByteArrayInputStream(staged.imageBytes)
    }

    suspend fun openUnshadedHome(): InputStream? = withContext(Dispatchers.IO) {
        unshadedFile.takeIf { it.exists() }?.inputStream()
    }

    /**
     * Prepares [screen]'s next wallpaper for whichever mode is currently effective. [reuse] keeps a static
     * buffer that already holds this very render, which is what a one-image collection asks for every rotation.
     */
    // TODO tests: see vault note tests/Atmosphere Delivery Tests.md (zoom-fix gating by effective mode)
    suspend fun prepareNextWallpaper(
        screen: WallpaperScreen,
        wallpaper: WallpaperImage,
        cropRule: CropRule,
        reuse: Boolean = false
    ): BufferPreparationResult {
        return try {
            when (modeResolver.effectiveMode()) {
                WallpaperMode.ATMOSPHERE ->
                    if (screen == WallpaperScreen.LOCK) stageAtmosphereDelivery(wallpaper, cropRule)
                    // The engine owns both screens, so the home screen has no rotation to prepare for
                    else BufferPreparationResult.Failure(definitive = false)
                WallpaperMode.STATIC -> writeStaticBuffer(screen, wallpaper, cropRule, reuse)
            }
        } catch (e: CancellationException) {
            // Not a preparation failure: the caller is being torn down
            throw e
        } catch (e: FileNotFoundException) {
            Log.w(TAG, "Source of wallpaper ${wallpaper.id} is unreadable, likely deleted", e)
            BufferPreparationResult.Failure(definitive = true)
        } catch (e: SecurityException) {
            Log.w(TAG, "Permission revoked for the source of wallpaper ${wallpaper.id}", e)
            BufferPreparationResult.Failure(definitive = true)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to prepare wallpaper ${wallpaper.id}", e)
            BufferPreparationResult.Failure(definitive = false)
        }
    }

    private suspend fun stageAtmosphereDelivery(
        wallpaper: WallpaperImage,
        cropRule: CropRule
    ): BufferPreparationResult {
        val render = renderer.renderAtmosphere(wallpaper, cropRule) ?: return BufferPreparationResult.Failure(definitive = false)
        try {
            val imageBytes = Bitmaps.compressToBytes(render.bitmap, quality = COMPRESSION_QUALITY)
            // Cleared before writing, never after: a crash between must leave nothing prepared
            // (handled) rather than the previous mode's image
            discardStaticBuffer()
            if (!AtmosphereSource.writePending(appContext.filesDir, render.seeds, imageBytes)) {
                return BufferPreparationResult.Failure(definitive = false)
            }
            wallpaperRecordStore.setBufferedWallpaper(WallpaperScreen.LOCK, wallpaper.id, wallpaper.collectionId)
            Log.d(TAG, "Staged wallpaper ${wallpaper.id} for atmosphere: ${imageBytes.size / 1024} KB, $cropRule")
        } finally {
            render.bitmap.recycle()
        }
        return BufferPreparationResult.Success
    }

    private suspend fun writeStaticBuffer(
        screen: WallpaperScreen,
        wallpaper: WallpaperImage,
        cropRule: CropRule,
        reuse: Boolean
    ): BufferPreparationResult {
        val onLock = screen == WallpaperScreen.LOCK
        val renderKey = renderer.renderKey(wallpaper, cropRule, onLock)
        val needsUnshaded = onLock && writesBothScreens() && renderer.clockShadeFor(wallpaper, onLock = true) != null
        if (reuse && getBufferFile(screen).exists() && unshadedFile.exists() == needsUnshaded &&
            wallpaperRecordStore.snapshot().of(screen).bufferedRenderKey == renderKey
        ) {
            return BufferPreparationResult.Success
        }

        // Gone before the lock buffer changes, so it can never pair with another image
        if (onLock) deleteUnshaded()
        var unshaded: ByteArray? = null
        val rendered = renderer.renderStatic(
            wallpaper,
            cropRule,
            onLock,
            beforeShade = if (needsUnshaded) { clean -> unshaded = Bitmaps.compressToBytes(clean, quality = COMPRESSION_QUALITY) } else null
        ) ?: return BufferPreparationResult.Failure(definitive = false)
        try {
            if (screen == WallpaperScreen.LOCK) AtmosphereSource.clearPending(appContext.filesDir)
            writeBuffer(screen, rendered)
            // After the lock buffer: a crash between leaves both screens shaded once, never a mismatched pair
            unshaded?.let { writeUnshaded(it) }
            Log.d(TAG, "Prepared wallpaper ${wallpaper.id} for $screen: ${getBufferFile(screen).length() / 1024} KB, $cropRule")
            wallpaperRecordStore.setBufferedWallpaper(screen, wallpaper.id, wallpaper.collectionId, renderKey)
        } finally {
            rendered.recycle()
        }
        return BufferPreparationResult.Success
    }

    private suspend fun writesBothScreens(): Boolean = rotationSlotResolver.current().any { it.screen == WallpaperScreen.LOCK && it.address == WallpaperDestination.BOTH }

    private fun deleteUnshaded() {
        if (unshadedFile.exists() && !unshadedFile.delete()) {
            Log.w(TAG, "Could not delete the unshaded home copy")
        }
    }

    private suspend fun writeUnshaded(bytes: ByteArray) = withContext(Dispatchers.IO) {
        writeAtomically(unshadedTempFile, unshadedFile) { temp -> temp.writeBytes(bytes) }
    }

    private fun discardStaticBuffer() {
        deleteUnshaded()
        val buffer = getBufferFile(WallpaperScreen.LOCK)
        if (buffer.exists() && !buffer.delete()) {
            Log.w(TAG, "Could not delete the static buffer")
        }
    }

    /** Hops to IO itself: two of the three refill callers reach here from a main-thread scope. */
    private suspend fun writeBuffer(screen: WallpaperScreen, bitmap: Bitmap) = withContext(Dispatchers.IO) {
        val bufferFile = getBufferFile(screen)
        // Written aside and swapped in: the rotation consumer may open this file at any moment.
        writeAtomically(getTempFile(screen), bufferFile) { temp ->
            Bitmaps.compressToFile(bitmap, temp, quality = COMPRESSION_QUALITY)
        }
    }
}
