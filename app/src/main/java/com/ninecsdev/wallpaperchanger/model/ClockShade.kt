package com.ninecsdev.wallpaperchanger.model

/**
 * A soft dark spot drawn under the lock screen clock so it stays legible on bright wallpapers.
 * [x] and [y] are the spot's center as fractions of the visible screen. The spot is an ellipse whose
 * [radiusX] and [radiusY] are both fractions of the screen width. [darkness] is black's alpha at the center.
 */
data class ClockShade(
    val enabled: Boolean = false,
    val x: Float = DEFAULT_X,
    val y: Float = DEFAULT_Y,
    val radiusX: Float = DEFAULT_RADIUS_X,
    val radiusY: Float = DEFAULT_RADIUS_Y,
    val darkness: Float = DEFAULT_DARKNESS
) {
    fun coerced() = copy(
        x = x.coerceIn(0f, 1f),
        y = y.coerceIn(0f, 1f),
        radiusX = radiusX.coerceIn(RADIUS_RANGE),
        radiusY = radiusY.coerceIn(RADIUS_RANGE),
        darkness = darkness.coerceIn(DARKNESS_RANGE)
    )

    companion object {
        const val DEFAULT_X = 0.5f
        const val DEFAULT_Y = 0.2f
        const val DEFAULT_RADIUS_X = 0.5f
        const val DEFAULT_RADIUS_Y = 0.25f
        const val DEFAULT_DARKNESS = 0.45f

        val RADIUS_RANGE = 0.1f..0.6f
        val DARKNESS_RANGE = 0.15f..0.8f
    }
}
