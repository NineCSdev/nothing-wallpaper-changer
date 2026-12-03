package com.ninecsdev.wallpaperchanger.ui.clockshade

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun ClockShadeRoute(onBack: () -> Unit) {
    val viewModel: ClockShadeViewModel = hiltViewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    ClockShadeScreen(
        uiState = uiState,
        onSave = viewModel::save,
        onBack = onBack
    )
}
