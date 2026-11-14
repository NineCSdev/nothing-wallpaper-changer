package com.ninecsdev.wallpaperchanger.logic.rotation

import com.ninecsdev.wallpaperchanger.data.WallpaperRepository
import com.ninecsdev.wallpaperchanger.data.local.AppDataStore
import com.ninecsdev.wallpaperchanger.logic.atmosphere.WallpaperModeResolver
import com.ninecsdev.wallpaperchanger.model.RotationSlot
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperDestination
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The slots in effect. A different collection per screen only takes effect while delivery is static
 * and the destination is both screens; otherwise the one screen in effect rotates alone, and the
 * engine, which shows the photo on the lock screen, draws from the lock collection.
 */
internal fun resolveSlots(
    effectiveMode: WallpaperMode,
    destination: WallpaperDestination,
    lockCollectionId: Long?,
    homeCollectionId: Long?
): List<RotationSlot> {
    val lock = lockCollectionId ?: homeCollectionId ?: return emptyList()
    val home = homeCollectionId ?: lock

    if (effectiveMode == WallpaperMode.ATMOSPHERE) return listOf(RotationSlot(WallpaperDestination.BOTH, lock))

    return when (destination) {
        WallpaperDestination.LOCK -> listOf(RotationSlot(WallpaperDestination.LOCK, lock))
        WallpaperDestination.HOME -> listOf(RotationSlot(WallpaperDestination.HOME, home))
        WallpaperDestination.BOTH ->
            if (lock == home) {
                listOf(RotationSlot(WallpaperDestination.BOTH, lock))
            } else {
                listOf(RotationSlot(WallpaperDestination.LOCK, lock), RotationSlot(WallpaperDestination.HOME, home))
            }
    }
}

/** The single authority on which rotations exist, for the magazine, the triggers and delivery alike. */
@Singleton
class RotationSlotResolver @Inject constructor(
    private val repository: WallpaperRepository,
    private val appDataStore: AppDataStore,
    private val wallpaperModeResolver: WallpaperModeResolver
) {
    /** Follows effective mode as of its last read, so it lags a mode change until the next one. */
    val slots: Flow<List<RotationSlot>> = combine(
        wallpaperModeResolver.effectiveModeFlow,
        appDataStore.wallpaperDestinationFlow(),
        repository.assignedCollectionIdsFlow()
    ) { mode, destination, (lock, home) ->
        resolveSlots(mode, destination, lock, home)
    }.distinctUntilChanged()

    /** Read fresh, for a decision that must not act on a lagging mode. */
    suspend fun current(): List<RotationSlot> {
        val (lock, home) = repository.assignedCollectionIdsFlow().first()
        return resolveSlots(wallpaperModeResolver.effectiveMode(), appDataStore.getWallpaperDestination(), lock, home)
    }
}
