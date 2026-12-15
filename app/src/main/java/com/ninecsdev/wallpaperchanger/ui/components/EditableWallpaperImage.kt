package com.ninecsdev.wallpaperchanger.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import coil3.size.Scale
import com.ninecsdev.wallpaperchanger.model.WallpaperImage
import com.ninecsdev.wallpaperchanger.util.Bitmaps
import com.ninecsdev.wallpaperchanger.logic.render.computeCanvasEditTransform
import kotlin.math.roundToInt
import com.ninecsdev.wallpaperchanger.ui.thumbnails.GRID_COLUMNS
import com.ninecsdev.wallpaperchanger.ui.thumbnails.GridThumbnail
import com.ninecsdev.wallpaperchanger.ui.thumbnails.LocalSourceStamps
import com.ninecsdev.wallpaperchanger.ui.thumbnails.original
import com.ninecsdev.wallpaperchanger.ui.thumbnails.sourceStamp
import com.ninecsdev.wallpaperchanger.ui.thumbnails.stampedCacheKey
import com.ninecsdev.wallpaperchanger.ui.thumbnails.wallpaperEditThumbCacheKey

/**
 * Draws a wallpaper as it will appear on the device. The Coil request is sized from the screen, not the
 * measured container, so shared-element flights that remeasure every frame never spam new loads.
 * [thumbnailZoom] loads the thumbnail a grid cell draws at that zoom, for a cell or anything smaller; null, the original.
 */
@Composable
internal fun EditableWallpaperImage(
    wallpaper: WallpaperImage,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    thumbnailZoom: Float? = null,
    placeholderMemoryCacheKey: String? = null,
) {
    val edit = requireNotNull(wallpaper.editParams) { "EditableWallpaperImage requires editParams; non-edited images render with a plain AsyncImage" }

    val context = LocalContext.current
    val (screenW, screenH) = remember { Bitmaps.getWallpaperCanvasSize(context) }
    val stamp = LocalSourceStamps.current[wallpaper.uriString]
    val model = remember(wallpaper.uriString, wallpaper.isAvailable, edit.zoom, thumbnailZoom, placeholderMemoryCacheKey, stamp) {
        val frameScale = if (thumbnailZoom != null) thumbnailZoom / GRID_COLUMNS else edit.zoom
        val targetW = (screenW * frameScale).roundToInt().coerceIn(1, screenW)
        val targetH = (screenH * frameScale).roundToInt().coerceIn(1, screenH)
        ImageRequest.Builder(context)
            .apply {
                if (thumbnailZoom != null) {
                    data(GridThumbnail(wallpaper.fileId, wallpaper.uriString, wallpaper.sourceType, wallpaper.isAvailable))
                    memoryCacheKey(wallpaperEditThumbCacheKey(wallpaper.uriString, thumbnailZoom))
                    sourceStamp(stamp)
                } else {
                    original(wallpaper, stamp)
                }
            }
            .size(targetW, targetH)
            .scale(if (thumbnailZoom == null || frameScale > 1f) Scale.FILL else Scale.FIT)
            .apply {
                placeholderMemoryCacheKey?.let { placeholderMemoryCacheKey(stampedCacheKey(it, stamp)) }
            }
            .build()
    }

    val painter = rememberAsyncImagePainter(model)

    Box(modifier = modifier.clipToBounds()) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (contentDescription == null) Modifier
                    else Modifier.semantics {
                        this.contentDescription = contentDescription
                        role = Role.Image
                    }
                )
                .drawBehind {
                    // Drawn at its own size under one float transform
                    val intrinsic = painter.intrinsicSize
                    // Nothing until a painter knows its size: a guessed aspect draws the wrong crop
                    if (!(intrinsic.width > 0f && intrinsic.height > 0f)) return@drawBehind
                    if (size.width <= 0f || size.height <= 0f) return@drawBehind

                    val t = computeCanvasEditTransform(
                        contentWidth = intrinsic.width,
                        contentHeight = intrinsic.height,
                        containerWidth = size.width,
                        containerHeight = size.height,
                        canvasWidth = screenW.toFloat(),
                        canvasHeight = screenH.toFloat(),
                        zoom = edit.zoom,
                        offsetX = edit.offsetX,
                        offsetY = edit.offsetY,
                    )
                    withTransform({
                        translate(left = t.drawX, top = t.drawY)
                        scale(t.scale, t.scale, pivot = Offset.Zero)
                    }) {
                        with(painter) { draw(intrinsic) }
                    }
                }
        )
    }
}