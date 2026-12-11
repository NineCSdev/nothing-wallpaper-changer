package com.ninecsdev.wallpaperchanger.ui.automationpicker

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ninecsdev.wallpaperchanger.data.WallpaperRepository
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

data class AutomationPickerUiState(
    val collections: List<WallpaperCollection>,
    val previewStates: Map<Long, CollectionPreviewState>
)

@HiltViewModel
class AutomationPickerViewModel @Inject constructor(repository: WallpaperRepository) : ViewModel() {

    /** Null until loaded, so an empty list really means no collections. */
    val uiState: StateFlow<AutomationPickerUiState?> = combine(
        repository.getAllCollections(),
        repository.observeCollectionPreviews()
    ) { all, previews ->
        AutomationPickerUiState(
            collections = all.filterNot { it.isDefaults }.sortedByDescending { it.lastUsedAt }.pinnedFirst(),
            previewStates = previews.asPreviewStates()
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}
