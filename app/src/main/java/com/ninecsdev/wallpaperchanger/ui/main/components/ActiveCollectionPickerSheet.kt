package com.ninecsdev.wallpaperchanger.ui.main.components

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.ninecsdev.wallpaperchanger.R
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperDestination
import com.ninecsdev.wallpaperchanger.model.resolveDisplayName
import com.ninecsdev.wallpaperchanger.ui.components.CollectionPickerAction
import com.ninecsdev.wallpaperchanger.ui.components.CollectionPickerItem
import com.ninecsdev.wallpaperchanger.ui.components.CollectionPickerSheet
import com.ninecsdev.wallpaperchanger.ui.components.CollectionPreviewState
import com.ninecsdev.wallpaperchanger.ui.main.CollectionPickerSheetState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ActiveCollectionPickerSheet(
    state: CollectionPickerSheetState,
    target: WallpaperDestination,
    onPick: (Long) -> Unit,
    onDismiss: () -> Unit,
    onCreateCollection: () -> Unit
) {
    val context = LocalContext.current

    CollectionPickerSheet(
        title = stringResource(
            when (target) {
                WallpaperDestination.BOTH -> R.string.label_select_collection
                WallpaperDestination.LOCK -> R.string.label_select_lock_collection
                WallpaperDestination.HOME -> R.string.label_select_home_collection
            }
        ),
        items = state.collections.map { collection ->
            CollectionPickerItem(
                id = collection.id,
                name = collection.resolveDisplayName(context),
                previewState = state.previewStates[collection.id] ?: CollectionPreviewState(),
                isActive = collection.id == state.currentCollectionId,
                isPinned = collection.isPinned
            )
        },
        onItemClick = { onPick(it.id) },
        onDismiss = onDismiss,
        onCreateNew = onCreateCollection,
        action = state.lockCollectionId?.let { lockCollectionId ->
            CollectionPickerAction(stringResource(R.string.action_same_as_lock_screen)) { onPick(lockCollectionId) }
        }
    )
}
