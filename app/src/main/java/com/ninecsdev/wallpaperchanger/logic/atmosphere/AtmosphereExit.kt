package com.ninecsdev.wallpaperchanger.logic.atmosphere

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import com.ninecsdev.wallpaperchanger.util.Log
import com.ninecsdev.wallpaperchanger.data.WallpaperRepository
import com.ninecsdev.wallpaperchanger.data.local.WallpaperRecord
import com.ninecsdev.wallpaperchanger.data.local.WallpaperRecordStore
import com.ninecsdev.wallpaperchanger.logic.render.WallpaperRenderer
import com.ninecsdev.wallpaperchanger.model.WallpaperImage
import com.ninecsdev.wallpaperchanger.model.enums.CropRule
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperDestination
import com.ninecsdev.wallpaperchanger.model.enums.screens
import com.ninecsdev.wallpaperchanger.util.Bitmaps
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import javax.inject.Inject
import javax.inject.Singleton

/** [FAILED] means even clearing threw: the mode switch did not happen. */
enum class AtmosphereExitOutcome { REPLACED, CLEARED, FAILED }

/**
 * Android has no "unset live wallpaper", so leaving is a fallback chain: the image the engine is
 * showing ([WallpaperRecord.liveAtmosphereWallpaperId]) re-rendered with static framing, then the
 * default wallpaper (regardless of the revert-to-default preference), then [WallpaperManager.clear].
 * Every step writes both screens, ignoring the destination preference, since the engine took both.
 */
// TODO tests: see vault note tests/Atmosphere Delivery Tests.md (exit chain)
@Singleton
class AtmosphereExit @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val wallpaperRecordStore: WallpaperRecordStore,
    private val repository: WallpaperRepository,
    private val renderer: WallpaperRenderer
) {
    private companion object {
        const val TAG = "AtmosphereExit"

        const val BOTH_SCREENS = WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
    }

    suspend fun leave(): AtmosphereExitOutcome = withContext(Dispatchers.IO) {
        if (applyLiveImage()) return@withContext AtmosphereExitOutcome.REPLACED
        if (applyDefault()) return@withContext AtmosphereExitOutcome.REPLACED

        if (clearToBuiltIn()) {
            Log.i(TAG, "Left atmosphere by clearing to the built-in wallpaper.")
            AtmosphereExitOutcome.CLEARED
        } else {
            AtmosphereExitOutcome.FAILED
        }
    }

    private suspend fun applyLiveImage(): Boolean {
        val wallpaperId = wallpaperRecordStore.snapshot().liveAtmosphereWallpaperId ?: return false
        val wallpaper = repository.getWallpaperById(wallpaperId)

        if (wallpaper == null || !wallpaper.isAvailable) {
            Log.i(TAG, "Live wallpaper $wallpaperId is gone or unavailable; falling back.")
            return false
        }
        return applyRendered(wallpaper, repository.cropRuleFor(wallpaper), "the live atmosphere image")
    }

    private suspend fun applyDefault(): Boolean {
        val wallpaper = repository.getDefaultWallpaper() ?: return false
        if (!wallpaper.isAvailable) {
            Log.i(TAG, "The default wallpaper is unavailable; falling back.")
            return false
        }
        return applyRendered(wallpaper, repository.cropRuleFor(wallpaper), "the default wallpaper")
    }

    private suspend fun applyRendered(
        wallpaper: WallpaperImage,
        cropRule: CropRule,
        description: String
    ): Boolean {
        var unshaded: ByteArray? = null
        val rendered = renderer.renderForStatic(wallpaper, cropRule, onLock = true) {
            clean -> unshaded = Bitmaps.encodeForWallpaper(clean) } ?: return false
        return try {
            setToBothScreens(rendered, unshaded).also { applied ->
                if (applied) {
                    wallpaperRecordStore.setAppliedWallpaperId(WallpaperDestination.BOTH.screens, wallpaper.id)
                    Log.i(TAG, "Left atmosphere by applying $description.")
                }
            }
        } finally {
            rendered.recycle()
        }
    }

    /** [unshadedHome]: the home screen's pixels when [bitmap] carries the lock screen's clock shade. */
    private fun setToBothScreens(bitmap: Bitmap, unshadedHome: ByteArray?): Boolean = runCatching {
        val encoded = checkNotNull(Bitmaps.encodeForWallpaper(bitmap)) { "Could not encode the replacement wallpaper" }
        val writes = if (unshadedHome == null) listOf(encoded to BOTH_SCREENS)
        else listOf(encoded to WallpaperManager.FLAG_LOCK, unshadedHome to WallpaperManager.FLAG_SYSTEM)
        val manager = WallpaperManager.getInstance(appContext)
        writes.forEach { (bytes, flags) ->
            check(manager.setStream(ByteArrayInputStream(bytes), null, true, flags) != 0) { "The system refused the replacement wallpaper" }
        }
    }.onFailure { Log.e(TAG, "Could not apply the replacement wallpaper", it) }.isSuccess


    private suspend fun clearToBuiltIn(): Boolean = runCatching {
        WallpaperManager.getInstance(appContext).clear()
    }.onFailure { Log.e(TAG, "Could not clear to the built-in wallpaper", it) }
        .isSuccess
        .also { cleared -> if (cleared) wallpaperRecordStore.setAppliedWallpaperId(WallpaperDestination.BOTH.screens, null) }
}
