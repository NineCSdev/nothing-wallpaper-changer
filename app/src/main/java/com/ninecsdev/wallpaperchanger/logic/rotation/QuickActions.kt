package com.ninecsdev.wallpaperchanger.logic.rotation

import com.ninecsdev.wallpaperchanger.data.WallpaperRepository
import com.ninecsdev.wallpaperchanger.data.local.AppDataStore
import com.ninecsdev.wallpaperchanger.logic.lifecycle.ServiceLifecycle
import com.ninecsdev.wallpaperchanger.model.WallpaperCollection
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperDestination
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/** What a quick action did, for the surface that answers the tap. */
sealed interface QuickOutcome {
    data object Shown : QuickOutcome
    data object ShownOnLock : QuickOutcome
    data class Switched(val collection: WallpaperCollection, val rotating: Boolean) : QuickOutcome
    data object NotRotating : QuickOutcome
    data object Busy : QuickOutcome
    data object NothingReady : QuickOutcome
    data object CollectionGone : QuickOutcome
    data object NeedsTarget : QuickOutcome
    data object NothingToReturnTo : QuickOutcome
    data class AlreadyShowing(val collection: WallpaperCollection) : QuickOutcome
}

data class CollectionTileState(
    val targetName: String?,
    val targetIsFavorites: Boolean,
    val isOn: Boolean,
    val hasChoices: Boolean
)

/** Next wallpaper and collection switches for the surfaces outside the app: tiles and launcher shortcuts. */
@Singleton
class QuickActions @Inject constructor(
    private val serviceLifecycle: ServiceLifecycle,
    private val rotationCoordinator: RotationCoordinator,
    private val rotationSlotResolver: RotationSlotResolver,
    private val repository: WallpaperRepository,
    private val appDataStore: AppDataStore
) {
    val collectionTileState: Flow<CollectionTileState> = combine(
        appDataStore.collectionTileFlow(),
        repository.getAllCollections(),
        repository.assignedCollectionIdsFlow()
    ) { tile, all, assigned ->
        val target = all.find { it.id == tile.targetId && !it.isDefaults }
        CollectionTileState(
            targetName = target?.name,
            targetIsFavorites = target?.isFavorites == true,
            isOn = target != null && tile.isOn(assigned),
            hasChoices = all.any { !it.isDefaults }
        )
    }.distinctUntilChanged()

    private suspend fun assigned(): Pair<Long?, Long?> = repository.assignedCollectionIdsFlow().first()

    private suspend fun isRotating(): Boolean = serviceLifecycle.awaitServiceState()?.isRotating == true

    private suspend fun selectable(collectionId: Long): WallpaperCollection? =
        repository.getCollectionById(collectionId)?.takeUnless { it.isDefaults }

    suspend fun next(): QuickOutcome {
        if (!isRotating()) return QuickOutcome.NotRotating

        return when (rotationCoordinator.showNextNow()) {
            RotationOutcome.ROTATED, RotationOutcome.HANDED_OFF -> if (rotationSlotResolver.current().all { it.address == WallpaperDestination.LOCK }) QuickOutcome.ShownOnLock
            else QuickOutcome.Shown
            RotationOutcome.ALREADY_RUNNING -> QuickOutcome.Busy
            RotationOutcome.NOT_DONE -> QuickOutcome.NothingReady
        }
    }

    /** The running service shows the switch at once, paused or not. */
    suspend fun switchTo(collectionId: Long): QuickOutcome = switchTo(selectable(collectionId))

    /** A name held by one collection wins over the id, which a reinstall and restore hands to another. */
    suspend fun switchTo(collectionId: Long, name: String): QuickOutcome {
        val collections = repository.getAllCollections().first().filterNot { it.isDefaults }
        return switchTo(collections.singleOrNull { it.name == name } ?: collections.find { it.id == collectionId })
    }

    private suspend fun switchTo(collection: WallpaperCollection?): QuickOutcome {
        collection ?: return QuickOutcome.CollectionGone
        repository.assignCollection(collection.id, rotationSlotResolver.switchTarget())
        return QuickOutcome.Switched(collection, isRotating())
    }

    /**
     * [switchNow] is the first tap's pick, which switches as well. While the tile is on, a new target takes
     * over its switch and keeps the way back; otherwise a change of target alone does not switch.
     */
    suspend fun setCollectionTileTarget(collectionId: Long, switchNow: Boolean): QuickOutcome? {
        val tile = appDataStore.getCollectionTile()
        if (collectionId == tile.targetId && !switchNow) return null

        appDataStore.setCollectionTileTarget(collectionId)
        if (tile.isOn(assigned())) {
            val target = selectable(collectionId) ?: return QuickOutcome.CollectionGone
            return switchTile(target, tile.back)
        }
        return if (switchNow) toggleCollectionTile() else null
    }

    /** Switches to [target] and remembers [back] as the way there, unless nothing changed, or it landed on [back]. */
    private suspend fun switchTile(target: WallpaperCollection, back: Pair<Long?, Long?>): QuickOutcome {
        val before = assigned()
        repository.assignCollection(target.id, rotationSlotResolver.switchTarget())
        val after = assigned()
        val switched = after != before && after != back
        appDataStore.setCollectionTileSwitch(back.takeIf { switched }, after.takeIf { switched })
        return if (after == before) QuickOutcome.AlreadyShowing(target) else QuickOutcome.Switched(target, isRotating())
    }

    /**
     * Off: remembers both screens' collections and switches to the target. On: puts the remembered pair
     * back exactly, a split included; a deleted half takes the other's.
     */
    // TODO tests: see vault note tests/Collection Switch Rotation Gate Tests.md (collection tile)
    suspend fun toggleCollectionTile(): QuickOutcome {
        val tile = appDataStore.getCollectionTile()
        val target = tile.targetId?.let { selectable(it) } ?: return QuickOutcome.NeedsTarget

        val current = assigned()
        if (!tile.isOn(current)) return switchTile(target, current)

        val returnLock = tile.returnLockId?.let { selectable(it) }
        val returnHome = tile.returnHomeId?.let { selectable(it) }
        appDataStore.setCollectionTileSwitch(null, null)
        val lockBack = returnLock ?: returnHome ?: return QuickOutcome.NothingToReturnTo
        val homeBack = returnHome ?: lockBack

        if (lockBack.id == homeBack.id) {
            repository.assignCollection(lockBack.id, WallpaperDestination.BOTH)
        } else {
            repository.assignCollection(lockBack.id, WallpaperDestination.LOCK)
            repository.assignCollection(homeBack.id, WallpaperDestination.HOME)
        }
        return QuickOutcome.Switched(lockBack, isRotating())
    }
}
