package com.ninecsdev.wallpaperchanger.ui.tilepicker

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.service.quicksettings.TileService
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ninecsdev.wallpaperchanger.R
import com.ninecsdev.wallpaperchanger.data.source.SourceChanges
import com.ninecsdev.wallpaperchanger.di.ApplicationScope
import com.ninecsdev.wallpaperchanger.logic.rotation.QuickActions
import com.ninecsdev.wallpaperchanger.model.resolveDisplayName
import com.ninecsdev.wallpaperchanger.service.CollectionTileService
import com.ninecsdev.wallpaperchanger.service.toastFor
import com.ninecsdev.wallpaperchanger.ui.MainActivity
import com.ninecsdev.wallpaperchanger.ui.components.CollectionPickerItem
import com.ninecsdev.wallpaperchanger.ui.components.CollectionPickerSheet
import com.ninecsdev.wallpaperchanger.ui.components.CollectionPreviewState
import com.ninecsdev.wallpaperchanger.ui.theme.WallpaperChangerTheme
import com.ninecsdev.wallpaperchanger.ui.thumbnails.LocalSourceStamps
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Picks the collection the tile switches to, as a sheet over whatever is on screen. A long-press
 * on any of the app's tiles lands here: the collection tile's shows the sheet, the others open the app.
 */
@AndroidEntryPoint
class TilePickerActivity : ComponentActivity() {

    companion object {
        /** The first tap's pick also switches; a long-press only changes the target. */
        private const val EXTRA_SWITCH_NOW = "switch_now"

        fun intent(context: Context, switchNow: Boolean): Intent =
            Intent(context, TilePickerActivity::class.java).putExtra(EXTRA_SWITCH_NOW, switchNow)
    }

    @Inject lateinit var quickActions: QuickActions
    @Inject lateinit var sourceChanges: SourceChanges
    @Inject @ApplicationScope lateinit var appScope: CoroutineScope

    private val viewModel: TilePickerViewModel by viewModels()

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        val fromLongPress = intent.action == TileService.ACTION_QS_TILE_PREFERENCES
        val tile = intent.getParcelableExtra(Intent.EXTRA_COMPONENT_NAME, ComponentName::class.java)
        if (fromLongPress && tile?.className != CollectionTileService::class.java.name) {
            openApp()
            return
        }
        val switchNow = intent.getBooleanExtra(EXTRA_SWITCH_NOW, false)

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val stamps by sourceChanges.stamps.collectAsStateWithLifecycle()
            val loaded = uiState ?: return@setContent

            LaunchedEffect(loaded.collections.isEmpty()) {
                if (loaded.collections.isEmpty()) openApp()
            }

            WallpaperChangerTheme {
                CompositionLocalProvider(LocalSourceStamps provides stamps) {
                    val context = LocalContext.current
                    CollectionPickerSheet(
                        title = stringResource(R.string.tile_collection_dialog_title),
                        items = loaded.collections.map { collection ->
                            CollectionPickerItem(
                                id = collection.id,
                                name = collection.resolveDisplayName(context::getString),
                                previewState = loaded.previewStates[collection.id] ?: CollectionPreviewState(),
                                isActive = collection.id == loaded.targetId,
                                isPinned = collection.isPinned
                            )
                        },
                        onItemClick = { item ->
                            // Outlives the activity, which finishes as the sheet closes
                            appScope.launch {
                                quickActions.setCollectionTileTarget(item.id, switchNow)
                                    ?.let { applicationContext.toastFor(it) }
                            }
                            finish()
                        },
                        onDismiss = ::finish
                    )
                }
            }
        }
    }

    private fun openApp() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}
