package com.ninecsdev.wallpaperchanger.logic.render

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.withSave
import com.ninecsdev.wallpaperchanger.model.ClockShade

/** Draws the [ClockShade] spot into the part of a bitmap the panel actually shows. */
internal object ClockShadeSpot {

    private val STOPS = floatArrayOf(0f, 0.5f, 1f)

    fun draw(canvas: Canvas, visible: RectF, shade: ClockShade) {
        val centerAlpha = (ClockShade.CENTER_ALPHA * 255).toInt()
        val colors = intArrayOf(
            Color.argb(centerAlpha, 0, 0, 0),
            Color.argb(centerAlpha * 2 / 3, 0, 0, 0),
            Color.TRANSPARENT
        )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            // A unit-circle gradient stretched into the ellipse by the canvas transform below
            shader = RadialGradient(0f, 0f, 1f, colors, STOPS, Shader.TileMode.CLAMP)
            // Smooth dark gradients band visibly on a photo without dithering
            isDither = true
        }

        canvas.withSave {
            clipRect(visible)
            translate(visible.left + shade.x * visible.width(), visible.top + shade.y * visible.height())
            scale(ClockShade.RADIUS_X * visible.width(), ClockShade.RADIUS_Y * visible.width())
            drawCircle(0f, 0f, 1f, paint)
        }
    }
}
