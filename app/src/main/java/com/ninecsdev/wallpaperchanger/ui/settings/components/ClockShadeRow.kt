package com.ninecsdev.wallpaperchanger.ui.settings.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ninecsdev.wallpaperchanger.R
import com.ninecsdev.wallpaperchanger.ui.designsystem.SettingsToggleRow
import com.ninecsdev.wallpaperchanger.ui.theme.NothingBlack
import com.ninecsdev.wallpaperchanger.ui.theme.WallpaperChangerTheme

/** While on, the row's text opens the placement screen. */
@Composable
internal fun ClockShadeRow(
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onPlace: () -> Unit
) {
    SettingsToggleRow(
        title = stringResource(R.string.settings_clock_shade_title),
        subtitle = stringResource(
            if (enabled) R.string.settings_clock_shade_subtitle_on else R.string.settings_clock_shade_subtitle
        ),
        checked = enabled,
        onCheckedChange = onEnabledChange,
        infoDialogTitle = stringResource(R.string.settings_clock_shade_dialog_title),
        infoDialogBody = stringResource(R.string.settings_clock_shade_dialog_body),
        onOpen = if (enabled) onPlace else null
    )
}

@Preview
@Composable
private fun ClockShadeRowPreview() {
    WallpaperChangerTheme {
        Column(modifier = Modifier.background(NothingBlack).padding(16.dp)) {
            ClockShadeRow(enabled = true, onEnabledChange = {}, onPlace = {})
        }
    }
}
