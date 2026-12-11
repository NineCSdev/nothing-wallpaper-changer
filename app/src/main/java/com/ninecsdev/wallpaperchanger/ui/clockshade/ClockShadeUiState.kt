package com.ninecsdev.wallpaperchanger.ui.clockshade

import com.ninecsdev.wallpaperchanger.model.ClockShade
import com.ninecsdev.wallpaperchanger.model.WallpaperImage

/** [shade] is null until loaded; [backdrop] is whatever the lock screen shows, to aim the spot against. */
data class ClockShadeUiState(
    val shade: ClockShade? = null,
    val backdrop: WallpaperImage? = null,
    val shouldExit: Boolean = false
)
