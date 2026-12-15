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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.unit.toSize
import coil3.compose.AsyncImage
import com.ninecsdev.wallpaperchanger.R
import com.ninecsdev.wallpaperchanger.util.Bitmaps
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
import com.ninecsdev.wallpaperchanger.ui.wallpaperedit.components.EditTopBar
import com.ninecsdev.wallpaperchanger.ui.wallpaperedit.components.FloatingSaveButton
import com.ninecsdev.wallpaperchanger.ui.wallpaperedit.components.runEditGestures

/**
 * Zoom 1.0 fits the whole image on screen (letterboxed if needed); above 1.0 scales it up.
 * Offsets are normalized to -1..1 across the full available pan range.
 */
@Composable
fun WallpaperEditScreen(
    uiState: WallpaperEditUiState,
    onSave: (zoom: Float, offsetX: Float, offsetY: Float) -> Unit,
    onToggleClockShade: () -> Unit,
    onReset: () -> Unit,
    onBack: () -> Unit,
) {
    val wallpaper = uiState.wallpaper
    val editor = remember { EditorState() }
    var showDiscardDialog by remember { mutableStateOf(false) }

    LaunchedEffect(wallpaper) {
        if (wallpaper != null) editor.restore(wallpaper.editParams ?: uiState.entryFraming)
    }

    HandleExit(shouldExit = uiState.shouldExit, onBack = onBack)

    BackHandler(enabled = editor.isDirty) {
        showDiscardDialog = true
    }

    if (wallpaper == null) {
        WallpaperLoadingState(isLoading = uiState.isLoading)
    } else {
        WallpaperEditContent(
            wallpaper = wallpaper,
            editor = editor,
            isSaving = uiState.isSaving,
            clockShade = uiState.clockShade,
            clockShadeOff = uiState.clockShadeOff,
            onToggleClockShade = onToggleClockShade,
            onSave = { editor.params.let { onSave(it.zoom, it.offsetX, it.offsetY) } },
            onReset = onReset,
            onBack = { if (editor.isDirty) showDiscardDialog = true else onBack() }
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
    editor: EditorState,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current
    val (wallpaperCanvasW, wallpaperCanvasH) = remember {
        val (w, h) = Bitmaps.getWallpaperCanvasSize(context)
        w.toFloat() to h.toFloat()
    }

    AsyncImage(
        model = rememberOriginalRequest(wallpaper),
        contentDescription = stringResource(R.string.cd_wallpaper_being_edited),
        contentScale = ContentScale.Fit,
        onSuccess = { state -> editor.onImageSize(state.painter.intrinsicSize) },
        modifier = modifier
            .pointerInput(editor, focusManager) {
                runEditGestures(
                    onGesture = { centroid, pan, zoomDelta ->
                        // First, so a value being typed is committed as its own undo step
                        focusManager.clearFocus()
                        editor.onGesture(centroid, pan, zoomDelta)
                    },
                    currentZoom = { editor.params.zoom },
                    currentOffset = { Offset(editor.params.offsetX, editor.params.offsetY) },
                    onSettleAtRest = editor::showWholePhoto,
                    onGestureEnd = editor::commit
                )
            }
            .onSizeChanged { editor.onCanvasSize(it.toSize()) }
            .graphicsLayer {
                val params = editor.params
                val layer = computeLayerTransform(
                    contentAspect = editor.imageAspect,
                    containerWidth = size.width,
                    containerHeight = size.height,
                    canvasWidth = wallpaperCanvasW,
                    canvasHeight = wallpaperCanvasH,
                    zoom = params.zoom,
                    offsetX = params.offsetX,
                    offsetY = params.offsetY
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
    editor: EditorState,
    isSaving: Boolean,
    clockShade: ClockShade?,
    clockShadeOff: Boolean,
    onToggleClockShade: () -> Unit,
    onSave: () -> Unit,
    onReset: () -> Unit,
    onBack: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    var showControls by remember { mutableStateOf(false) }
    val isSaveEnabled = editor.isDirty && !isSaving

    Box(modifier = Modifier.fillMaxSize().background(NothingBlack).clipToBounds()) {
        WallpaperCanvas(
            wallpaper = wallpaper,
            editor = editor,
            modifier = Modifier.fillMaxSize()
        )

        if (clockShade != null && !clockShadeOff) {
            ClockShadeOverlay(shade = clockShade, modifier = Modifier.fillMaxSize())
        }

        EditTopBar(
            isDefaultWallpaper = wallpaper.isDefault,
            hasSavedEdits = wallpaper.editParams != null,
            canUndo = editor.canUndo,
            showControls = showControls,
            clockShadeOn = clockShade?.let { !clockShadeOff },
            onBack = onBack,
            onUndo = {
                focusManager.clearFocus()
                editor.undo()
            },
            onResetSaved = onReset,
            onToggleControls = {
                // Hiding the panel removes a focused field without a focus-loss event, so close it first
                focusManager.clearFocus()
                showControls = !showControls
            },
            onFitHeight = {
                focusManager.clearFocus()
                editor.fitHeight()
            },
            onToggleClockShade = onToggleClockShade,
            modifier = Modifier.align(Alignment.TopCenter)
        )

        AnimatedVisibility(
            visible = showControls,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
        ) {
            ControlsPanel(
                editor = editor,
                isSaveEnabled = isSaveEnabled,
                onSave = onSave,
                onCancel = onBack
            )
        }

        if (!showControls && editor.isDirty) {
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
            onSave = { _, _, _ -> },
            onToggleClockShade = {},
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
            onSave = { _, _, _ -> },
            onToggleClockShade = {},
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
            onSave = { _, _, _ -> },
            onToggleClockShade = {},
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
            onSave = { _, _, _ -> },
            onToggleClockShade = {},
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
            onSave = { _, _, _ -> },
            onToggleClockShade = {},
            onReset = {},
            onBack = {}
        )
    }
}