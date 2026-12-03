package com.ninecsdev.wallpaperchanger.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import com.ninecsdev.wallpaperchanger.model.ClockShade

/** The [ClockShade] spot as the renderer draws it, over a container that stands for the screen. */
@Composable
internal fun ClockShadeOverlay(x: Float, y: Float, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val brush = Brush.radialGradient(
            0f to Color.Black.copy(alpha = ClockShade.CENTER_ALPHA),
            0.5f to Color.Black.copy(alpha = ClockShade.CENTER_ALPHA * 2f / 3f),
            1f to Color.Transparent,
            center = Offset.Zero,
            radius = 1f
        )
        withTransform({
            translate(x * size.width, y * size.height)
            scale(ClockShade.RADIUS_X * size.width, ClockShade.RADIUS_Y * size.width, pivot = Offset.Zero)
        }) {
            drawCircle(brush = brush, radius = 1f, center = Offset.Zero)
        }
    }
}
