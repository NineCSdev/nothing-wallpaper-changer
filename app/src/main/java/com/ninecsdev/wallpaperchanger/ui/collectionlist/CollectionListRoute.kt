package com.ninecsdev.wallpaperchanger.ui.collectionlist

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import com.ninecsdev.wallpaperchanger.ui.components.importSummaryText
import com.ninecsdev.wallpaperchanger.ui.components.rememberMediaAccessGatedAction
import kotlin.time.Duration.Companion.milliseconds

/** [viewModel] is passed in because it must be the activity-scoped instance MainActivity's picker-result launchers push into. */
@Suppress("ModifierParameter") // addButtonModifier goes on the add button, not on the screen's root
@Composable
fun CollectionListRoute(
    viewModel: CollectionListViewModel,
    onBack: () -> Unit,
    onViewImages: (Long) -> Unit,
    onLaunchFolderPicker: () -> Unit,
    onLaunchPhotosPicker: () -> Unit,
    onRestoreBackup: () -> Unit,
    tileModifier: @Composable (collectionId: Long) -> Modifier = { Modifier },
    addButtonModifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    // The snackbar host is owned here, not by the screen, because this is where notices arrive
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    // A creation requested from the main screen's picker waits out the slide-in
    LaunchedEffect(Unit) {
        if (!viewModel.takeCreateOnArrival()) return@LaunchedEffect
        delay(750L.milliseconds)
        viewModel.openCreateModalAssigning()
    }

    LaunchedEffect(Unit) {
        viewModel.notices.collect { result ->
            val message = importSummaryText(context, result)
            if (message.isNotBlank()) snackbarHostState.showSnackbar(message)
        }
    }

    // Render nothing until the real state has loaded.
    val loadedUiState = uiState ?: return

    CollectionListScreen(
        uiState = loadedUiState,
        actions = viewModel,
        snackbarHostState = snackbarHostState,
        onCollectionClick = { id ->
            viewModel.prepareToOpen(id)
            onViewImages(id)
        },
        onEditCollection = viewModel::openEditModal,
        onBackClick = onBack,
        onFolderSelect = onLaunchFolderPicker,
        onPhotosSelect = rememberMediaAccessGatedAction { onLaunchPhotosPicker() },
        onCreateCollection = viewModel::finalizeCollection,
        onDeleteCollection = viewModel::deleteEditingCollection,
        onRestoreBackup = onRestoreBackup,
        tileModifier = tileModifier,
        addButtonModifier = addButtonModifier
    )
}
