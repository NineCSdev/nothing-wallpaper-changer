package com.ninecsdev.wallpaperchanger.ui.clockshade

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ninecsdev.wallpaperchanger.R
import com.ninecsdev.wallpaperchanger.model.ClockShade
import com.ninecsdev.wallpaperchanger.model.WallpaperImage
import com.ninecsdev.wallpaperchanger.ui.components.ClockShadeOverlay
import com.ninecsdev.wallpaperchanger.ui.components.EditableWallpaperImage
import com.ninecsdev.wallpaperchanger.ui.designsystem.NothingButton
import com.ninecsdev.wallpaperchanger.ui.designsystem.NothingButtonVariant
import com.ninecsdev.wallpaperchanger.ui.designsystem.NothingSlider
import com.ninecsdev.wallpaperchanger.ui.theme.NothingBlack
import com.ninecsdev.wallpaperchanger.ui.theme.NothingType
import com.ninecsdev.wallpaperchanger.ui.theme.NothingWhite
import com.ninecsdev.wallpaperchanger.ui.theme.WallpaperChangerTheme
import com.ninecsdev.wallpaperchanger.ui.thumbnails.rememberOriginalRequest
import kotlin.math.roundToInt

@Composable
fun ClockShadeScreen(
    uiState: ClockShadeUiState,
    onSave: (ClockShade) -> Unit,
    onBack: () -> Unit
) {
    LaunchedEffect(uiState.shouldExit) {
        if (uiState.shouldExit) onBack()
    }

    Box(modifier = Modifier.fillMaxSize().background(NothingBlack)) {
        val loaded = uiState.shade ?: return@Box
        var shade by remember(loaded) { mutableStateOf(loaded) }

        uiState.backdrop?.let { Backdrop(it, Modifier.fillMaxSize()) }

        ClockShadeOverlay(shade = shade, modifier = Modifier.fillMaxSize())
        ClockShadeFrame(shade = shade, onChange = { shade = it }, modifier = Modifier.fillMaxSize())

        // At the bottom, away from the clock the spot is being placed under
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = stringResource(R.string.clock_shade_hint),
                style = NothingType.overlayMessage,
                color = NothingWhite,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .background(NothingBlack.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            )

            DarknessSlider(darkness = shade.darkness, onChange = { shade = shade.copy(darkness = it) })

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NothingButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = onBack,
                    variant = NothingButtonVariant.SECONDARY,
                    modifier = Modifier.weight(1f)
                )
                NothingButton(
                    text = stringResource(R.string.clock_shade_save),
                    onClick = { onSave(shade) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun DarknessSlider(darkness: Float, onChange: (Float) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(NothingBlack.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(text = stringResource(R.string.clock_shade_darkness), style = NothingType.rowLabel, color = NothingWhite)
        NothingSlider(
            value = darkness,
            onValueChange = onChange,
            valueRange = ClockShade.DARKNESS_RANGE,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "${(darkness * 100).roundToInt()}%",
            style = NothingType.sliderPercent,
            color = NothingWhite,
            textAlign = TextAlign.End,
            modifier = Modifier.widthIn(min = 36.dp)
        )
    }
}

/** Framed roughly as the lock screen shows it; the spot is placed against the screen, not the photo. */
@Composable
private fun Backdrop(wallpaper: WallpaperImage, modifier: Modifier) {
    if (wallpaper.editParams != null) {
        EditableWallpaperImage(wallpaper = wallpaper, contentDescription = null, modifier = modifier)
    } else {
        AsyncImage(
            model = rememberOriginalRequest(wallpaper),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF808080)
@Composable
private fun ClockShadeScreenPreview() {
    WallpaperChangerTheme {
        ClockShadeScreen(
            uiState = ClockShadeUiState(shade = ClockShade(enabled = true)),
            onSave = {},
            onBack = {}
        )
    }
}
