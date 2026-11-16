package com.ninecsdev.wallpaperchanger.ui.main

import android.net.Uri
import com.ninecsdev.wallpaperchanger.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ninecsdev.wallpaperchanger.data.StartupMaintenance
import com.ninecsdev.wallpaperchanger.data.WallpaperRepository
import com.ninecsdev.wallpaperchanger.data.local.AppDataStore
import com.ninecsdev.wallpaperchanger.data.source.WallpaperSources
import com.ninecsdev.wallpaperchanger.logic.lifecycle.ServiceLifecycle
import com.ninecsdev.wallpaperchanger.data.source.ImageInternalizer
import com.ninecsdev.wallpaperchanger.logic.delivery.WallpaperDelivery
import com.ninecsdev.wallpaperchanger.logic.atmosphere.AtmosphereEntry
import com.ninecsdev.wallpaperchanger.logic.atmosphere.AtmosphereTransition
import com.ninecsdev.wallpaperchanger.logic.atmosphere.WallpaperModeResolver
import com.ninecsdev.wallpaperchanger.logic.rotation.resolveSlots
import com.ninecsdev.wallpaperchanger.model.ServiceState
import com.ninecsdev.wallpaperchanger.model.WallpaperCollection
import com.ninecsdev.wallpaperchanger.model.WallpaperImage
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperDestination
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperMode
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperScreen
import com.ninecsdev.wallpaperchanger.model.pinnedFirst
import com.ninecsdev.wallpaperchanger.ui.components.asPreviewStates
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    private val repository: WallpaperRepository,
    serviceLifecycle: ServiceLifecycle,
    private val appDataStore: AppDataStore,
    private val imageInternalizer: ImageInternalizer,
    private val wallpaperDelivery: WallpaperDelivery,
    private val wallpaperSources: WallpaperSources,
    private val atmosphereTransition: AtmosphereTransition,
    private val wallpaperModeResolver: WallpaperModeResolver,
    startupMaintenance: StartupMaintenance
) : ViewModel() {

    companion object {
        const val TAG = "MainViewModel"
    }

    init {
        startupMaintenance.runOnce()
    }

    // For performance reasons the state is split into narrower flows that update at different
    // rates and are then combined. Service state comes from the manager's single derived flow.
    private val settingsFlow = combine(
        repository.defaultWallpaperFlow(),
        appDataStore.revertToDefaultFlow(),
    ) { default, revert ->
        Pair(default, revert)
    }

    /** The lock and the home collection, whole so renames and rule changes reach the main screen. */
    private data class Assigned(val lock: WallpaperCollection?, val home: WallpaperCollection?)

    private val assignedFlow = repository.getAllCollections()
        .map { all -> Assigned(all.find { it.isLockCollection }, all.find { it.isHomeCollection }) }
        .distinctUntilChanged()

    // Resolved from the same snapshot of the assignments the rows are named from, so the two cannot disagree
    private val rowsFlow: Flow<List<CollectionRow>> = combine(
        assignedFlow,
        wallpaperModeResolver.effectiveModeFlow,
        appDataStore.wallpaperDestinationFlow()
    ) { assigned, mode, destination ->
        val slots = resolveSlots(mode, destination, assigned.lock?.id, assigned.home?.id)
        val isSplit = assigned.lock?.id != assigned.home?.id
        slots.mapNotNull { slot ->
            val collection = listOfNotNull(assigned.lock, assigned.home).firstOrNull { it.id == slot.collectionId }
                ?: return@mapNotNull null
            val target = when {
                slots.size > 1 -> slot.address
                // A hidden split survives: the pick is only for the screen in effect
                isSplit -> if (slot.screen == WallpaperScreen.HOME) WallpaperDestination.HOME else WallpaperDestination.LOCK
                else -> WallpaperDestination.BOTH
            }
            CollectionRow(target, collection)
        }
    }

    // Keyed on the ids alone, so a metadata edit does not resubscribe the image queries
    @OptIn(ExperimentalCoroutinesApi::class)
    private val rowImagesFlow: Flow<Map<Long, List<WallpaperImage>>> = rowsFlow
        .map { rows -> rows.map { it.collection.id } }
        .distinctUntilChanged()
        .flatMapLatest { ids ->
            if (ids.isEmpty()) flowOf(emptyMap())
            else combine(ids.map { id -> repository.getImagesForCollection(id).map { id to it } }) { it.toMap() }
        }

    /** True while an explicit "apply the default now" request is in flight; disables the button. */
    private val isApplyingDefault = MutableStateFlow(false)

    // Collection picker sheet: collections + previews only flow while the sheet is open
    private val pickerTarget = MutableStateFlow<WallpaperDestination?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val pickerSheetFlow: Flow<CollectionPickerSheetState> = pickerTarget
        .flatMapLatest { target ->
            if (target == null) {
                flowOf(CollectionPickerSheetState())
            } else {
                combine(
                    repository.getAllCollections()
                        .map { it.sortedByDescending { coll -> coll.lastUsedAt }.pinnedFirst() },
                    repository.observeCollectionPreviews(),
                    assignedFlow,
                    rowsFlow
                ) { collections, previews, assigned, rows ->
                    CollectionPickerSheetState(
                        target = target,
                        collections = collections,
                        previewStates = previews.asPreviewStates(),
                        currentCollectionId = if (target == WallpaperDestination.HOME) assigned.home?.id else assigned.lock?.id,
                        otherCollectionId = rows.takeIf { it.size > 1 }?.firstOrNull { it.target != target }?.collection?.id
                    )
                }
            }
        }

    // Permission state has no system callback, so it's refreshed by the Route on
    // resume and by the grant launcher's result (see refreshMediaAccess).
    private val hasMediaAccess = MutableStateFlow(wallpaperSources.hasMediaAccess())

    // How many MediaStore references are currently unreadable for lack of the permission
    private val mediaAccessLostFlow = combine(
        hasMediaAccess,
        repository.observeMediaStoreFileCount()
    ) { hasAccess, referenceCount ->
        if (hasAccess) 0 else referenceCount
    }

    // Null until every source flow has emitted, so no fabricated default flashes or animates to the real value.
    // TODO tests: see vault note tests/ui-state-loading.md
    val uiState: StateFlow<MainUiState?> = combine(
        combine(
            settingsFlow,
            serviceLifecycle.serviceState.filterNotNull(),
            rowsFlow,
            rowImagesFlow,
            mediaAccessLostFlow
        ) { (default, revert), serviceState, rows, images, mediaAccessLost ->
            MainUiState(
                serviceState = serviceState,
                collectionRows = rows.map { it.copy(images = images[it.collection.id].orEmpty()) },
                defaultWallpaper = default,
                revertToDefaultOnStop = revert,
                mediaAccessLostCount = mediaAccessLost
            )
        },
        pickerSheetFlow,
        isApplyingDefault
    ) { base, pickerSheet, applying ->
        base.copy(pickerSheet = pickerSheet, isApplyingDefault = applying)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = null
    )

    private val atmosphereEntryArmed = MutableStateFlow(false)

    /** Armed by a setup that chose Atmosphere; due once the first collection's start has gone through. */
    val isAtmosphereEntryDue: StateFlow<Boolean> = combine(
        atmosphereEntryArmed,
        serviceLifecycle.serviceState
    ) { armed, state -> armed && state is ServiceState.Running }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun onSetupCollectionCreated() {
        viewModelScope.launch {
            if (appDataStore.getWallpaperMode() == WallpaperMode.ATMOSPHERE) atmosphereEntryArmed.value = true
        }
    }

    fun consumeAtmosphereEntry() {
        atmosphereEntryArmed.value = false
    }

    suspend fun enterAtmosphere(): AtmosphereEntry = atmosphereTransition.enterAtmosphere()

    /** Opens the picker for the screens [target] names. */
    fun openPicker(target: WallpaperDestination) {
        pickerTarget.value = target
    }

    /** Opens the picker that gives the screens a collection each: for the home screen, unless that is the only one rotating. */
    fun openSplitPicker() {
        viewModelScope.launch {
            val homeOnly = appDataStore.getWallpaperDestination() == WallpaperDestination.HOME
            pickerTarget.value = if (homeOnly) WallpaperDestination.LOCK else WallpaperDestination.HOME
        }
    }

    fun closePicker() {
        pickerTarget.value = null
    }

    /** Assigns [collectionId] to the screens the open picker is for. */
    fun pickCollection(collectionId: Long) {
        val target = pickerTarget.value ?: return
        closePicker()
        viewModelScope.launch { repository.assignCollection(collectionId, target) }
    }

    /** Stops rotating the screen the open picker is for: both screens take the other's collection, and only that one rotates. */
    fun stopRotatingPickedScreen() {
        val target = pickerTarget.value ?: return
        closePicker()
        val remaining = if (target == WallpaperDestination.HOME) WallpaperDestination.LOCK else WallpaperDestination.HOME
        viewModelScope.launch {
            val kept = if (remaining == WallpaperDestination.LOCK) repository.getLockCollection() else repository.getHomeCollection()
            kept ?: return@launch
            // Destination first: the split overrides it, so the merge is the only write that changes what rotates
            appDataStore.setWallpaperDestination(remaining)
            repository.assignCollection(kept.id, WallpaperDestination.BOTH)
        }
    }

    /** The system has no signal for a wallpaper change, so the card's mode is re-read whenever the user returns. */
    fun refreshEffectiveMode() {
        viewModelScope.launch { wallpaperModeResolver.isAtmosphereEngineActive() }
    }

    /**
     * A missing->granted transition re-runs the MediaStore availability sweep, so references badged
     * unavailable by the revocation self-heal without a restart.
     */
    fun refreshMediaAccess() {
        val granted = wallpaperSources.hasMediaAccess()

        val wasGranted = hasMediaAccess.value
        hasMediaAccess.value = granted
        if (granted && !wasGranted) {
            viewModelScope.launch { repository.reconcileMediaStoreAvailability() }
        }
    }

    fun setRevertToDefault(isChecked: Boolean) {
        viewModelScope.launch { appDataStore.setRevertToDefault(isChecked) }
    }

    fun setDefaultWallpaperFromPick(uri: Uri) {
        viewModelScope.launch {
            val newUri = imageInternalizer.internalizeImages(listOf(uri)).firstOrNull()
            if (newUri == null) {
                Log.e(TAG, "Failed to internalize new default wallpaper, keeping previous one")
                return@launch
            }
            repository.setDefaultWallpaper(newUri.toString())
        }
    }

    fun applyDefaultWallpaperNow() {
        if (isApplyingDefault.value) return

        viewModelScope.launch {
            isApplyingDefault.value = true
            try {
                if (!wallpaperDelivery.applyDefaultWallpaper()) {
                    Log.e(TAG, "Applying the default wallpaper on request failed")
                }
            } finally {
                isApplyingDefault.value = false
            }
        }
    }
}
