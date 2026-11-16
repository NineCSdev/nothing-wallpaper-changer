package com.ninecsdev.wallpaperchanger.ui.main

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.ninecsdev.wallpaperchanger.ui.components.rememberAtmosphereEntry
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperDestination
import com.ninecsdev.wallpaperchanger.ui.components.hasPartialMediaAccess
import com.ninecsdev.wallpaperchanger.ui.components.mediaAccessPermissions
import com.ninecsdev.wallpaperchanger.ui.components.openAppSettings

/** [viewModel] is passed in because it is activity-scoped and shared with the activity's result launchers. */
@Composable
fun MainRoute(
    viewModel: MainViewModel,
    onOpenCollections: () -> Unit,
    onCreateCollection: (WallpaperDestination) -> Unit,
    onOpenSettings: () -> Unit,
    onStartService: () -> Unit,
    onStopService: () -> Unit,
    onLaunchDefaultWallpaperPicker: () -> Unit,
    onEditWallpaper: (Long) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isAtmosphereEntryDue by viewModel.isAtmosphereEntryDue.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val enterAtmosphere = rememberAtmosphereEntry(
        stage = viewModel::enterAtmosphere,
        snackbarHostState = snackbarHostState
    )

    LaunchedEffect(isAtmosphereEntryDue) {
        if (!isAtmosphereEntryDue) return@LaunchedEffect
        viewModel.consumeAtmosphereEntry()
        enterAtmosphere()
    }

    // Re-grant request for the media-access banner; the result (either way) re-snapshots the
    // permission, and a grant re-runs the availability sweep so references self-heal.
    val mediaAccessLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { viewModel.refreshMediaAccess() }

    // Permission state has no callback; re-check whenever the user comes back from system settings.
    LifecycleResumeEffect(Unit) {
        viewModel.refreshMediaAccess()
        viewModel.refreshEffectiveMode()
        onPauseOrDispose { }
    }

    // Render nothing until the real state has loaded.
    val loadedUiState = uiState ?: return

    MainScreen(
        uiState = loadedUiState,
        snackbarHostState = snackbarHostState,
        onStartClick = onStartService,
        onStopClick = onStopService,
        onChangeCollection = viewModel::openPicker,
        onPickCollection = viewModel::pickCollection,
        onStopRotatingScreen = viewModel::stopRotatingPickedScreen,
        onDismissPicker = viewModel::closePicker,
        onOpenCollectionsClick = onOpenCollections,
        onCreateCollectionClick = onCreateCollection,
        onSettingsClick = onOpenSettings,
        onToggleRevert = viewModel::setRevertToDefault,
        onSelectDefaultClick = onLaunchDefaultWallpaperPicker,
        onEditDefaultClick = { loadedUiState.defaultWallpaper?.let { onEditWallpaper(it.id) } },
        onApplyDefaultClick = viewModel::applyDefaultWallpaperNow,
        onGrantMediaAccess = {
            // From the partial "selected photos" state a re-request only re-opens the
            // manage-selection sheet; full access (what references need) lives in app settings.
            if (context.hasPartialMediaAccess()) context.openAppSettings()
            else mediaAccessLauncher.launch(mediaAccessPermissions())
        }
    )
}
