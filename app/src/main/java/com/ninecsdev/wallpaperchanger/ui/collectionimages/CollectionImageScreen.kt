package com.ninecsdev.wallpaperchanger.ui.collectionimages

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ninecsdev.wallpaperchanger.R
import com.ninecsdev.wallpaperchanger.data.source.SourceDetails
import com.ninecsdev.wallpaperchanger.model.EditParams
import com.ninecsdev.wallpaperchanger.model.WallpaperImage
import com.ninecsdev.wallpaperchanger.ui.collectionimages.components.CollectionImageTopBar
import com.ninecsdev.wallpaperchanger.ui.collectionimages.components.FilterDimension
import com.ninecsdev.wallpaperchanger.ui.collectionimages.components.NewCollectionNameDialog
import com.ninecsdev.wallpaperchanger.ui.collectionimages.components.SelectionActionBar
import com.ninecsdev.wallpaperchanger.ui.collectionimages.components.WallpaperGrid
import com.ninecsdev.wallpaperchanger.ui.collectionimages.preview.WallpaperPreviewOverlay
import com.ninecsdev.wallpaperchanger.ui.collectionimages.preview.rememberPreviewFlight
import com.ninecsdev.wallpaperchanger.ui.components.CollectionPickerItem
import com.ninecsdev.wallpaperchanger.ui.components.CollectionPickerSheet
import com.ninecsdev.wallpaperchanger.ui.components.CollectionPreviewState
import com.ninecsdev.wallpaperchanger.ui.designsystem.ConfirmationOverlay
import com.ninecsdev.wallpaperchanger.ui.designsystem.NothingSnackbarHost
import com.ninecsdev.wallpaperchanger.ui.theme.NothingBlack
import com.ninecsdev.wallpaperchanger.ui.theme.NothingType
import com.ninecsdev.wallpaperchanger.ui.theme.NothingWhite
import com.ninecsdev.wallpaperchanger.ui.theme.WallpaperChangerTheme
import kotlinx.coroutines.launch

// The selection pill's 16dp inset, 64dp height and some breathing room
private val SelectionPillClearance = 88.dp

@Suppress("ModifierParameter") // addButtonModifier goes on the add button, not on the screen's root
@Composable
fun CollectionImageScreen(
    uiState: CollectionImageUiState,
    actions: CollectionImageActions,
    snackbarHostState: SnackbarHostState,
    onBackClick: () -> Unit,
    onAddWallpapers: () -> Unit,
    onEditWallpaper: (WallpaperImage, entryFraming: EditParams?) -> Unit,
    onRelinkConfirm: () -> Unit,
    addButtonModifier: Modifier = Modifier
) {
    var showDeleteConfirmation by remember { mutableStateOf(false) }

    SharedTransitionLayout {
        val flight = rememberPreviewFlight(
            sharedScope = this,
            previewed = uiState.previewWallpaper,
            wallpapers = uiState.visibleWallpapers,
            onLanded = actions::closePreview
        )
        val gridState = rememberLazyGridState()
        val scope = rememberCoroutineScope()

        BackHandler(enabled = uiState.isSelectionMode) {
            actions.exitSelectionMode()
        }

        val selectionPillClearance by animateDpAsState(
            targetValue = if (uiState.isSelectionMode) SelectionPillClearance else 0.dp,
            label = "selectionPillClearance"
        )

        Scaffold(
            snackbarHost = {
                NothingSnackbarHost(
                    snackbarHostState,
                    modifier = Modifier.padding(bottom = selectionPillClearance)
                )
            },
            topBar = {
                CollectionImageTopBar(
                    uiState = uiState,
                    onBackClick = onBackClick,
                    onExitSelection = actions::exitSelectionMode,
                    onFilterClick = {
                        if (uiState.filter == null) scope.launch { gridState.animateScrollToItem(0) }
                        actions.toggleFilter()
                    }
                )
            },
            floatingActionButton = {
                if (!uiState.isSelectionMode) {
                    FloatingActionButton(
                        onClick = onAddWallpapers,
                        modifier = addButtonModifier,
                        containerColor = NothingWhite,
                        contentColor = NothingBlack,
                        shape = MaterialTheme.shapes.large
                    ) {
                        Icon(Icons.Default.Add, contentDescription = stringResource(R.string.cd_add_wallpapers))
                    }
                }
            },
            containerColor = NothingBlack
        ) { padding ->
            Box(modifier = Modifier.fillMaxSize()) {
                if (uiState.wallpapers.isEmpty() && !uiState.isLoading) {
                    EmptyCollectionState(
                        topPadding = padding.calculateTopPadding(),
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    WallpaperGrid(
                        uiState = uiState,
                        actions = actions,
                        flight = flight,
                        gridState = gridState,
                        contentPadding = PaddingValues(
                            top = padding.calculateTopPadding() + 8.dp,
                            bottom = padding.calculateBottomPadding() + 8.dp + selectionPillClearance,
                        ),
                        modifier = Modifier.fillMaxSize()
                    )
                }

                AnimatedVisibility(
                    visible = uiState.isSelectionMode,
                    enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = padding.calculateBottomPadding() + 16.dp)
                ) {
                    SelectionActionBar(
                        isAllFavorites = uiState.isSelectionAllFavorites,
                        hasSingleSelection = uiState.selectedWallpaper != null,
                        isSelectedDefault = uiState.isSelectionTheDefault,
                        onFavoriteClick = actions::toggleFavoriteSelected,
                        onEditClick = { uiState.selectedWallpaper?.let { onEditWallpaper(it, null) } },
                        onDeleteClick = {
                            if (uiState.unrecoverableSelectedCount == 0) actions.deleteSelectedWallpapers()
                            else showDeleteConfirmation = true
                        },
                        onCopyClick = { actions.requestTransfer(TransferMode.COPY) },
                        onMoveClick = { actions.requestTransfer(TransferMode.MOVE) },
                        onSetDefaultClick = actions::toggleCollectionDefaultSelected
                    )
                }
            }
        }

        AnimatedVisibility(
            visibleState = flight.visibility,
            enter = fadeIn(animationSpec = tween(durationMillis = 200)),
            exit = fadeOut(animationSpec = tween(durationMillis = 200))
        ) {
            WallpaperPreviewOverlay(
                wallpapers = uiState.visibleWallpapers,
                flight = flight,
                animatedVisibilityScope = this,
                sharedWallpaperId = uiState.previewWallpaper?.id,
                favoriteFileIds = uiState.favoriteFileIds,
                defaultWallpaperId = uiState.defaultWallpaperId,
                cropRule = uiState.collectionCropRule,
                onToggleFavorite = actions::toggleFavorite,
                onToggleDefault = actions::toggleCollectionDefault,
                onEdit = onEditWallpaper,
                onPageChanged = actions::openPreview,
                onRelink = { wallpaper ->
                    actions.requestRelink(wallpaper)
                    onRelinkConfirm()
                },
                loadSourceDetails = actions::sourceDetails
            )
        }
    }

    if (showDeleteConfirmation) {
        DeleteSelectionDialog(
            selectedCount = uiState.selectedIds.size,
            unrecoverableCount = uiState.unrecoverableSelectedCount,
            onConfirm = {
                showDeleteConfirmation = false
                // This delete offers no undo, so an earlier one's must not stay up and look like it does
                snackbarHostState.currentSnackbarData?.dismiss()
                if (uiState.selectedIds.isNotEmpty()) actions.deleteSelectedWallpapers()
            },
            onCancel = { showDeleteConfirmation = false }
        )
    }

    TransferDialogs(uiState, actions)

    // In the preview the page's own card has already asked, so the picker opens straight away
    if (uiState.relinkTarget != null && uiState.previewWallpaper == null) {
        ConfirmationOverlay(
            title = stringResource(R.string.relink_dialog_title),
            message = stringResource(R.string.relink_dialog_message),
            confirmLabel = stringResource(R.string.relink_dialog_confirm),
            cancelLabel = stringResource(R.string.relink_dialog_cancel),
            accentColor = NothingWhite,
            onConfirm = onRelinkConfirm,
            onCancel = actions::cancelRelink
        )
    }
}

@Composable
private fun DeleteSelectionDialog(
    selectedCount: Int,
    unrecoverableCount: Int,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    ConfirmationOverlay(
        title = if (selectedCount == 1) stringResource(R.string.image_screen_delete_single_title)
                else stringResource(R.string.image_screen_delete_multiple_title),
        message = when {
            unrecoverableCount < selectedCount -> pluralStringResource(
                R.plurals.image_screen_delete_mixed_message, unrecoverableCount, unrecoverableCount, selectedCount
            )
            selectedCount == 1 -> stringResource(R.string.image_screen_delete_single_message)
            else -> stringResource(R.string.image_screen_delete_multiple_message)
        },
        onConfirm = onConfirm,
        onCancel = onCancel
    )
}

/** Copy/move: the target picker, then the name prompt if the target is a new collection. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TransferDialogs(uiState: CollectionImageUiState, actions: CollectionImageActions) {
    if (uiState.isNamingNewTarget) {
        NewCollectionNameDialog(
            onConfirm = actions::transferToNewCollection,
            onDismiss = actions::cancelTransfer
        )
    } else if (uiState.transferMode != null) {
        CollectionPickerSheet(
            title = stringResource(
                if (uiState.transferMode == TransferMode.COPY) R.string.transfer_dialog_title_copy
                else R.string.transfer_dialog_title_move
            ),
            items = uiState.transferTargets.map { target ->
                CollectionPickerItem(
                    id = target.collectionId,
                    name = target.name,
                    previewState = CollectionPreviewState(target.previewFiles, target.imageCount),
                    isPinned = target.isPinned
                )
            },
            onItemClick = { item ->
                uiState.transferTargets
                    .find { it.collectionId == item.id }
                    ?.let(actions::transferToCollection)
            },
            onDismiss = actions::cancelTransfer,
            onCreateNew = actions::requestNewTransferTarget
        )
    }
}

@Composable
private fun EmptyCollectionState(
    topPadding: Dp,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(top = topPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.image_screen_empty_title),
            style = NothingType.titleCaps,
            color = NothingWhite.copy(alpha = 0.4f)
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.image_screen_empty_hint),
            style = MaterialTheme.typography.bodySmall,
            color = NothingWhite.copy(alpha = 0.25f)
        )
    }
}

@Preview(showSystemUi = true, name = "Collection Images", backgroundColor = 0xFF000000)
@Composable
fun CollectionImageScreenPreview() {
    val sampleWallpapers = (1L..9L).map { id ->
        WallpaperImage(
            id = id,
            collectionId = 1,
            uriString = "",
            editParams = if (id == 3L || id == 7L) EditParams(zoom = 1.5f, offsetX = 0f, offsetY = 0f) else null
        )
    }

    WallpaperChangerTheme {
        CollectionImageScreen(
            uiState = CollectionImageUiState(
                collectionName = "AMOLED HIGH",
                wallpapers = sampleWallpapers,
                isLoading = false
            ),
            actions = PreviewCollectionImageActions,
            snackbarHostState = SnackbarHostState(),
            onBackClick = {},
            onAddWallpapers = {},
            onEditWallpaper = { _, _ -> },
            onRelinkConfirm = {}
        )
    }
}

@Preview(showSystemUi = true, name = "Selection Mode", backgroundColor = 0xFF000000)
@Composable
fun CollectionImageScreenSelectionPreview() {
    val sampleWallpapers = (1L..6L).map { id ->
        WallpaperImage(
            id = id,
            collectionId = 1,
            uriString = ""
        )
    }

    WallpaperChangerTheme {
        CollectionImageScreen(
            uiState = CollectionImageUiState(
                collectionName = "FAVORITES",
                wallpapers = sampleWallpapers,
                isLoading = false,
                isSelectionMode = true,
                selectedIds = setOf(2L, 4L)
            ),
            actions = PreviewCollectionImageActions,
            snackbarHostState = SnackbarHostState(),
            onBackClick = {},
            onAddWallpapers = {},
            onEditWallpaper = { _, _ -> },
            onRelinkConfirm = {}
        )
    }
}

@Preview(showSystemUi = true, name = "Empty Collection", backgroundColor = 0xFF000000)
@Composable
fun CollectionImageScreenEmptyPreview() {
    WallpaperChangerTheme {
        CollectionImageScreen(
            uiState = CollectionImageUiState(
                collectionName = "EMPTY COLLECTION",
                wallpapers = emptyList(),
                isLoading = false
            ),
            actions = PreviewCollectionImageActions,
            snackbarHostState = SnackbarHostState(),
            onBackClick = {},
            onAddWallpapers = {},
            onEditWallpaper = { _, _ -> },
            onRelinkConfirm = {}
        )
    }
}

private object PreviewCollectionImageActions : CollectionImageActions {
    override fun openPreview(wallpaper: WallpaperImage) {}
    override fun closePreview() {}
    override suspend fun sourceDetails(wallpaper: WallpaperImage) = SourceDetails()
    override fun toggleFilter() {}
    override fun toggleFilterChip(dimension: FilterDimension, answer: Boolean) {}
    override fun clearFilter() {}
    override fun enterSelectionMode(id: Long) {}
    override fun toggleSelection(id: Long) {}
    override fun exitSelectionMode() {}
    override fun deleteSelectedWallpapers() {}
    override fun requestTransfer(mode: TransferMode) {}
    override fun transferToCollection(target: TransferTarget) {}
    override fun requestNewTransferTarget() {}
    override fun transferToNewCollection(name: String) {}
    override fun cancelTransfer() {}
    override fun toggleFavoriteSelected() {}
    override fun toggleFavorite(wallpaper: WallpaperImage) {}
    override fun toggleCollectionDefaultSelected() {}
    override fun toggleCollectionDefault(wallpaper: WallpaperImage) {}
    override fun requestRelink(wallpaper: WallpaperImage) {}
    override fun cancelRelink() {}
}
