package com.ninecsdev.wallpaperchanger.model

/**
 * A soft dark spot drawn under the lock screen clock so it stays legible on bright wallpapers.
 * [x] and [y] are the spot's center as fractions of the visible screen.
 */
data class ClockShade(
    val enabled: Boolean = false,
    val x: Float = DEFAULT_X,
    val y: Float = DEFAULT_Y
) {
    companion object {
        const val DEFAULT_X = 0.5f
        const val DEFAULT_Y = 0.2f

        /** The spot is an ellipse; both radii are fractions of the screen width so its shape survives any aspect. */
        const val RADIUS_X = 0.5f
        const val RADIUS_Y = 0.25f

        /** Black's alpha at the center; it fades to nothing at the rim. */
        const val CENTER_ALPHA = 0.45f
    }
}
