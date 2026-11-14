package com.ninecsdev.wallpaperchanger.logic.render

import com.ninecsdev.wallpaperchanger.model.EditParams
import com.ninecsdev.wallpaperchanger.model.enums.CropRule

internal object CropPlacement {

    /** One scale for both axes: covers the target, or fits inside it for [CropRule.FIT]. */
    fun scale(rule: CropRule, sourceWidth: Float, sourceHeight: Float, targetWidth: Float, targetHeight: Float): Float {
        val widthRatio = targetWidth / sourceWidth
        val heightRatio = targetHeight / sourceHeight
        return when (rule) {
            CropRule.FIT -> minOf(widthRatio, heightRatio)
            CropRule.CENTER, CropRule.LEFT, CropRule.RIGHT -> maxOf(widthRatio, heightRatio)
        }
    }

    /** -1 flush left, 0 centred, 1 flush right across the spare width. Vertically always centred. */
    fun horizontalBias(rule: CropRule): Float = when (rule) {
        CropRule.LEFT -> -1f
        CropRule.RIGHT -> 1f
        CropRule.CENTER, CropRule.FIT -> 0f
    }

    /** Negative when the image overflows [space]. */
    fun offset(space: Float, size: Float, bias: Float): Float = (space - size) * (1f + bias) / 2f

    /** The edit params that frame content as [rule] does. Aspects are width / height, both > 0. */
    // TODO tests: see vault note tests/EditTransform Tests.md (crop rule as edit params)
    fun editParams(rule: CropRule, contentAspect: Float, canvasAspect: Float): EditParams {
        if (rule == CropRule.FIT) return EditParams(zoom = 1f, offsetX = 0f, offsetY = 0f)
        // Edit zoom is relative to fitting the whole content, so covering is the ratio of the two aspects
        val widthOverflow = contentAspect / canvasAspect
        val bias = horizontalBias(rule)
        return EditParams(
            zoom = maxOf(widthOverflow, 1f / widthOverflow),
            // A positive offset slides the content right, which shows its left edge
            offsetX = if (widthOverflow > 1f && bias != 0f) -bias else 0f,
            offsetY = 0f
        )
    }
}
