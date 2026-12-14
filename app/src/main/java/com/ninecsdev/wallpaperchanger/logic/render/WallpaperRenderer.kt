package com.ninecsdev.wallpaperchanger.logic.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import com.ninecsdev.wallpaperchanger.util.Log
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import com.ninecsdev.wallpaperchanger.data.local.AppDataStore
import com.ninecsdev.wallpaperchanger.logic.atmosphere.RenderedAtmosphere
import com.ninecsdev.wallpaperchanger.logic.atmosphere.SeedExtractor
import com.ninecsdev.wallpaperchanger.logic.atmosphere.protocol.VertexInfo
import com.ninecsdev.wallpaperchanger.model.ClockShade
import com.ninecsdev.wallpaperchanger.model.EditParams
import com.ninecsdev.wallpaperchanger.model.WallpaperImage
import com.ninecsdev.wallpaperchanger.model.enums.CropRule
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperMode
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperZoomFix
import com.ninecsdev.wallpaperchanger.util.Bitmaps
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Renders a wallpaper for a destination mode: decode, edit transform or crop rule, the framing that
 * mode needs, then the [ClockShade] when the render reaches the lock screen. Edit params bypass the
 * collection's [CropRule]. The mode is named by the entry point, never resolved here, because a source
 * rendered for the system picker precedes the engine going live.
 */
@Singleton
class WallpaperRenderer @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val appDataStore: AppDataStore,
    private val seedExtractor: SeedExtractor
) {
    private companion object {
        const val TAG = "WallpaperRenderer"
        const val BLUR_DOWNSCALE_FACTOR = 24
        const val EDIT_DECODE_SCALE = 2
    }

    /**
     * The platform's parallax zoom differs by mode. Static pads so the platform's crop eats the padding,
     * or does nothing. Atmosphere has no platform crop: zoom fix off crops in ourselves to match the static
     * framing, and blurred/edge needs nothing (padding would leave permanent bars).
     */
    private enum class Framing { NONE, PAD_BLURRED, PAD_EDGE, CROP_IN }

    private data class TargetSize(
        val width: Int, val height: Int
    )

    private data class BitmapPlacement(
        val scale: Float,
        val xOffset: Float,
        val yOffset: Float
    ) {
        fun toMatrix() = Matrix().apply {
            postScale(scale, scale)
            postTranslate(xOffset, yOffset)
        }
    }

    /** Read per call, so a zoom-fix change applies from the next refill without a service restart. */
    private suspend fun framing(mode: WallpaperMode): Framing {
        val zoomFix = appDataStore.getWallpaperZoomFix()
        if (mode == WallpaperMode.ATMOSPHERE) {
            return if (zoomFix == WallpaperZoomFix.OFF) Framing.CROP_IN else Framing.NONE
        }
        return when (zoomFix) {
            WallpaperZoomFix.OFF -> Framing.NONE
            WallpaperZoomFix.BLURRED -> Framing.PAD_BLURRED
            WallpaperZoomFix.EDGE -> Framing.PAD_EDGE
        }
    }

    /**
     * Names what a render of [wallpaper] depends on (image, edit, crop rule, zoom fix, clock shade), so two
     * renders can be compared without decoding anything. The part before the first `|` names the image.
     */
    suspend fun renderKey(wallpaper: WallpaperImage, cropRule: CropRule, onLock: Boolean = true): String {
        val edit = wallpaper.editParams
        val editKey = if (edit == null) "none" else "${edit.zoom},${edit.offsetX},${edit.offsetY}"
        val shadeKey = clockShadeFor(wallpaper, onLock)?.let { "${it.x},${it.y},${it.radiusX},${it.radiusY},${it.darkness}" } ?: "none"
        return "${wallpaper.id}|$editKey|$cropRule|${appDataStore.getWallpaperZoomFix().name}|$shadeKey"
    }

    /** Null when the render gets no shade: switched off, opted out, or not reaching the lock screen. */
    internal suspend fun clockShadeFor(wallpaper: WallpaperImage, onLock: Boolean): ClockShade? {
        if (!onLock || wallpaper.clockShadeOff) return null
        return appDataStore.getClockShade().takeIf { it.enabled }
    }

    /**
     * The caller owns the bitmap and must recycle it. Returns pixels rather than a file because
     * callers encode them in memory for `setStream`. [onLock]: the write includes the lock screen, so it gets the clock shade.
     * [beforeShade] sees the finished pixels just before the shade is drawn into them, and only when one is.
     */
    suspend fun renderForStatic(
        wallpaper: WallpaperImage,
        cropRule: CropRule,
        onLock: Boolean,
        beforeShade: (suspend (Bitmap) -> Unit)? = null
    ): Bitmap? {
        return try {
            renderStatic(wallpaper, cropRule, onLock, beforeShade)
        } catch (e: CancellationException) {
            // A canceled render must abort, not be reported as a failed one
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to render wallpaper ${wallpaper.id} for static delivery", e)
            null
        }
    }

    /**
     * The caller owns the bitmap and must recycle it. The palette cannot be derived from the returned
     * pixels (see [RenderedAtmosphere]).
     */
    suspend fun renderForAtmosphere(wallpaper: WallpaperImage, cropRule: CropRule): RenderedAtmosphere? {
        return try {
            renderAtmosphere(wallpaper, cropRule)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to render wallpaper ${wallpaper.id} for atmosphere delivery", e)
            null
        }
    }

    /** Screen-fitted photo plus static framing. Failures propagate so callers can classify them. */
    internal suspend fun renderStatic(
        wallpaper: WallpaperImage,
        cropRule: CropRule,
        onLock: Boolean,
        beforeShade: (suspend (Bitmap) -> Unit)? = null
    ): Bitmap? {
        val screenBitmap = withDecodedSource(wallpaper) { source, targetSize ->
            drawFitted(source, targetSize, fittedMatrix(source, targetSize, wallpaper.editParams, cropRule))
        } ?: return null

        val framing = framing(WallpaperMode.STATIC)
        val visible = visibleWindow(screenBitmap.width, screenBitmap.height, framing, WallpaperMode.STATIC)
        val framed = frameAndRecycle(screenBitmap, framing)
        val shade = clockShadeFor(wallpaper, onLock) ?: return framed
        try {
            beforeShade?.invoke(framed)
        } catch (e: Throwable) {
            framed.recycle()
            throw e
        }
        ClockShadeSpot.draw(Canvas(framed), visible, shade)
        return framed
    }

    /**
     * Seeds come from the screen-fitted photo before framing, so the zoom fix never changes colors; only
     * anchors follow it. Failures propagate so callers can classify them.
     */
    internal suspend fun renderAtmosphere(
        wallpaper: WallpaperImage,
        cropRule: CropRule
    ): RenderedAtmosphere? {
        val framing = framing(WallpaperMode.ATMOSPHERE)
        val (framed, seeds) = withDecodedSource(wallpaper) { source, targetSize ->
            val toScreen = fittedMatrix(source, targetSize, wallpaper.editParams, cropRule)
            val screenBitmap = drawFitted(source, targetSize, toScreen)
            val seeds = try {
                seedExtractor.extract(screenBitmap)
            } catch (e: Throwable) {
                screenBitmap.recycle()
                throw e
            }
            if (framing != Framing.CROP_IN) return@withDecodedSource screenBitmap to seeds
            screenBitmap.recycle()
            drawFitted(source, targetSize, toScreen.apply { postConcat(cropInMatrix(targetSize)) }) to seeds
        } ?: return null
        // The engine shows the photo only in the lock state, so the shade never reaches the home screen
        clockShadeFor(wallpaper, onLock = true)?.let {
            ClockShadeSpot.draw(Canvas(framed), visibleWindow(framed.width, framed.height, framing, WallpaperMode.ATMOSPHERE), it)
        }
        return RenderedAtmosphere(bitmap = framed, seeds = anchorsWithin(seeds, framing))
    }

    /** Where the panel's view falls in the delivered bitmap, given the screen-fitted size it was framed from.*/
    private fun visibleWindow(width: Int, height: Int, framing: Framing, mode: WallpaperMode): RectF = when {
        framing == Framing.PAD_BLURRED || framing == Framing.PAD_EDGE -> {
            val insetX = ParallaxZoom.padInset(width).toFloat()
            val insetY = ParallaxZoom.padInset(height).toFloat()
            RectF(insetX, insetY, insetX + width, insetY + height)
        }
        mode == WallpaperMode.STATIC -> {
            val insetX = ParallaxZoom.cropInset(width).toFloat()
            val insetY = ParallaxZoom.cropInset(height).toFloat()
            RectF(insetX, insetY, width - insetX, height - insetY)
        }
        else -> RectF(0f, 0f, width.toFloat(), height.toFloat())
    }

    /**
     * [Framing.CROP_IN] moves every point of the photo, so positions follow it though colors do not.
     * The scan reads a narrower window than it keeps, so a mapped anchor always lands inside.
     */
    private fun anchorsWithin(seeds: List<VertexInfo>, framing: Framing): List<VertexInfo> = when (framing) {
        Framing.NONE -> seeds
        Framing.CROP_IN -> seeds.map { seed ->
            seed.copy(
                x = ParallaxZoom.photoToDelivered(seed.x, seed.bitmapWidth),
                y = ParallaxZoom.photoToDelivered(seed.y, seed.bitmapHeight)
            )
        }
        // Not reachable for an atmosphere render
        Framing.PAD_BLURRED, Framing.PAD_EDGE -> seeds
    }

    /** [block] borrows the decoded source, which is recycled after it. Null only when the source could not be decoded. */
    private suspend fun <T> withDecodedSource(
        wallpaper: WallpaperImage,
        block: suspend (source: Bitmap, targetSize: TargetSize) -> T
    ): T? = withContext(Dispatchers.IO) {
        val targetSize = getTargetSize()
        val sourceBitmap = decodeSourceBitmap(
            wallpaper.uriString.toUri(),
            targetSize,
            oversample = if (wallpaper.editParams != null) EDIT_DECODE_SCALE else 1
        ) ?: return@withContext null

        try {
            block(sourceBitmap, targetSize)
        } finally {
            sourceBitmap.recycle()
        }
    }

    private fun frameAndRecycle(screenBitmap: Bitmap, framing: Framing): Bitmap {
        val zoomFix = when (framing) {
            Framing.NONE -> return screenBitmap
            Framing.PAD_BLURRED -> WallpaperZoomFix.BLURRED
            Framing.PAD_EDGE -> WallpaperZoomFix.EDGE
            Framing.CROP_IN -> error("Crop-in is drawn together with the photo, never applied to a rendered bitmap")
        }
        return addZoomFixPadding(screenBitmap, zoomFix).also { screenBitmap.recycle() }
    }

    private fun getTargetSize(): TargetSize {
        val (width, height) = Bitmaps.getWallpaperCanvasSize(appContext)
        return TargetSize(width, height)
    }

    private fun decodeSourceBitmap(sourceUri: Uri, targetSize: TargetSize, oversample: Int = 1): Bitmap? {
        val reqW = targetSize.width * oversample
        val reqH = targetSize.height * oversample
        return Bitmaps.decodeSampledBitmap(appContext, sourceUri, reqW, reqH)
    }

    /**
     * Reproduces the platform's parallax crop, which live-wallpaper surfaces never get: the center region
     * scaled back to fill the screen. Applied after [fittedMatrix], the crop costs no extra resample.
     */
    private fun cropInMatrix(targetSize: TargetSize): Matrix {
        val width = targetSize.width.toFloat()
        val height = targetSize.height.toFloat()
        val insetX = ParallaxZoom.cropInset(targetSize.width).toFloat()
        val insetY = ParallaxZoom.cropInset(targetSize.height).toFloat()
        return Matrix().apply {
            setRectToRect(RectF(insetX, insetY, width - insetX, height - insetY), RectF(0f, 0f, width, height), Matrix.ScaleToFit.FILL)
        }
    }

    /** Edit params win over [cropRule]; their geometry comes from [computeEditTransform], so the result matches what the editor showed. */
    private fun fittedMatrix(source: Bitmap, targetSize: TargetSize, editParams: EditParams?, cropRule: CropRule): Matrix =
        if (editParams != null) {
            computeEditTransform(
                contentWidth = source.width.toFloat(),
                contentHeight = source.height.toFloat(),
                containerWidth = targetSize.width.toFloat(),
                containerHeight = targetSize.height.toFloat(),
                zoom = editParams.zoom,
                offsetX = editParams.offsetX,
                offsetY = editParams.offsetY
            ).let { BitmapPlacement(it.scale, it.drawX, it.drawY) }
        } else {
            calculateBitmapPlacement(source.width, source.height, targetSize, cropRule)
        }.toMatrix()

    /** Black first, so whatever the photo does not cover (a fitted or zoomed-out photo) stays clean. */
    private fun drawFitted(source: Bitmap, targetSize: TargetSize, matrix: Matrix): Bitmap {
        val output = createBitmap(targetSize.width, targetSize.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(Color.BLACK)
        canvas.drawBitmap(source, matrix, Bitmaps.createRenderPaint())
        return output
    }

    private fun calculateBitmapPlacement(
        sourceWidth: Int,
        sourceHeight: Int,
        targetSize: TargetSize,
        rule: CropRule
    ): BitmapPlacement {
        val targetWidth = targetSize.width.toFloat()
        val targetHeight = targetSize.height.toFloat()
        val scale = CropPlacement.scale(rule, sourceWidth.toFloat(), sourceHeight.toFloat(), targetWidth, targetHeight)
        val xOffset = CropPlacement.offset(targetWidth, sourceWidth * scale, CropPlacement.horizontalBias(rule))
        val yOffset = CropPlacement.offset(targetHeight, sourceHeight * scale, 0f)

        return BitmapPlacement(scale, xOffset, yOffset)
    }

    private fun addZoomFixPadding(screenBitmap: Bitmap, zoomFix: WallpaperZoomFix): Bitmap {
        val targetW = screenBitmap.width
        val targetH = screenBitmap.height

        // Full resolution plus padding for the platform's presentation zoom to consume
        val insetX = ParallaxZoom.padInset(targetW)
        val insetY = ParallaxZoom.padInset(targetH)
        val paddedW = targetW + insetX * 2
        val paddedH = targetH + insetY * 2

        val padded = createBitmap(paddedW, paddedH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(padded)
        val paint = Bitmaps.createRenderPaint()
        var success = false

        try {
            drawPaddingBackground(screenBitmap, canvas, paddedW, paddedH, insetX, insetY, paint, zoomFix)
            canvas.drawBitmap(screenBitmap, insetX.toFloat(), insetY.toFloat(), paint)
            success = true
            return padded
        } finally {
            if (!success) padded.recycle()
        }
    }

    private fun drawPaddingBackground(
        source: Bitmap,
        canvas: Canvas,
        paddedW: Int,
        paddedH: Int,
        insetX: Int,
        insetY: Int,
        paint: Paint,
        zoomFix: WallpaperZoomFix
    ) {
        when (zoomFix) {
            WallpaperZoomFix.BLURRED -> drawBlurredPadding(source, canvas, paddedW, paddedH, paint)
            WallpaperZoomFix.EDGE -> drawEdgePadding(source, canvas, insetX, insetY, paint)
            WallpaperZoomFix.OFF -> Unit
        }
    }

    private fun drawBlurredPadding(
        source: Bitmap,
        canvas: Canvas,
        paddedW: Int,
        paddedH: Int,
        paint: Paint
    ) {
        val blurW = (paddedW / BLUR_DOWNSCALE_FACTOR).coerceAtLeast(1)
        val blurH = (paddedH / BLUR_DOWNSCALE_FACTOR).coerceAtLeast(1)
        val blurSize = TargetSize(blurW, blurH)
        val blurred = createBitmap(blurW, blurH, Bitmap.Config.ARGB_8888)
        val blurCanvas = Canvas(blurred)
        val placement = calculateBitmapPlacement(source.width, source.height, blurSize, CropRule.CENTER)

        try {
            blurCanvas.drawBitmap(source, placement.toMatrix(), paint)
            canvas.drawBitmap(
                blurred,
                Rect(0, 0, blurW, blurH),
                RectF(0f, 0f, paddedW.toFloat(), paddedH.toFloat()),
                paint
            )
        } finally {
            blurred.recycle()
        }
    }

    private fun drawEdgePadding(
        source: Bitmap,
        canvas: Canvas,
        insetX: Int,
        insetY: Int,
        paint: Paint
    ) {
        val width = source.width
        val height = source.height
        val paddedW = width + insetX * 2
        val paddedH = height + insetY * 2

        if (insetY > 0) {
            canvas.drawBitmap(
                source,
                Rect(0, 0, width, 1),
                RectF(0f, 0f, paddedW.toFloat(), insetY.toFloat()),
                paint
            )
            canvas.drawBitmap(
                source,
                Rect(0, height - 1, width, height),
                RectF(0f, (paddedH - insetY).toFloat(), paddedW.toFloat(), paddedH.toFloat()),
                paint
            )
        }

        if (insetX > 0) {
            canvas.drawBitmap(
                source,
                Rect(0, 0, 1, height),
                RectF(0f, insetY.toFloat(), insetX.toFloat(), (insetY + height).toFloat()),
                paint
            )
            canvas.drawBitmap(
                source,
                Rect(width - 1, 0, width, height),
                RectF((insetX + width).toFloat(), insetY.toFloat(), paddedW.toFloat(), (insetY + height).toFloat()),
                paint
            )
        }
    }
}
