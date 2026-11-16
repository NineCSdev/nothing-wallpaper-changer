package com.ninecsdev.wallpaperchanger.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import com.ninecsdev.wallpaperchanger.ui.theme.WallpaperChangerTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ninecsdev.wallpaperchanger.R
import com.ninecsdev.wallpaperchanger.model.ServiceState
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperDestination
import com.ninecsdev.wallpaperchanger.ui.designsystem.NothingSnackbarHost
import com.ninecsdev.wallpaperchanger.ui.designsystem.safeClick
import com.ninecsdev.wallpaperchanger.ui.main.components.ActiveCollectionPickerSheet
import com.ninecsdev.wallpaperchanger.ui.main.components.DefaultWallpaperCard
import com.ninecsdev.wallpaperchanger.ui.main.components.MediaAccessBanner
import com.ninecsdev.wallpaperchanger.ui.main.components.ServiceControlButtons
import com.ninecsdev.wallpaperchanger.ui.main.components.ServiceStatusHeader
import com.ninecsdev.wallpaperchanger.ui.main.components.ActiveCollectionCard
import com.ninecsdev.wallpaperchanger.ui.theme.NothingBlack
import com.ninecsdev.wallpaperchanger.ui.theme.NothingWhite

@Composable
fun MainScreen(
    uiState: MainUiState,
    snackbarHostState: SnackbarHostState,
    onStartClick: () -> Unit,
    onStopClick: () -> Unit,
    onChangeCollection: (WallpaperDestination) -> Unit,
    onPickCollection: (Long) -> Unit,
    onStopRotatingScreen: () -> Unit,
    onDismissPicker: () -> Unit,
    onOpenCollectionsClick: () -> Unit,
    onCreateCollectionClick: (WallpaperDestination) -> Unit,
    onSettingsClick: () -> Unit,
    onToggleRevert: (Boolean) -> Unit,
    onSelectDefaultClick: () -> Unit,
    onEditDefaultClick: () -> Unit,
    onApplyDefaultClick: () -> Unit,
    onGrantMediaAccess: () -> Unit
) {
    Scaffold(
        containerColor = NothingBlack,
        // Lifted over the START / STOP button
        snackbarHost = { NothingSnackbarHost(snackbarHostState, Modifier.padding(bottom = 56.dp)) }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.Start
            ) {
                Spacer(modifier = Modifier.height(28.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    ServiceStatusHeader(
                        state = uiState.serviceState,
                        modifier = Modifier.weight(1f)
                    )

                    IconButton(
                        onClick = safeClick(onSettingsClick),
                        modifier = Modifier.offset(y = (-20).dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = stringResource(R.string.cd_settings),
                            modifier = Modifier.size(32.dp),
                            tint = NothingWhite
                        )
                    }

                    IconButton(
                        onClick = safeClick(onOpenCollectionsClick),
                        modifier = Modifier.offset(y = (-20).dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.icon_grid),
                            contentDescription = stringResource(R.string.cd_collections),
                            modifier = Modifier.size(32.dp),
                            tint = NothingWhite
                        )
                    }
                }

                Spacer(modifier = Modifier.height(48.dp))

                ActiveCollectionCard(
                    rows = uiState.collectionRows,
                    onChangeCollection = onChangeCollection
                )

                Spacer(modifier = Modifier.height(16.dp))

                DefaultWallpaperCard(
                    revertToDefault = uiState.revertToDefaultOnStop,
                    defaultWallpaper = uiState.defaultWallpaper,
                    isApplying = uiState.isApplyingDefault,
                    onToggleRevert = onToggleRevert,
                    onSelectDefaultClick = onSelectDefaultClick,
                    onEditDefaultClick = onEditDefaultClick,
                    onApplyDefaultClick = onApplyDefaultClick
                )

                Spacer(modifier = Modifier.height(8.dp))

                if (uiState.mediaAccessLostCount > 0) {
                    MediaAccessBanner(
                        lostCount = uiState.mediaAccessLostCount,
                        onGrantClick = onGrantMediaAccess
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(24.dp)
            ) {
                ServiceControlButtons(
                    isStartEnabled = uiState.isStartEnabled,
                    isStopEnabled = uiState.isStopEnabled,
                    onStartClick = onStartClick,
                    onStopClick = onStopClick
                )
            }
        }
    }

    uiState.pickerSheet.target?.let { target ->
        ActiveCollectionPickerSheet(
            state = uiState.pickerSheet,
            target = target,
            onPick = onPickCollection,
            onStopRotating = onStopRotatingScreen,
            onDismiss = onDismissPicker,
            onCreateCollection = {
                onDismissPicker()
                onCreateCollectionClick(target)
            }
        )
    }
}

@Preview(showSystemUi = true, name = "Main Screen - Running", backgroundColor = 0xFF000000)
@Composable
fun MainScreenRunningPreview() {
    WallpaperChangerTheme {
        CompositionLocalProvider(LocalContentColor provides NothingWhite) {
            MainScreen(
                snackbarHostState = SnackbarHostState(),
                uiState = MainUiState(
                    serviceState = ServiceState.Running,
                    revertToDefaultOnStop = true
                ),
                onStartClick = {},
                onStopClick = {},
                onChangeCollection = {},
                onPickCollection = {},
                onStopRotatingScreen = {},
                onDismissPicker = {},
                onOpenCollectionsClick = {},
                onCreateCollectionClick = {},
                onSettingsClick = {},
                onToggleRevert = {},
                onSelectDefaultClick = {},
                onEditDefaultClick = {},
                onApplyDefaultClick = {},
                onGrantMediaAccess = {}
            )
        }
    }
}

@Preview(showSystemUi = true, name = "Main Screen - Setup Needed", backgroundColor = 0xFF000000)
@Composable
fun MainScreenEmptyPreview() {
    WallpaperChangerTheme {
        CompositionLocalProvider(LocalContentColor provides NothingWhite) {
            MainScreen(
                snackbarHostState = SnackbarHostState(),
                uiState = MainUiState(
                    serviceState = ServiceState.DisabledNoCollection,
                    mediaAccessLostCount = 2
                ),
                onStartClick = {},
                onStopClick = {},
                onChangeCollection = {},
                onPickCollection = {},
                onStopRotatingScreen = {},
                onDismissPicker = {},
                onOpenCollectionsClick = {},
                onCreateCollectionClick = {},
                onSettingsClick = {},
                onToggleRevert = {},
                onSelectDefaultClick = {},
                onEditDefaultClick = {},
                onApplyDefaultClick = {},
                onGrantMediaAccess = {}
            )
        }
    }
}
