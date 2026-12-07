package com.ninecsdev.wallpaperchanger.ui.clockshade

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.ninecsdev.wallpaperchanger.model.ClockShade
import com.ninecsdev.wallpaperchanger.ui.theme.NothingBlack
import com.ninecsdev.wallpaperchanger.ui.theme.NothingWhite

private val FrameCorner = 16.dp
private val HandleRadius = 6.dp
private val HandleTouchRadius = 24.dp

private enum class Grip { MOVE, LEFT, RIGHT, TOP, BOTTOM }

/**
 * The shade's bounds with a handle on each side, over a container that stands for the screen. Dragging inside
 * moves the shade and a handle resizes it about its center. The shade may overflow the screen, but its center
 * stays on it.
 */
@Composable
internal fun ClockShadeFrame(shade: ClockShade, onChange: (ClockShade) -> Unit, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val latestShade by rememberUpdatedState(shade)
    val latestOnChange by rememberUpdatedState(onChange)

    Canvas(
        modifier = modifier
            // Side handles can sit at the screen edges, where a drag would otherwise trigger the back gesture
            .systemGestureExclusion { coordinates -> handleArea(latestShade, coordinates.size.toSize(), Grip.LEFT, density) }
            .systemGestureExclusion { coordinates -> handleArea(latestShade, coordinates.size.toSize(), Grip.RIGHT, density) }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val screen = size.toSize()
                    val grip = gripAt(latestShade.bounds(screen), down.position, HandleTouchRadius.toPx()) ?: return@awaitEachGesture
                    // Gestures outrun recomposition, so the drag builds on its own copy
                    var working = latestShade
                    down.consume()
                    drag(down.id) { change ->
                        working = working.dragged(grip, change.positionChange(), screen)
                        change.consume()
                        latestOnChange(working)
                    }
                }
            }
    ) {
        val bounds = shade.bounds(size)
        val corner = CornerRadius(FrameCorner.toPx())
        // A dark halo keeps the white frame visible over bright wallpapers
        drawRoundRect(NothingBlack.copy(alpha = 0.25f), bounds.topLeft, bounds.size, corner, style = Stroke(3.dp.toPx()))
        drawRoundRect(NothingWhite, bounds.topLeft, bounds.size, corner, style = Stroke(1.5.dp.toPx()))
        handles(bounds).values.forEach { center ->
            drawCircle(NothingBlack.copy(alpha = 0.25f), HandleRadius.toPx() + 1.dp.toPx(), center)
            drawCircle(NothingWhite, HandleRadius.toPx(), center)
        }
    }
}

private fun ClockShade.bounds(screen: Size): Rect {
    val cx = x * screen.width
    val cy = y * screen.height
    val rx = radiusX * screen.width
    val ry = radiusY * screen.width
    return Rect(cx - rx, cy - ry, cx + rx, cy + ry)
}

private fun handles(bounds: Rect) = mapOf(
    Grip.LEFT to bounds.centerLeft,
    Grip.RIGHT to bounds.centerRight,
    Grip.TOP to bounds.topCenter,
    Grip.BOTTOM to bounds.bottomCenter
)

private fun handleArea(shade: ClockShade, screen: Size, grip: Grip, density: Density): Rect =
    Rect(handles(shade.bounds(screen)).getValue(grip), with(density) { HandleTouchRadius.toPx() })

/** The nearest handle within reach, else [Grip.MOVE] inside the frame, else null. */
private fun gripAt(bounds: Rect, touch: Offset, reach: Float): Grip? =
    handles(bounds).entries
        .map { (grip, center) -> grip to (center - touch).getDistance() }
        .filter { (_, distance) -> distance <= reach }
        .minByOrNull { (_, distance) -> distance }
        ?.first
        ?: Grip.MOVE.takeIf { bounds.contains(touch) }

private fun ClockShade.dragged(grip: Grip, delta: Offset, screen: Size): ClockShade = when (grip) {
    Grip.MOVE -> copy(x = x + delta.x / screen.width, y = y + delta.y / screen.height)
    Grip.LEFT -> copy(radiusX = radiusX - delta.x / screen.width)
    Grip.RIGHT -> copy(radiusX = radiusX + delta.x / screen.width)
    Grip.TOP -> copy(radiusY = radiusY - delta.y / screen.width)
    Grip.BOTTOM -> copy(radiusY = radiusY + delta.y / screen.width)
}.coerced()
