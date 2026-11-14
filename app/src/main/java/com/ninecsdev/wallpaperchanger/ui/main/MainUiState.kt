package com.ninecsdev.wallpaperchanger.ui.main

import com.ninecsdev.wallpaperchanger.model.ServiceState
import com.ninecsdev.wallpaperchanger.model.WallpaperCollection
import com.ninecsdev.wallpaperchanger.model.WallpaperImage
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperDestination
import com.ninecsdev.wallpaperchanger.ui.components.CollectionPreviewState

/**
 * Open while [target] names the screens the pick is for. [collections] and [previewStates] are only
 * populated while it is open. [currentCollectionId] is what those screens rotate now, and
 * [lockCollectionId] is set when the pick can instead rejoin the lock screen's collection.
 */
data class CollectionPickerSheetState(
    val target: WallpaperDestination? = null,
    val collections: List<WallpaperCollection> = emptyList(),
    val previewStates: Map<Long, CollectionPreviewState> = emptyMap(),
    val currentCollectionId: Long? = null,
    val lockCollectionId: Long? = null
)

/** A rotation in effect, as the main card lists it. A pick made from it is for [target]. */
data class CollectionRow(
    val target: WallpaperDestination,
    val collection: WallpaperCollection,
    val images: List<WallpaperImage> = emptyList()
)

data class MainUiState(
    val serviceState: ServiceState = ServiceState.Loading,

    /** Empty with no collection assigned; two when each screen rotates its own. */
    val collectionRows: List<CollectionRow> = emptyList(),
    /** Whether a different collection per screen can take effect: static delivery to both screens. */
    val canSplit: Boolean = false,

    val defaultWallpaper: WallpaperImage? = null,
    val revertToDefaultOnStop: Boolean = true,
    val isApplyingDefault: Boolean = false,

    val mediaAccessLostCount: Int = 0,

    val pickerSheet: CollectionPickerSheetState = CollectionPickerSheetState()
) {
    val isStartEnabled: Boolean
        get() = serviceState is ServiceState.Stopped

    val isStopEnabled: Boolean
        get() = serviceState is ServiceState.Running ||
            serviceState is ServiceState.Paused ||
            serviceState is ServiceState.PausedDnd
}