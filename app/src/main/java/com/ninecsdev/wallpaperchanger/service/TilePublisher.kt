package com.ninecsdev.wallpaperchanger.service

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.TileService
import com.ninecsdev.wallpaperchanger.util.Log
import com.ninecsdev.wallpaperchanger.di.ApplicationScope
import com.ninecsdev.wallpaperchanger.logic.lifecycle.ServiceLifecycle
import com.ninecsdev.wallpaperchanger.logic.rotation.QuickActions
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Asks the quick settings tiles to redraw whenever the service state or the collection tile's state
 * changes. The tiles are declared active, so the system never binds them on panel open and nothing else would.
 */
@Singleton
class TilePublisher @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val serviceLifecycle: ServiceLifecycle,
    private val quickActions: QuickActions,
    @param:ApplicationScope private val scope: CoroutineScope
) {
    private companion object {
        const val TAG = "TilePublisher"
    }

    fun start() {
        serviceLifecycle.serviceState.filterNotNull()
            .onEach { requestRedraw(WallpaperTileService::class.java, NextWallpaperTileService::class.java) }
            .launchIn(scope)
        quickActions.collectionTileState
            .onEach { requestRedraw(CollectionTileService::class.java) }
            .launchIn(scope)
    }

    private fun requestRedraw(vararg tiles: Class<out TileService>) {
        for (tile in tiles) {
            try {
                TileService.requestListeningState(appContext, ComponentName(appContext, tile))
            } catch (e: Exception) {
                Log.w(TAG, "Could not ask ${tile.simpleName} to redraw", e)
            }
        }
    }
}
