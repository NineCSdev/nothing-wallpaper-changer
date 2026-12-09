package com.ninecsdev.wallpaperchanger.ui.tilepicker

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ninecsdev.wallpaperchanger.data.WallpaperRepository
import com.ninecsdev.wallpaperchanger.data.local.AppDataStore
import com.ninecsdev.wallpaperchanger.model.WallpaperCollection
import com.ninecsdev.wallpaperchanger.model.pinnedFirst
import com.ninecsdev.wallpaperchanger.ui.components.CollectionPreviewState
import com.ninecsdev.wallpaperchanger.ui.components.asPreviewStates
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class TilePickerUiState(
    val collections: List<WallpaperCollection>,
    val previewStates: Map<Long, CollectionPreviewState>,
    val targetId: Long?
)

@HiltViewModel
class TilePickerViewModel @Inject constructor(
    repository: WallpaperRepository,
    appDataStore: AppDataStore
) : ViewModel() {

    /** Null until loaded, so an empty list really means no collections. */
    val uiState: StateFlow<TilePickerUiState?> = combine(
        repository.getAllCollections(),
        repository.observeCollectionPreviews(),
        appDataStore.collectionTileTargetFlow()
    ) { all, previews, targetId ->
        TilePickerUiState(
            // The collection grid's order: pinned first, then most recently used
            collections = all.filterNot { it.isDefaults }.sortedByDescending { it.lastUsedAt }.pinnedFirst(),
            previewStates = previews.asPreviewStates(),
            targetId = targetId
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}
