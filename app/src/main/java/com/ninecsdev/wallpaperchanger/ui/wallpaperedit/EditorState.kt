package com.ninecsdev.wallpaperchanger.ui.wallpaperedit

import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.ninecsdev.wallpaperchanger.logic.render.computeEditTransform
import com.ninecsdev.wallpaperchanger.model.EditParams
import com.ninecsdev.wallpaperchanger.ui.components.coerceOffset
import com.ninecsdev.wallpaperchanger.ui.wallpaperedit.components.EditHistory
import com.ninecsdev.wallpaperchanger.ui.wallpaperedit.components.MinZoom
import com.ninecsdev.wallpaperchanger.ui.wallpaperedit.components.applyEditGesture
import com.ninecsdev.wallpaperchanger.ui.wallpaperedit.components.calculateFitHeightZoom
import com.ninecsdev.wallpaperchanger.ui.wallpaperedit.components.coerceZoom

/**
 * One editing session. Every input (gesture, slider, typed value, button) changes [params] through
 * here, already in bounds, and calls [commit] when it ends to become one undo step.
 *
 * [params] changes every gesture frame, so read it where it is drawn. [isDirty], [canUndo],
 * [canPanX] and [canPanY] only invalidate their reader when the answer flips.
 */
@Stable
internal class EditorState {
    var params by mutableStateOf(WholePhoto)
        private set

    /** Width over height; 1 until the image loads. */
    var imageAspect by mutableFloatStateOf(1f)
        private set

    private var canvas by mutableStateOf(Size.Zero)
    private val history = EditHistory(WholePhoto)

    val isDirty by derivedStateOf { history.isChangedFromStart(params) }
    val canUndo by derivedStateOf { history.canUndo(params) }

    // An axis the scaled image doesn't overflow has no pan to give, live until measured
    val canPanX by derivedStateOf { transform()?.canPanX ?: true }
    val canPanY by derivedStateOf { transform()?.canPanY ?: true }

    /** Starts over from [saved], or the whole photo. */
    fun restore(saved: EditParams?) {
        val start = saved ?: WholePhoto
        // Coerced, so a legacy or corrupt value can't produce a bad frame
        params = EditParams(coerceZoom(start.zoom), coerceOffset(start.offsetX), coerceOffset(start.offsetY))
        history.reset(params)
    }

    fun onCanvasSize(size: Size) {
        if (!size.isEmpty()) canvas = size
    }

    fun onImageSize(size: Size) {
        if (size.width > 0f && size.height > 0f) imageAspect = size.width / size.height
    }

    fun setZoom(zoom: Float) { params = params.copy(zoom = coerceZoom(zoom)) }
    fun setOffsetX(offsetX: Float) { params = params.copy(offsetX = coerceOffset(offsetX)) }
    fun setOffsetY(offsetY: Float) { params = params.copy(offsetY = coerceOffset(offsetY)) }

    fun onGesture(centroid: Offset, pan: Offset, zoomDelta: Float) {
        params = applyEditGesture(
            zoom = params.zoom,
            offsetX = params.offsetX,
            offsetY = params.offsetY,
            centroidX = centroid.x,
            centroidY = centroid.y,
            panX = pan.x,
            panY = pan.y,
            gestureZoom = zoomDelta,
            containerWidth = canvas.width,
            containerHeight = canvas.height,
            imageAspectRatio = imageAspect
        )
    }

    fun showWholePhoto() { params = WholePhoto }

    fun fitHeight() {
        val viewAspect = if (canvas.isEmpty()) 1f else canvas.width / canvas.height
        params = EditParams(coerceZoom(calculateFitHeightZoom(imageAspect, viewAspect)), 0f, 0f)
        commit()
    }

    fun commit() = history.commit(params)

    fun undo() { params = history.undo(params) }

    private fun transform() = if (canvas.isEmpty()) null else computeEditTransform(
        contentWidth = imageAspect,
        contentHeight = 1f,
        containerWidth = canvas.width,
        containerHeight = canvas.height,
        zoom = params.zoom,
        offsetX = params.offsetX,
        offsetY = params.offsetY
    )

    private companion object {
        val WholePhoto = EditParams(zoom = MinZoom, offsetX = 0f, offsetY = 0f)
    }
}
