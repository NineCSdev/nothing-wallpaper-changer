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
internal fun ClockShadeOverlay(shade: ClockShade, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val brush = Brush.radialGradient(
            0f to Color.Black.copy(alpha = shade.darkness),
            0.5f to Color.Black.copy(alpha = shade.darkness * 2f / 3f),
            1f to Color.Transparent,
            center = Offset.Zero,
            radius = 1f
        )
        withTransform({
            translate(shade.x * size.width, shade.y * size.height)
            scale(shade.radiusX * size.width, shade.radiusY * size.width, pivot = Offset.Zero)
        }) {
            drawCircle(brush = brush, radius = 1f, center = Offset.Zero)
        }
    }
}
