package com.ninecsdev.wallpaperchanger.ui.wallpaperedit

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ninecsdev.wallpaperchanger.R
import com.ninecsdev.wallpaperchanger.util.Bitmaps
import com.ninecsdev.wallpaperchanger.logic.render.computeEditTransform
import com.ninecsdev.wallpaperchanger.logic.render.computeLayerTransform
import com.ninecsdev.wallpaperchanger.model.ClockShade
import com.ninecsdev.wallpaperchanger.model.EditParams
import com.ninecsdev.wallpaperchanger.model.WallpaperImage
import com.ninecsdev.wallpaperchanger.ui.thumbnails.rememberOriginalRequest
import com.ninecsdev.wallpaperchanger.ui.components.ClockShadeOverlay
import com.ninecsdev.wallpaperchanger.ui.designsystem.ConfirmationOverlay
import com.ninecsdev.wallpaperchanger.ui.designsystem.ProcessingOverlay
import com.ninecsdev.wallpaperchanger.ui.theme.NothingBlack
import com.ninecsdev.wallpaperchanger.ui.theme.NothingType
import com.ninecsdev.wallpaperchanger.ui.theme.NothingWhite
import com.ninecsdev.wallpaperchanger.ui.theme.SmallCornerRadius
import com.ninecsdev.wallpaperchanger.ui.theme.WallpaperChangerTheme
import com.ninecsdev.wallpaperchanger.ui.wallpaperedit.components.ControlsPanel
import com.ninecsdev.wallpaperchanger.ui.wallpaperedit.components.EditHistory
import com.ninecsdev.wallpaperchanger.ui.wallpaperedit.components.EditTopBar
import com.ninecsdev.wallpaperchanger.ui.wallpaperedit.components.FloatingSaveButton
import com.ninecsdev.wallpaperchanger.ui.wallpaperedit.components.GestureTransform
import com.ninecsdev.wallpaperchanger.ui.wallpaperedit.components.MinZoom
import com.ninecsdev.wallpaperchanger.ui.wallpaperedit.components.applyEditGesture
import com.ninecsdev.wallpaperchanger.ui.wallpaperedit.components.runEditGestures
import com.ninecsdev.wallpaperchanger.ui.wallpaperedit.components.calculateFitHeightZoom
import com.ninecsdev.wallpaperchanger.ui.components.coerceOffset
import com.ninecsdev.wallpaperchanger.ui.wallpaperedit.components.coerceZoom
import com.ninecsdev.wallpaperchanger.ui.wallpaperedit.components.matchesEditParams

/**
 * Zoom 1.0 fits the whole image on screen (letterboxed if needed); above 1.0 scales it up.
 * Offsets are normalized to -1..1 across the full available pan range.
 */
@Composable
fun WallpaperEditScreen(
    uiState: WallpaperEditUiState,
    onSave: (zoom: Float, offsetX: Float, offsetY: Float, clockShadeOff: Boolean) -> Unit,
    onReset: () -> Unit,
    onBack: () -> Unit,
) {
    val wallpaper = uiState.wallpaper

    var zoom by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    // Saved params the current values are compared against (dirty check) and the undo floor
    var baseline by remember { mutableStateOf(EditParams(zoom = 1f, offsetX = 0f, offsetY = 0f)) }
    // Kept out of the undo history: it is a switch, not a framing
    var clockShadeOff by remember { mutableStateOf(false) }
    var baselineClockShadeOff by remember { mutableStateOf(false) }
    val history = remember { EditHistory() }

    var showControls by remember { mutableStateOf(false) }

    var showDiscardDialog by remember { mutableStateOf(false) }

    // Coerced into the editor's bounds so a legacy/corrupt persisted value can't produce a bad first frame (e.g. zoom 0)
    LaunchedEffect(wallpaper) {
        wallpaper?.let { wp ->
            val saved = wp.editParams ?: uiState.entryFraming ?: EditParams(zoom = 1f, offsetX = 0f, offsetY = 0f)
            zoom = coerceZoom(saved.zoom)
            offsetX = coerceOffset(saved.offsetX)
            offsetY = coerceOffset(saved.offsetY)
            baseline = saved.copy(zoom = zoom, offsetX = offsetX, offsetY = offsetY)
            history.reset(baseline)
            clockShadeOff = wp.clockShadeOff
            baselineClockShadeOff = wp.clockShadeOff
        }
    }

    HandleExit(shouldExit = uiState.shouldExit, onBack = onBack)

    val setZoom: (Float) -> Unit = { zoom = coerceZoom(it) }
    val setOffsetX: (Float) -> Unit = { offsetX = coerceOffset(it) }
    val setOffsetY: (Float) -> Unit = { offsetY = coerceOffset(it) }
    // Already coerced by applyEditGesture
    val onGestureTransform: (GestureTransform) -> Unit = { g ->
        zoom = g.zoom
        offsetX = g.offsetX
        offsetY = g.offsetY
    }

    val hasUnsavedChanges = wallpaper != null &&
        (!matchesEditParams(baseline, zoom, offsetX, offsetY) || clockShadeOff != baselineClockShadeOff)
    val isSaveEnabled = hasUnsavedChanges && !uiState.isSaving

    val currentParams = { EditParams(zoom = zoom, offsetX = offsetX, offsetY = offsetY) }
    val canUndo = wallpaper != null && history.canUndo(currentParams())
    val commitEdit = { history.commit(currentParams()) }
    val undoEdit: () -> Unit = {
        history.undo(currentParams())?.let {
            zoom = it.zoom
            offsetX = it.offsetX
            offsetY = it.offsetY
        }
    }

    val guardedBack: () -> Unit = {
        if (hasUnsavedChanges) showDiscardDialog = true else onBack()
    }

    BackHandler(enabled = hasUnsavedChanges) {
        showDiscardDialog = true
    }

    if (wallpaper == null) {
        WallpaperLoadingState(isLoading = uiState.isLoading)
    } else {
        WallpaperEditContent(
            wallpaper = wallpaper,
            zoom = zoom,
            offsetX = offsetX,
            offsetY = offsetY,
            hasUnsavedChanges = hasUnsavedChanges,
            canUndo = canUndo,
            isSaveEnabled = isSaveEnabled,
            showControls = showControls,
            clockShade = uiState.clockShade,
            clockShadeOff = clockShadeOff,
            onToggleClockShade = { clockShadeOff = !clockShadeOff },
            onZoomChange = setZoom,
            onOffsetXChange = setOffsetX,
            onOffsetYChange = setOffsetY,
            onGestureTransform = onGestureTransform,
            onCommitEdit = commitEdit,
            onToggleControls = { showControls = !showControls },
            onSave = { onSave(zoom, offsetX, offsetY, clockShadeOff) },
            onUndo = undoEdit,
            onReset = onReset,
            onBack = guardedBack
        )
    }

    SavingOverlay(isSaving = uiState.isSaving)
    SaveErrorBanner(show = uiState.saveError)

    if (showDiscardDialog) {
        ConfirmationOverlay(
            title = stringResource(R.string.edit_discard_title),
            message = stringResource(R.string.edit_discard_message),
            confirmLabel = stringResource(R.string.edit_discard_confirm),
            cancelLabel = stringResource(R.string.edit_discard_cancel),
            onConfirm = { showDiscardDialog = false; onBack() },
            onCancel = { showDiscardDialog = false }
        )
    }
}

@Composable
private fun HandleExit(
    shouldExit: Boolean,
    onBack: () -> Unit,
) {
    LaunchedEffect(shouldExit) {
        if (shouldExit) {
            onBack()
        }
    }
}

@Composable
private fun WallpaperCanvas(
    wallpaper: WallpaperImage,
    zoom: Float,
    offsetX: Float,
    offsetY: Float,
    imageAspectRatio: Float,
    onImageAspectRatioChange: (Float) -> Unit,
    onCanvasSizeChange: (width: Float, height: Float) -> Unit,
    onGestureTransform: (GestureTransform) -> Unit,
    onGestureEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // The gesture detector is created once (keyed on Unit), so it must read the *latest* edit
    // state and geometry each frame rather than capturing the values from first composition.
    val currentZoom by rememberUpdatedState(zoom)
    val currentOffsetX by rememberUpdatedState(offsetX)
    val currentOffsetY by rememberUpdatedState(offsetY)
    val currentAspect by rememberUpdatedState(imageAspectRatio)
    val currentOnGesture by rememberUpdatedState(onGestureTransform)
    val currentOnGestureEnd by rememberUpdatedState(onGestureEnd)

    val context = LocalContext.current
    val (wallpaperCanvasW, wallpaperCanvasH) = remember {
        val (w, h) = Bitmaps.getWallpaperCanvasSize(context)
        w.toFloat() to h.toFloat()
    }

    AsyncImage(
        model = rememberOriginalRequest(wallpaper),
        contentDescription = stringResource(R.string.cd_wallpaper_being_edited),
        contentScale = ContentScale.Fit,
        onSuccess = { state ->
            val intrinsic = state.painter.intrinsicSize
            if (intrinsic.width > 0 && intrinsic.height > 0) {
                onImageAspectRatioChange(intrinsic.width / intrinsic.height)
            }
        },
        modifier = modifier
            .pointerInput(Unit) {
                runEditGestures(
                    onGesture = { centroid, pan, zoomDelta ->
                        currentOnGesture(
                            applyEditGesture(
                                zoom = currentZoom,
                                offsetX = currentOffsetX,
                                offsetY = currentOffsetY,
                                centroidX = centroid.x,
                                centroidY = centroid.y,
                                panX = pan.x,
                                panY = pan.y,
                                gestureZoom = zoomDelta,
                                containerWidth = size.width.toFloat(),
                                containerHeight = size.height.toFloat(),
                                imageAspectRatio = currentAspect,
                            )
                        )
                    },
                    currentZoom = { currentZoom },
                    currentOffset = { Offset(currentOffsetX, currentOffsetY) },
                    onSettleAtRest = { currentOnGesture(GestureTransform(MinZoom, 0f, 0f)) },
                    onGestureEnd = { currentOnGestureEnd() }
                )
            }
            .onSizeChanged { size ->
                if (size.width > 0 && size.height > 0) {
                    onCanvasSizeChange(size.width.toFloat(), size.height.toFloat())
                }
            }
            .graphicsLayer {
                val layer = computeLayerTransform(
                    contentAspect = imageAspectRatio,
                    containerWidth = size.width,
                    containerHeight = size.height,
                    canvasWidth = wallpaperCanvasW,
                    canvasHeight = wallpaperCanvasH,
                    zoom = zoom,
                    offsetX = offsetX,
                    offsetY = offsetY
                )

                scaleX = layer.scale
                scaleY = layer.scale
                translationX = layer.translationX
                translationY = layer.translationY
            }
    )
}

@Composable
private fun WallpaperLoadingState(isLoading: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NothingBlack),
        contentAlignment = Alignment.Center
    ) {
        if (isLoading) {
            Text(
                text = stringResource(R.string.edit_screen_loading),
                style = NothingType.overlayMessage,
                color = NothingWhite.copy(alpha = 0.4f)
            )
        }
    }
}

@Composable
private fun WallpaperEditContent(
    wallpaper: WallpaperImage,
    zoom: Float,
    offsetX: Float,
    offsetY: Float,
    hasUnsavedChanges: Boolean,
    canUndo: Boolean,
    isSaveEnabled: Boolean,
    showControls: Boolean,
    clockShade: ClockShade?,
    clockShadeOff: Boolean,
    onToggleClockShade: () -> Unit,
    onZoomChange: (Float) -> Unit,
    onOffsetXChange: (Float) -> Unit,
    onOffsetYChange: (Float) -> Unit,
    onGestureTransform: (GestureTransform) -> Unit,
    onCommitEdit: () -> Unit,
    onToggleControls: () -> Unit,
    onSave: () -> Unit,
    onUndo: () -> Unit,
    onReset: () -> Unit,
    onBack: () -> Unit,
) {
    val focusManager = LocalFocusManager.current

    var imageAspectRatio by remember { mutableFloatStateOf(1f) }
    var canvasWidth by remember { mutableFloatStateOf(0f) }
    var canvasHeight by remember { mutableFloatStateOf(0f) }

    val isCanvasMeasured = canvasWidth > 0f && canvasHeight > 0f && imageAspectRatio > 0f
    val viewAspect = if (isCanvasMeasured) canvasWidth / canvasHeight else 1f

    // An axis the scaled image doesn't overflow has no pan to give, so its offset control goes inert.
    // Until the canvas is measured the controls stay live rather than flashing disabled
    val panRange = if (isCanvasMeasured) {
        computeEditTransform(
            contentWidth = imageAspectRatio,
            contentHeight = 1f,
            containerWidth = canvasWidth,
            containerHeight = canvasHeight,
            zoom = zoom,
            offsetX = offsetX,
            offsetY = offsetY
        )
    } else {
        null
    }

    val onFitHeight = {
        focusManager.clearFocus()
        val targetZoom = calculateFitHeightZoom(
            imageAspectRatio = imageAspectRatio,
            viewAspect = viewAspect
        )
        onZoomChange(coerceZoom(targetZoom))
        onOffsetXChange(0f)
        onOffsetYChange(0f)
        onCommitEdit()
    }

    Box(modifier = Modifier.fillMaxSize().background(NothingBlack).clipToBounds()) {
        WallpaperCanvas(
            wallpaper = wallpaper,
            zoom = zoom,
            offsetX = offsetX,
            offsetY = offsetY,
            imageAspectRatio = imageAspectRatio,
            onImageAspectRatioChange = { imageAspectRatio = it },
            onCanvasSizeChange = { width, height ->
                canvasWidth = width
                canvasHeight = height
            },
            onGestureTransform = { gesture ->
                focusManager.clearFocus()
                onGestureTransform(gesture)
            },
            onGestureEnd = onCommitEdit,
            modifier = Modifier.fillMaxSize()
        )

        if (clockShade != null && !clockShadeOff) {
            ClockShadeOverlay(x = clockShade.x, y = clockShade.y, modifier = Modifier.fillMaxSize())
        }

        EditTopBar(
            isDefaultWallpaper = wallpaper.isDefault,
            hasSavedEdits = wallpaper.editParams != null,
            canUndo = canUndo,
            showControls = showControls,
            clockShadeOn = clockShade?.let { !clockShadeOff },
            onBack = onBack,
            onUndo = {
                focusManager.clearFocus()
                onUndo()
            },
            onResetSaved = onReset,
            onToggleControls = {
                // Hiding the panel removes a focused field without a focus-loss event, so close it first
                focusManager.clearFocus()
                onToggleControls()
            },
            onFitHeight = onFitHeight,
            onToggleClockShade = onToggleClockShade,
            modifier = Modifier.align(Alignment.TopCenter)
        )

        WallpaperEditControlsPanel(
            visible = showControls,
            zoom = zoom,
            offsetX = offsetX,
            offsetY = offsetY,
            canPanX = panRange == null || panRange.canPanX,
            canPanY = panRange == null || panRange.canPanY,
            onZoomChange = onZoomChange,
            onOffsetXChange = onOffsetXChange,
            onOffsetYChange = onOffsetYChange,
            onCommit = onCommitEdit,
            isSaveEnabled = isSaveEnabled,
            onSave = onSave,
            onCancel = onBack,
            modifier = Modifier.align(Alignment.BottomCenter)
        )

        if (!showControls && hasUnsavedChanges) {
            FloatingSaveButton(
                onSave = onSave,
                enabled = isSaveEnabled,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }
}

@Composable
private fun SavingOverlay(isSaving: Boolean) {
    AnimatedVisibility(
        visible = isSaving,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        ProcessingOverlay(message = stringResource(R.string.edit_screen_saving))
    }
}

@Composable
private fun SaveErrorBanner(show: Boolean) {
    AnimatedVisibility(
        visible = show,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 120.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Text(
                text = stringResource(R.string.edit_screen_save_failed),
                style = NothingType.errorBanner,
                color = NothingWhite,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .background(
                        color = NothingWhite.copy(alpha = 0.15f),
                        shape = RoundedCornerShape(SmallCornerRadius)
                    )
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            )
        }
    }
}

@Composable
private fun WallpaperEditControlsPanel(
    visible: Boolean,
    zoom: Float,
    offsetX: Float,
    offsetY: Float,
    canPanX: Boolean,
    canPanY: Boolean,
    onZoomChange: (Float) -> Unit,
    onOffsetXChange: (Float) -> Unit,
    onOffsetYChange: (Float) -> Unit,
    onCommit: () -> Unit,
    isSaveEnabled: Boolean,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
    ) {
        ControlsPanel(
            zoom = zoom,
            offsetX = offsetX,
            offsetY = offsetY,
            canPanX = canPanX,
            canPanY = canPanY,
            onZoomChange = onZoomChange,
            onOffsetXChange = onOffsetXChange,
            onOffsetYChange = onOffsetYChange,
            onCommit = onCommit,
            isSaveEnabled = isSaveEnabled,
            onSave = onSave,
            onCancel = onCancel
        )
    }
}

@Preview(showSystemUi = true, name = "Wallpaper Editor", backgroundColor = 0xFF000000, showBackground = false)
@Composable
private fun WallpaperEditScreenPreview() {
    val sampleWallpaper = WallpaperImage(
        id = 1L,
        collectionId = 1,
        uriString = ""
    )

    WallpaperChangerTheme {
        WallpaperEditScreen(
            uiState = WallpaperEditUiState(
                wallpaper = sampleWallpaper,
                isLoading = false
            ),
            onSave = { _, _, _, _ -> },
            onReset = {},
            onBack = {}
        )
    }
}

@Preview(showSystemUi = true, name = "Editor (Reset Available)", backgroundColor = 0xFF000000)
@Composable
private fun WallpaperEditScreenResetPreview() {
    val sampleWallpaper = WallpaperImage(
        id = 1L,
        collectionId = 1,
        uriString = "",
        editParams = EditParams(zoom = 1.5f, offsetX = 0f, offsetY = 0f)
    )

    WallpaperChangerTheme {
        WallpaperEditScreen(
            uiState = WallpaperEditUiState(
                wallpaper = sampleWallpaper,
                isLoading = false
            ),
            onSave = { _, _, _, _ -> },
            onReset = {},
            onBack = {}
        )
    }
}

@Preview(showSystemUi = true, name = "Wallpaper Editor (Saving)", backgroundColor = 0xFF000000)
@Composable
private fun WallpaperEditScreenSavingPreview() {
    val sampleWallpaper = WallpaperImage(
        id = 1L,
        collectionId = 1,
        uriString = ""
    )

    WallpaperChangerTheme {
        WallpaperEditScreen(
            uiState = WallpaperEditUiState(
                wallpaper = sampleWallpaper,
                isLoading = false,
                isSaving = true
            ),
            onSave = { _, _, _, _ -> },
            onReset = {},
            onBack = {}
        )
    }
}

@Preview(showSystemUi = true, name = "Wallpaper Editor (Error)", backgroundColor = 0xFF000000)
@Composable
private fun WallpaperEditScreenErrorPreview() {
    val sampleWallpaper = WallpaperImage(
        id = 1L,
        collectionId = 1,
        uriString = ""
    )

    WallpaperChangerTheme {
        WallpaperEditScreen(
            uiState = WallpaperEditUiState(
                wallpaper = sampleWallpaper,
                isLoading = false,
                saveError = true
            ),
            onSave = { _, _, _, _ -> },
            onReset = {},
            onBack = {}
        )
    }
}

@Preview(showSystemUi = true, name = "Wallpaper Editor (Loading)", backgroundColor = 0xFF000000)
@Composable
private fun WallpaperEditScreenLoadingPreview() {
    WallpaperChangerTheme {
        WallpaperEditScreen(
            uiState = WallpaperEditUiState(
                wallpaper = null,
                isLoading = true
            ),
            onSave = { _, _, _, _ -> },
            onReset = {},
            onBack = {}
        )
    }
}