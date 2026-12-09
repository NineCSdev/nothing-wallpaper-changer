package com.ninecsdev.wallpaperchanger.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.ninecsdev.wallpaperchanger.R
import com.ninecsdev.wallpaperchanger.di.ApplicationScope
import com.ninecsdev.wallpaperchanger.logic.lifecycle.ServiceLifecycle
import com.ninecsdev.wallpaperchanger.logic.rotation.QuickActions
import com.ninecsdev.wallpaperchanger.model.ServiceState
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import javax.inject.Inject

/** A button, not a toggle: shows the next wallpaper now. Active like the rotation tile, redrawn by [TilePublisher]. */
@AndroidEntryPoint
class NextWallpaperTileService : TileService() {

    @Inject lateinit var serviceLifecycle: ServiceLifecycle
    @Inject lateinit var quickActions: QuickActions
    @Inject @ApplicationScope lateinit var appScope: CoroutineScope
    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private var stateJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        stateJob = serviceScope.launch {
            serviceLifecycle.serviceState.filterNotNull().collectLatest { render(it) }
        }
    }

    override fun onStopListening() {
        super.onStopListening()
        stateJob?.cancel()
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    override fun onClick() {
        super.onClick()
        // Not the tile's scope: the system may unbind it mid-render
        appScope.launch { toastFor(quickActions.next()) }
    }

    private fun render(state: ServiceState) {
        val tile = qsTile ?: return
        val rotating = state.isRotating

        tile.label = getString(R.string.tile_next_label)
        tile.state = if (rotating) Tile.STATE_INACTIVE else Tile.STATE_UNAVAILABLE
        tile.subtitle = if (rotating) null else getString(R.string.tile_next_subtitle_off)
        tile.updateTile()
    }
}
