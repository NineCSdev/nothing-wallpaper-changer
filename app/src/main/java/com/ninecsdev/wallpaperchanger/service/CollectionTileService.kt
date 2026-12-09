package com.ninecsdev.wallpaperchanger.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.ninecsdev.wallpaperchanger.R
import com.ninecsdev.wallpaperchanger.di.ApplicationScope
import com.ninecsdev.wallpaperchanger.logic.rotation.CollectionTileState
import com.ninecsdev.wallpaperchanger.logic.rotation.QuickActions
import com.ninecsdev.wallpaperchanger.logic.rotation.QuickOutcome
import com.ninecsdev.wallpaperchanger.model.resolveCollectionDisplayName
import com.ninecsdev.wallpaperchanger.ui.tilepicker.TilePickerActivity
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Switches to one chosen collection and back to whatever it replaced. The first tap asks which; a
 * long-press ([TilePickerActivity]) or the collection's menu changes it. Redrawn by [TilePublisher].
 */
@AndroidEntryPoint
class CollectionTileService : TileService() {

    @Inject lateinit var quickActions: QuickActions
    @Inject @ApplicationScope lateinit var appScope: CoroutineScope
    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private var stateJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        stateJob = serviceScope.launch {
            quickActions.collectionTileState.collectLatest { render(it) }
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
        // Not the tile's scope: the system may unbind it mid-switch, and a folder collection syncs first
        appScope.launch {
            val outcome = quickActions.toggleCollectionTile()
            if (outcome != QuickOutcome.NeedsTarget) {
                toastFor(outcome)
                return@launch
            }
            serviceScope.launch { if (isLocked) unlockAndRun { askForTarget() } else askForTarget() }
        }
    }

    // Android 13 has only the Intent form; it throws on 14+, which takes the PendingIntent branch
    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun askForTarget() {
        val intent = TilePickerActivity.intent(this, switchNow = true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun render(state: CollectionTileState) {
        val tile = qsTile ?: return

        tile.label = state.targetName?.let { resolveCollectionDisplayName(::getString, it, state.targetIsFavorites) } ?: getString(R.string.tile_collection_label)
        tile.state = when {
            !state.hasChoices -> Tile.STATE_UNAVAILABLE
            state.isOn -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        tile.subtitle = getString(
            when {
                state.targetName == null -> R.string.tile_collection_subtitle_choose
                state.isOn -> R.string.tile_collection_subtitle_back
                else -> R.string.tile_collection_subtitle_switch
            }
        )
        tile.updateTile()
    }
}
