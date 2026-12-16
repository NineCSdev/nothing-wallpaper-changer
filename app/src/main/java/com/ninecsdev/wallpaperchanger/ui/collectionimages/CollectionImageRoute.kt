package com.ninecsdev.wallpaperchanger.ui.collectionimages

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ninecsdev.wallpaperchanger.R
import com.ninecsdev.wallpaperchanger.model.EditParams
import com.ninecsdev.wallpaperchanger.model.WallpaperImage
import com.ninecsdev.wallpaperchanger.ui.collectionimages.components.transferSummaryText
import com.ninecsdev.wallpaperchanger.ui.components.rememberMediaAccessGatedAction
import com.ninecsdev.wallpaperchanger.ui.components.importSummaryText
import kotlinx.coroutines.flow.collectLatest

@Suppress("ModifierParameter") // addButtonModifier goes on the add button, not on the screen's root
@Composable
fun CollectionImageRoute(
    onBack: () -> Unit,
    onEditWallpaper: (WallpaperImage, entryFraming: EditParams?) -> Unit,
    addButtonModifier: Modifier = Modifier
) {
    val viewModel: CollectionImageViewModel = hiltViewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val imagePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.addWallpapers(uris)
        }
    }

    // uri is null if canceled
    val relinkPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        viewModel.onRelinkPicked(uri)
    }

    // Add-images goes through the media-access pre-prompt so reference mode gets its in-context permission ask.
    val gatedAddWallpapers = rememberMediaAccessGatedAction {
        imagePickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    // The snackbar host is owned here, not by the screen, because this is where notices arrive
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val resources = LocalResources.current
    val relinkFailedMessage = stringResource(R.string.relink_failed_snackbar)
    val undoLabel = stringResource(R.string.action_undo)

    LaunchedEffect(Unit) {
        // The newest notice replaces the one showing, which an undo would otherwise hold back for its full 10 s
        viewModel.notices.collectLatest { notice ->
            val message = when (notice) {
                is CollectionImageNotice.Import -> importSummaryText(context, notice.result)
                CollectionImageNotice.RelinkFailed -> relinkFailedMessage
                is CollectionImageNotice.Transfer -> transferSummaryText(context, notice.summary)
                is CollectionImageNotice.Removed ->
                    resources.getQuantityString(R.plurals.image_screen_removed_snackbar, notice.images.size, notice.images.size)
            }
            if (notice is CollectionImageNotice.Removed) {
                val result = snackbarHostState.showSnackbar(message, undoLabel, duration = SnackbarDuration.Long)
                if (result == SnackbarResult.ActionPerformed) viewModel.undoRemoval(notice)
            } else if (message.isNotBlank()) {
                snackbarHostState.showSnackbar(message)
            }
        }
    }

    CollectionImageScreen(
        uiState = uiState,
        actions = viewModel,
        snackbarHostState = snackbarHostState,
        onBackClick = onBack,
        onAddWallpapers = gatedAddWallpapers,
        onEditWallpaper = onEditWallpaper,
        addButtonModifier = addButtonModifier,
        onRelinkConfirm = {
            relinkPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }
    )
}
