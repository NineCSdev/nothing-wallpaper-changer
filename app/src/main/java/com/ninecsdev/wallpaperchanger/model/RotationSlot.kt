package com.ninecsdev.wallpaperchanger.model

import com.ninecsdev.wallpaperchanger.model.enums.WallpaperDestination
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperScreen

/**
 * One rotation: the screens it writes ([address]) and the collection it draws from. A slot has exactly
 * one collection and two slots never share one, so the same collection on both screens is a single slot.
 */
data class RotationSlot(
    val address: WallpaperDestination,
    val collectionId: Long
) {
    /** Whose magazine, buffer and record entries it uses. A slot that writes both screens uses the lock screen's. */
    val screen: WallpaperScreen
        get() = if (address == WallpaperDestination.HOME) WallpaperScreen.HOME else WallpaperScreen.LOCK
}
