package com.ninecsdev.wallpaperchanger.model.enums

/** One of the two screens a wallpaper can be on. */
enum class WallpaperScreen {
    LOCK,
    HOME
}

val WallpaperDestination.screens: Set<WallpaperScreen>
    get() = when (this) {
        WallpaperDestination.LOCK -> setOf(WallpaperScreen.LOCK)
        WallpaperDestination.HOME -> setOf(WallpaperScreen.HOME)
        WallpaperDestination.BOTH -> setOf(WallpaperScreen.LOCK, WallpaperScreen.HOME)
    }
