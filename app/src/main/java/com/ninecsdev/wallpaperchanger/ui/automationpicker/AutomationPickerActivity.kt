package com.ninecsdev.wallpaperchanger.ui.automationpicker

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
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
import com.ninecsdev.wallpaperchanger.model.resolveDisplayName
import com.ninecsdev.wallpaperchanger.service.AutomationAction
import com.ninecsdev.wallpaperchanger.ui.MainActivity
import com.ninecsdev.wallpaperchanger.ui.components.CollectionPickerItem
import com.ninecsdev.wallpaperchanger.ui.components.CollectionPickerSheet
import com.ninecsdev.wallpaperchanger.ui.components.CollectionPreviewState
import com.ninecsdev.wallpaperchanger.ui.theme.WallpaperChangerTheme
import com.ninecsdev.wallpaperchanger.ui.thumbnails.LocalSourceStamps
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * An automation app's setup screen for our actions. Listed twice: as itself, "Switch collection", which
 * shows the collection picker, and as the [NEXT_ALIAS] alias, "Next wallpaper", which needs no setup.
 */
@AndroidEntryPoint
class AutomationPickerActivity : ComponentActivity() {

    private companion object {
        const val NEXT_ALIAS = "AutomationNextPicker"
    }

    @Inject lateinit var sourceChanges: SourceChanges

    private val viewModel: AutomationPickerViewModel by viewModels()

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        if (intent.component?.className?.endsWith(".$NEXT_ALIAS") == true) {
            finishWith(AutomationAction.Next, getString(R.string.shortcut_next_long))
            return
        }
        val pickedId = (AutomationAction.from(intent) as? AutomationAction.Switch)?.collectionId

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
                        title = stringResource(R.string.automation_picker_title),
                        items = loaded.collections.map { collection ->
                            CollectionPickerItem(
                                id = collection.id,
                                name = collection.resolveDisplayName(context::getString),
                                previewState = loaded.previewStates[collection.id] ?: CollectionPreviewState(),
                                isActive = collection.id == pickedId,
                                isPinned = collection.isPinned
                            )
                        },
                        onItemClick = { item ->
                            val collection = loaded.collections.first { it.id == item.id }
                            finishWith(
                                AutomationAction.Switch(collection.id, collection.name),
                                getString(R.string.shortcut_switch_long, item.name)
                            )
                        },
                        onDismiss = ::finish
                    )
                }
            }
        }
    }

    private fun finishWith(action: AutomationAction, blurb: String) {
        setResult(
            RESULT_OK,
            Intent()
                .putExtra(AutomationAction.EXTRA_BUNDLE, action.toBundle())
                .putExtra(AutomationAction.EXTRA_BLURB, blurb)
        )
        finish()
    }

    private fun openApp() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}
