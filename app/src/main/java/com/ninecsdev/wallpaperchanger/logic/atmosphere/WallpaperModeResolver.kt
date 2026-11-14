package com.ninecsdev.wallpaperchanger.logic.atmosphere

import android.app.WallpaperManager
import android.content.Context
import com.ninecsdev.wallpaperchanger.data.local.AppDataStore
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperMode
import com.ninecsdev.wallpaperchanger.service.atmosphere.AtmosphereWallpaperService
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The stored [WallpaperMode] is only the user's *desired* mode; atmosphere is *effective* only while
 * our engine is the system wallpaper. Delivery routing and zoom-fix gating must use [effectiveMode],
 * not the raw preference. Read-only: the desired mode is never flipped to reconcile.
 */
@Singleton
class WallpaperModeResolver @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val appDataStore: AppDataStore
) {
    private val engineActive = MutableStateFlow<Boolean?>(null)

    /**
     * The system has no signal for a wallpaper change, so this is effective mode as of the last
     * [isAtmosphereEngineActive] read. Every delivery and every reconcile makes one.
     */
    val effectiveModeFlow: Flow<WallpaperMode> = combine(
        appDataStore.wallpaperModeFlow(),
        engineActive.onStart { isAtmosphereEngineActive() }.filterNotNull()
    ) { desired, active ->
        if (desired == WallpaperMode.ATMOSPHERE && active) WallpaperMode.ATMOSPHERE else WallpaperMode.STATIC
    }.distinctUntilChanged()

    /** On [Dispatchers.IO] because [WallpaperManager.getWallpaperInfo] is a synchronous call. */
    suspend fun isAtmosphereEngineActive(): Boolean = withContext(Dispatchers.IO) {
        val info = WallpaperManager.getInstance(appContext).wallpaperInfo
        // Class reference rather than a string, so a rename cannot desync it
        val active = info != null && info.packageName == appContext.packageName &&
            info.serviceName == AtmosphereWallpaperService::class.java.name
        engineActive.value = active
        active
    }

    suspend fun effectiveMode(): WallpaperMode {
        val desired = appDataStore.getWallpaperMode()
        return if (desired == WallpaperMode.ATMOSPHERE && isAtmosphereEngineActive()) {
            WallpaperMode.ATMOSPHERE
        } else {
            WallpaperMode.STATIC
        }
    }
}
