package com.ninecsdev.wallpaperchanger.ui.collectionimages.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ninecsdev.wallpaperchanger.logic.render.CropPlacement
import com.ninecsdev.wallpaperchanger.ui.collectionimages.CollectionImageActions
import com.ninecsdev.wallpaperchanger.ui.collectionimages.CollectionImageUiState
import com.ninecsdev.wallpaperchanger.ui.collectionimages.preview.PreviewFlight
import com.ninecsdev.wallpaperchanger.ui.thumbnails.GRID_COLUMNS

private const val FILTER_ROW_KEY = "filter-row"
private const val GRID_HEADER_ITEMS = 1

/** The filter row and the wallpapers' cells. Never shown empty */
@Composable
internal fun WallpaperGrid(
    uiState: CollectionImageUiState,
    actions: CollectionImageActions,
    flight: PreviewFlight,
    gridState: LazyGridState,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier
) {
    val previewedId = uiState.previewWallpaper?.id

    LazyVerticalGrid(
        columns = GridCells.Fixed(GRID_COLUMNS),
        state = gridState,
        contentPadding = contentPadding,
        modifier = modifier
    ) {
        // Always composed, so it stays index 0 and the scroll anchor while it expands
        item(key = FILTER_ROW_KEY, span = { GridItemSpan(maxLineSpan) }) {
            AnimatedVisibility(
                visible = uiState.filter != null,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                FilterChipRow(
                    chips = uiState.filterChips,
                    enabled = !uiState.isSelectionMode,
                    onChipClick = { actions.toggleFilterChip(it.dimension, it.answer) },
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }
        }
        items(uiState.visibleWallpapers, key = { it.id }) { wallpaper ->
            val isPreviewed = wallpaper.id == previewedId
            flight.sharedScope.WallpaperThumbnail(
                wallpaper = wallpaper,
                isSelected = wallpaper.id in uiState.selectedIds,
                isSelectionMode = uiState.isSelectionMode,
                isFavorite = wallpaper.fileId in uiState.favoriteFileIds,
                sharesPreviewBounds = isPreviewed && !flight.isSettled,
                hiddenForPreview = isPreviewed && flight.isOpen,
                previewHorizontalBias = if (isPreviewed && flight.framedByRule) CropPlacement.horizontalBias(uiState.collectionCropRule)
                                        else 0f,
                onAspectRatioResolved = { ratio -> flight.seedAspectRatio(wallpaper.id, ratio) },
                onClick = {
                    when {
                        uiState.isSelectionMode -> actions.toggleSelection(wallpaper.id)
                        !wallpaper.isAvailable -> actions.requestRelink(wallpaper)
                        else -> actions.openPreview(wallpaper)
                    }
                },
                onLongClick = {
                    if (!uiState.isSelectionMode) actions.enterSelectionMode(wallpaper.id)
                }
            )
        }
        if (uiState.visibleWallpapers.isEmpty() && uiState.wallpapers.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                FilterNoMatches(onClear = actions::clearFilter)
            }
        }
    }

    // Keeps the viewed wallpaper's cell composed and clear of the top bar, so a close has somewhere to fly to
    val currentWallpapers by rememberUpdatedState(uiState.visibleWallpapers)
    LaunchedEffect(previewedId) {
        if (previewedId == null) return@LaunchedEffect
        // Scrolling mid-flight would move the open's origin
        flight.awaitSettled()
        val index = currentWallpapers.indexOfFirst { it.id == previewedId }
        if (index >= 0 && !gridState.isFullyVisible(previewedId)) {
            // scrollToItem aligns to the content area start, which contentPadding keeps below the top bar
            gridState.scrollToItem(index + GRID_HEADER_ITEMS)
        }
    }
}

private fun LazyGridState.isFullyVisible(key: Any): Boolean {
    val cell = layoutInfo.visibleItemsInfo.find { it.key == key } ?: return false
    return cell.offset.y >= 0 && cell.offset.y + cell.size.height <= layoutInfo.viewportEndOffset
}
