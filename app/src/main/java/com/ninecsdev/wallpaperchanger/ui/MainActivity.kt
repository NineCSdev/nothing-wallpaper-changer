package com.ninecsdev.wallpaperchanger.ui

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.rememberNavController
import com.ninecsdev.wallpaperchanger.data.source.SourceChanges
import com.ninecsdev.wallpaperchanger.logic.lifecycle.ServiceLifecycle
import com.ninecsdev.wallpaperchanger.model.LifecycleVerdict
import com.ninecsdev.wallpaperchanger.model.ServiceIntent
import com.ninecsdev.wallpaperchanger.service.RotationService
import com.ninecsdev.wallpaperchanger.ui.collectionlist.CollectionListViewModel
import com.ninecsdev.wallpaperchanger.ui.components.PICTURES_URI
import com.ninecsdev.wallpaperchanger.ui.main.MainViewModel
import com.ninecsdev.wallpaperchanger.ui.navigation.AppNavigation
import com.ninecsdev.wallpaperchanger.ui.theme.WallpaperChangerTheme
import com.ninecsdev.wallpaperchanger.ui.thumbnails.LocalSourceStamps
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var serviceLifecycle: ServiceLifecycle
    @Inject lateinit var sourceChanges: SourceChanges

    // ViewModels are kept here so the activity-result launchers can call
    // ViewModel methods when the system returns a result.
    private val mainViewModel: MainViewModel by viewModels()
    private val collectionListViewModel: CollectionListViewModel by viewModels()


    private val notificationLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        // The service starts even if denied: POST_NOTIFICATIONS only gates drawer display
        startWallpaperServiceNow()
    }

    private val folderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        uri?.let {
            collectionListViewModel.setPendingFolderUri(it)
            collectionListViewModel.toggleCreateModal(true)
        }
    }

    private val photosLauncher = registerForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        if (uris.isNotEmpty()) {
            collectionListViewModel.setPendingPhotos(uris)
            collectionListViewModel.toggleCreateModal(true)
        }
    }

    private val defaultWallpaperLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let { mainViewModel.setDefaultWallpaperFromPick(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // The app is dark-only, so both bars are pinned to light icons
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        setContent {
            val sourceStamps by sourceChanges.stamps.collectAsStateWithLifecycle()
            WallpaperChangerTheme {
                CompositionLocalProvider(LocalSourceStamps provides sourceStamps) {
                    AppNavigation(
                        navController = rememberNavController(),
                        modifier = Modifier.fillMaxSize(),
                        onStartClick = { checkPermissionsAndStart() },
                        onStopService = { stopWallpaperService() },
                        onLaunchFolderPicker = { folderLauncher.launch(PICTURES_URI) },
                        onLaunchPhotosPicker = {
                            photosLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onLaunchDefaultWallpaperPicker = {
                            defaultWallpaperLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Coming back is when another app may have rewritten a file this process still holds decodes of
        sourceChanges.reprobe()
    }

    private fun checkPermissionsAndStart() {
        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun stopWallpaperService() {
        val intent = Intent(this, RotationService::class.java).apply {
            action = RotationService.ACTION_STOP_SERVICE
        }
        startService(intent)
    }

    private fun startWallpaperServiceNow() {
        // Same wish the tile expresses, so both surfaces show the tap the same way.
        if (serviceLifecycle.onIntent(ServiceIntent.StartRequested) is LifecycleVerdict.Accepted) {
            startForegroundService(Intent(this, RotationService::class.java))
        }
    }
}
