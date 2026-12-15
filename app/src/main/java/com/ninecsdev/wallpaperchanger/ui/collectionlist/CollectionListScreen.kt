package com.ninecsdev.wallpaperchanger.ui.collectionlist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ninecsdev.wallpaperchanger.model.enums.CollectionSortOrder
import com.ninecsdev.wallpaperchanger.model.enums.AppCollectionRole
import com.ninecsdev.wallpaperchanger.model.enums.CollectionType
import com.ninecsdev.wallpaperchanger.model.enums.CropRule
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperDestination
import com.ninecsdev.wallpaperchanger.model.CollectionRotationSetting
import com.ninecsdev.wallpaperchanger.model.ServiceState
import com.ninecsdev.wallpaperchanger.model.WallpaperCollection
import com.ninecsdev.wallpaperchanger.model.resolveDisplayName
import com.ninecsdev.wallpaperchanger.ui.components.CollectionGridItem
import com.ninecsdev.wallpaperchanger.ui.designsystem.NothingButton
import com.ninecsdev.wallpaperchanger.ui.designsystem.NothingButtonVariant
import com.ninecsdev.wallpaperchanger.ui.components.CollectionPreviewState
import com.ninecsdev.wallpaperchanger.ui.designsystem.StatusLed
import com.ninecsdev.wallpaperchanger.ui.designsystem.NothingSnackbarHost
import com.ninecsdev.wallpaperchanger.ui.components.getVisualsForState
import com.ninecsdev.wallpaperchanger.ui.theme.NothingBlack
import com.ninecsdev.wallpaperchanger.ui.theme.NothingType
import com.ninecsdev.wallpaperchanger.ui.theme.NothingWhite
import com.ninecsdev.wallpaperchanger.ui.theme.WallpaperChangerTheme
import com.ninecsdev.wallpaperchanger.R
import com.ninecsdev.wallpaperchanger.ui.collectionlist.components.CollectionTileContextMenu
import com.ninecsdev.wallpaperchanger.ui.collectionlist.components.CreateCollectionCard
import com.ninecsdev.wallpaperchanger.ui.collectionlist.components.EditCollectionCard
import com.ninecsdev.wallpaperchanger.ui.collectionlist.components.SortDropdown

@OptIn(ExperimentalMaterial3Api::class)
@Suppress("ModifierParameter") // addButtonModifier goes on the add button, not on the screen's root
@Composable
fun CollectionListScreen(
    uiState: CollectionListUiState,
    actions: CollectionListActions,
    snackbarHostState: SnackbarHostState,
    onCollectionClick: (Long) -> Unit,
    onEditCollection: (Long) -> Unit,
    onBackClick: () -> Unit,
    // Composites wired in CollectionListRoute: they pair a ViewModel call with a
    // launcher, navigation, or service-lifecycle side effect this screen can't own
    onFolderSelect: () -> Unit,
    onPhotosSelect: () -> Unit,
    onCreateCollection: (name: String, rule: CropRule) -> Unit,
    onDeleteCollection: () -> Unit,
    onRestoreBackup: () -> Unit,
    tileModifier: @Composable (collectionId: Long) -> Modifier = { Modifier },
    addButtonModifier: Modifier = Modifier
) {
    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            snackbarHost = { NothingSnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.collections_title),
                            style = NothingType.titleCaps
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onBackClick) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back),
                                tint = NothingWhite
                            )
                        }
                    },
                    actions = {
                        val (ledColor, _) = getVisualsForState(uiState.serviceState)
                        StatusLed(
                            color = ledColor,
                            isPulsing = uiState.serviceState is ServiceState.Loading || uiState.serviceState is ServiceState.Stopping,
                            modifier = Modifier.padding(end = 16.dp)
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = NothingBlack,
                        titleContentColor = NothingWhite
                    )
                )
            },
            floatingActionButton = {
                FloatingActionButton(
                    onClick = { actions.toggleCreateModal(true) },
                    modifier = addButtonModifier,
                    containerColor = NothingWhite,
                    contentColor = NothingBlack,
                    shape = MaterialTheme.shapes.large
                ) {
                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.cd_add_collection))
                }
            },
            containerColor = NothingBlack
        ) { padding ->
            Column(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp)
                ) {
                    SortDropdown(
                        selected = uiState.sortOrder,
                        onSelected = actions::setSortOrder
                    )
                }

                if (uiState.allCollections.isEmpty()) {
                    EmptyCollectionsView(onRestoreBackup = onRestoreBackup)
                } else {
                    // Each screen rotating its own collection, whether or not that is in effect right now
                    val isSplit = remember(uiState.allCollections) {
                        uiState.allCollections.find { it.isLockCollection }?.id != uiState.allCollections.find { it.isHomeCollection }?.id
                    }

                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        contentPadding = PaddingValues(20.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalArrangement = Arrangement.spacedBy(32.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(uiState.allCollections, key = { it.id }) { collection ->
                            CollectionTileContextMenu(
                                isPinned = collection.isPinned,
                                isLockCollection = collection.isLockCollection,
                                isHomeCollection = collection.isHomeCollection,
                                isSplit = isSplit,
                                onTogglePin = { actions.togglePinned(collection.id) },
                                onAssign = { screens -> actions.assignCollection(collection.id, screens) },
                                onEdit = { onEditCollection(collection.id) }
                            ) { onLongClick ->
                                CollectionGridItem(
                                    name = collection.resolveDisplayName(LocalContext.current::getString),
                                    state = uiState.previewStates[collection.id]
                                        ?: CollectionPreviewState(),
                                    onClick = { onCollectionClick(collection.id) },
                                    onLongClick = onLongClick,
                                    isPinned = collection.isPinned,
                                    tileModifier = tileModifier(collection.id)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (uiState.isShowingCreateModal) {
            CreateCollectionCard(
                isProcessing = uiState.isProcessing,
                hasError = uiState.createError,
                hasPendingFolder = uiState.hasPendingFolder,
                hasPendingPhotos = uiState.hasPendingPhotos,
                suggestedName = uiState.suggestedCollectionName,
                onDismiss = { actions.toggleCreateModal(false) },
                onFolderSelect = onFolderSelect,
                onPhotosSelect = onPhotosSelect,
                onCreateClick = onCreateCollection
            )
        }

        uiState.editingCollection?.let { collection ->
            EditCollectionCard(
                collection = collection,
                imageCount = uiState.previewStates[collection.id]?.totalCount ?: 0,
                isProcessing = uiState.isProcessing,
                excludedCount = uiState.editingExclusionCount,
                onDismiss = actions::closeEditModal,
                onRename = actions::renameEditingCollection,
                onCropRuleSelected = actions::setEditingCropRule,
                onRotationPolicySelected = actions::setEditingRotationPolicy,
                globalRotationPolicy = uiState.globalRotationPolicy,
                defaultWallpaper = uiState.editingDefaultWallpaper,
                onClearDefault = actions::clearEditingCollectionDefault,
                onDelete = onDeleteCollection,
                onSyncClick = actions::syncEditingCollection,
                onRestoreRemoved = actions::restoreRemovedImages,
                onAddShortcut = { actions.addShortcut(collection.id) }
            )
        }
    }
}

@Composable
private fun EmptyCollectionsView(onRestoreBackup: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.collections_empty_title),
            style = NothingType.titleCaps,
            color = NothingWhite.copy(alpha = 0.4f)
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.collections_empty_hint),
            style = NothingType.metaLabel,
            color = NothingWhite.copy(alpha = 0.2f)
        )
        Spacer(modifier = Modifier.height(32.dp))
        NothingButton(
            text = stringResource(R.string.collections_empty_restore),
            onClick = onRestoreBackup,
            variant = NothingButtonVariant.SECONDARY,
            modifier = Modifier.padding(horizontal = 48.dp)
        )
    }
}

@Preview(showSystemUi = true, name = "Populated", backgroundColor = 0xFF000000)
@Composable
fun CollectionListScreenPopulatedPreview() {
    WallpaperChangerTheme {
        CollectionListScreen(
            uiState = CollectionListUiState(
                allCollections = listOf(
                    WallpaperCollection(id = 1, name = "AMOLED HIGH", type = CollectionType.FOLDER, createdAt = 0L, lastUsedAt = 0L),
                    WallpaperCollection(id = 2, name = "NATURE PACK", type = CollectionType.FOLDER, createdAt = 0L, lastUsedAt = 0L),
                    WallpaperCollection(id = 3, name = "Favourites", type = CollectionType.MANUAL, appRole = AppCollectionRole.FAVORITES, createdAt = 0L, lastUsedAt = 0L),
                    WallpaperCollection(id = 4, name = "MINIMALISM", type = CollectionType.FOLDER, createdAt = 0L, lastUsedAt = 0L)
                ),
                previewStates = mapOf(
                    1L to CollectionPreviewState(previewFiles = emptyList(), totalCount = 12),
                    2L to CollectionPreviewState(previewFiles = emptyList(), totalCount = 4),
                    3L to CollectionPreviewState(previewFiles = emptyList(), totalCount = 2),
                    4L to CollectionPreviewState(previewFiles = emptyList(), totalCount = 2)
                )
            ),
            actions = PreviewCollectionListActions,
            snackbarHostState = SnackbarHostState(),
            onCollectionClick = {},
            onEditCollection = {},
            onBackClick = {},
            onFolderSelect = {},
            onPhotosSelect = {},
            onCreateCollection = { _, _ -> },
            onDeleteCollection = {},
            onRestoreBackup = {}
        )
    }
}

@Preview(showSystemUi = true, name = "Empty", backgroundColor = 0xFF000000)
@Composable
fun CollectionListScreenEmptyPreview() {
    WallpaperChangerTheme {
        CollectionListScreen(
            uiState = CollectionListUiState(),
            actions = PreviewCollectionListActions,
            snackbarHostState = SnackbarHostState(),
            onCollectionClick = {},
            onEditCollection = {},
            onBackClick = {},
            onFolderSelect = {},
            onPhotosSelect = {},
            onCreateCollection = { _, _ -> },
            onDeleteCollection = {},
            onRestoreBackup = {}
        )
    }
}

private object PreviewCollectionListActions : CollectionListActions {
    override fun setSortOrder(order: CollectionSortOrder) {}
    override fun toggleCreateModal(show: Boolean) {}
    override fun closeEditModal() {}
    override fun renameEditingCollection(newName: String) {}
    override fun setEditingCropRule(rule: CropRule) {}
    override fun setEditingRotationPolicy(setting: CollectionRotationSetting) {}
    override fun clearEditingCollectionDefault() {}
    override fun syncEditingCollection() {}
    override fun restoreRemovedImages() {}
    override fun togglePinned(collectionId: Long) {}
    override fun assignCollection(collectionId: Long, screens: WallpaperDestination) {}
    override fun addShortcut(collectionId: Long) {}
}
