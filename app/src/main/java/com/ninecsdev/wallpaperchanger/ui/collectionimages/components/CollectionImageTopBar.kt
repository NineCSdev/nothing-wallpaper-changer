package com.ninecsdev.wallpaperchanger.ui.collectionimages.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.ninecsdev.wallpaperchanger.R
import com.ninecsdev.wallpaperchanger.model.resolveCollectionDisplayName
import com.ninecsdev.wallpaperchanger.ui.collectionimages.CollectionImageUiState
import com.ninecsdev.wallpaperchanger.ui.theme.NothingBlack
import com.ninecsdev.wallpaperchanger.ui.theme.NothingType
import com.ninecsdev.wallpaperchanger.ui.theme.NothingWhite

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CollectionImageTopBar(
    uiState: CollectionImageUiState,
    onBackClick: () -> Unit,
    onExitSelection: () -> Unit,
    onFilterClick: () -> Unit
) {
    TopAppBar(
        title = {
            if (uiState.isSelectionMode) {
                Text(
                    text = stringResource(R.string.image_screen_count_selected, uiState.selectedIds.size),
                    style = NothingType.titleCaps
                )
            } else {
                val title = resolveCollectionDisplayName(
                    LocalContext.current::getString, uiState.collectionName, uiState.isFavoritesCollection
                )
                Text(
                    text = title.uppercase(),
                    style = NothingType.titleCaps,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        navigationIcon = {
            if (uiState.isSelectionMode) {
                IconButton(onClick = onExitSelection) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.cd_exit_selection),
                        tint = NothingWhite
                    )
                }
            } else {
                IconButton(onClick = onBackClick) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = NothingWhite
                    )
                }
            }
        },
        actions = {
            // Stays visible but inert while selecting, so a filtered selection still says so
            if (uiState.showsFilterButton && (!uiState.isSelectionMode || uiState.filter != null)) {
                FilterButton(
                    isActive = uiState.filter != null,
                    enabled = !uiState.isSelectionMode,
                    onClick = onFilterClick
                )
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = NothingBlack,
            titleContentColor = NothingWhite
        )
    )
}
