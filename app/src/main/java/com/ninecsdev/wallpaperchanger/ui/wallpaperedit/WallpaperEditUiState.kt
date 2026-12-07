package com.ninecsdev.wallpaperchanger.ui.wallpaperedit

import com.ninecsdev.wallpaperchanger.model.ClockShade
import com.ninecsdev.wallpaperchanger.model.EditParams
import com.ninecsdev.wallpaperchanger.model.WallpaperImage

data class WallpaperEditUiState(
    val wallpaper: WallpaperImage? = null,
    val entryFraming: EditParams? = null,
    val clockShade: ClockShade? = null,
    val clockShadeOff: Boolean = false,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val shouldExit: Boolean = false,
    val saveError: Boolean = false
)
