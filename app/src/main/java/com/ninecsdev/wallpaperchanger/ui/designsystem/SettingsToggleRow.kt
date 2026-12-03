package com.ninecsdev.wallpaperchanger.ui.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import com.ninecsdev.wallpaperchanger.ui.theme.WallpaperChangerTheme
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ninecsdev.wallpaperchanger.ui.theme.NothingBlack
import com.ninecsdev.wallpaperchanger.ui.theme.NothingWhite

/**
 * A disabled row keeps rendering its checked state. With [onOpen] the row splits: the text side opens
 * whatever the setting leads to, and only the switch switches.
 */
@Composable
internal fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    infoDialogTitle: String? = null,
    infoDialogBody: String? = null,
    onOpen: (() -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .then(if (onOpen != null) Modifier.clickable(enabled = enabled, onClick = onOpen) else Modifier),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsRowHeader(
                title = title,
                subtitle = subtitle,
                modifier = Modifier.weight(1f),
                infoDialogTitle = infoDialogTitle,
                infoDialogBody = infoDialogBody
            )
            if (onOpen != null) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = NothingWhite.copy(alpha = 0.4f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        if (onOpen != null) {
            Box(
                modifier = Modifier
                    .padding(horizontal = 10.dp)
                    .size(width = 1.dp, height = 28.dp)
                    .background(NothingWhite.copy(alpha = 0.2f))
            )
        }

        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = enabled,
                modifier = Modifier.scale(0.8f),
                colors = SwitchDefaults.colors(
                    checkedThumbColor = NothingBlack,
                    checkedTrackColor = NothingWhite,
                    uncheckedThumbColor = NothingWhite,
                    uncheckedTrackColor = NothingBlack,
                    uncheckedBorderColor = NothingWhite.copy(alpha = 0.5f),
                    disabledCheckedThumbColor = NothingBlack,
                    disabledCheckedTrackColor = NothingWhite.copy(alpha = 0.5f)
                )
            )
        }
    }
}

@Preview
@Composable
private fun SettingsToggleRowPreview() {
    WallpaperChangerTheme {
        Box(
            modifier = Modifier
                .background(NothingBlack)
                .padding(16.dp)
        ) {
            SettingsToggleRow(
                title = "TOGGLE TITLE",
                subtitle = "Toggle subtitle",
                checked = true,
                onCheckedChange = {}
            )
        }
    }
}

@Preview
@Composable
private fun SettingsToggleRowSplitPreview() {
    WallpaperChangerTheme {
        Box(
            modifier = Modifier
                .background(NothingBlack)
                .padding(16.dp)
        ) {
            SettingsToggleRow(
                title = "TOGGLE TITLE",
                subtitle = "Tap to open its options",
                checked = true,
                onCheckedChange = {},
                onOpen = {}
            )
        }
    }
}

@Preview
@Composable
private fun SettingsToggleRowDisabledPreview() {
    WallpaperChangerTheme {
        Box(
            modifier = Modifier
                .background(NothingBlack)
                .padding(16.dp)
        ) {
            SettingsToggleRow(
                title = "TOGGLE TITLE",
                subtitle = "Toggle subtitle",
                checked = true,
                enabled = false,
                onCheckedChange = {}
            )
        }
    }
}