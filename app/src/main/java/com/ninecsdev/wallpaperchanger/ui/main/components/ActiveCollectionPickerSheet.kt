package com.ninecsdev.wallpaperchanger.ui.main.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import com.ninecsdev.wallpaperchanger.R
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperDestination
import com.ninecsdev.wallpaperchanger.model.resolveDisplayName
import com.ninecsdev.wallpaperchanger.ui.components.CollectionBadge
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
    onStopRotating: () -> Unit,
    onDismiss: () -> Unit,
    onCreateCollection: () -> Unit
) {
    val context = LocalContext.current

    // Picking the other screen's collection merges the two, so its tile wears that screen's icon
    val otherScreenBadge = when (target) {
        WallpaperDestination.HOME -> CollectionBadge(Icons.Filled.Lock, stringResource(R.string.cd_lock_screen_collection))
        WallpaperDestination.LOCK -> CollectionBadge(Icons.Filled.Home, stringResource(R.string.cd_home_screen_collection))
        WallpaperDestination.BOTH -> null
    }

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
                name = collection.resolveDisplayName(context::getString),
                previewState = state.previewStates[collection.id] ?: CollectionPreviewState(),
                isActive = collection.id == state.currentCollectionId,
                isPinned = collection.isPinned,
                badge = otherScreenBadge.takeIf { collection.id == state.otherCollectionId }
            )
        },
        onItemClick = { onPick(it.id) },
        onDismiss = onDismiss,
        onCreateNew = onCreateCollection,
        action = state.otherCollectionId?.let {
            CollectionPickerAction(
                icon = ImageVector.vectorResource(R.drawable.icon_block),
                label = stringResource(R.string.action_stop_rotating_screen),
                onClick = onStopRotating
            )
        }
    )
}
