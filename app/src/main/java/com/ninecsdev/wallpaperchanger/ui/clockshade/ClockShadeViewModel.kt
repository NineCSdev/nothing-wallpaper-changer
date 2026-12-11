package com.ninecsdev.wallpaperchanger.ui.clockshade

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ninecsdev.wallpaperchanger.data.WallpaperRepository
import com.ninecsdev.wallpaperchanger.data.local.AppDataStore
import com.ninecsdev.wallpaperchanger.data.local.WallpaperRecordStore
import com.ninecsdev.wallpaperchanger.logic.atmosphere.AtmosphereTransition
import com.ninecsdev.wallpaperchanger.model.ClockShade
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperScreen
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ClockShadeViewModel @Inject constructor(
    private val appDataStore: AppDataStore,
    private val repository: WallpaperRepository,
    private val wallpaperRecordStore: WallpaperRecordStore,
    private val atmosphereTransition: AtmosphereTransition
) : ViewModel() {

    private val _uiState = MutableStateFlow(ClockShadeUiState())
    val uiState: StateFlow<ClockShadeUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val record = wallpaperRecordStore.snapshot()
            val backdropId = record.of(WallpaperScreen.LOCK).appliedWallpaperId ?: record.liveAtmosphereWallpaperId
            val backdrop = backdropId?.let { repository.getWallpaperById(it) } ?: repository.getDefaultWallpaper()
            _uiState.update { it.copy(shade = appDataStore.getClockShade(), backdrop = backdrop) }
        }
    }

    fun save(shade: ClockShade) {
        viewModelScope.launch {
            appDataStore.setClockShadeLook(shade)
            // Before exiting, which cancels this scope. A live engine re-renders its photo; a static
            // buffer picks the shade up at its next refill
            atmosphereTransition.reconcile()
            _uiState.update { it.copy(shouldExit = true) }
        }
    }
}
