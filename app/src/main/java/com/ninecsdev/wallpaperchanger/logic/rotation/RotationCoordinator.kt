package com.ninecsdev.wallpaperchanger.logic.rotation

import com.ninecsdev.wallpaperchanger.util.Log
import com.ninecsdev.wallpaperchanger.data.WallpaperRepository
import com.ninecsdev.wallpaperchanger.data.local.AppDataStore
import com.ninecsdev.wallpaperchanger.logic.atmosphere.AtmosphereDelivery
import com.ninecsdev.wallpaperchanger.logic.atmosphere.WallpaperModeResolver
import com.ninecsdev.wallpaperchanger.logic.delivery.DeliveryOutcome
import com.ninecsdev.wallpaperchanger.logic.delivery.WallpaperDelivery
import com.ninecsdev.wallpaperchanger.model.RotationSlot
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperDestination
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperMode
import com.ninecsdev.wallpaperchanger.model.policyOr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds

/** What one [RotationCoordinator.rotateOnce] attempt did. */
enum class RotationOutcome {
    /** Applied and on screen, the rotation advanced. */
    ROTATED,

    /**
     * Handed to the live engine, the advance runs in [RotationCoordinator.confirmDeferredDisplay] if and
     * when the engine reports the image actually shown.
     */
    HANDED_OFF,

    NOT_DONE,

    /** Refused: another rotation held the guard.*/
    ALREADY_RUNNING
}

/** The single entry point for rotating once; callers contribute their own preconditions. */
@Singleton
class RotationCoordinator @Inject constructor(
    private val repository: WallpaperRepository,
    private val magazine: Magazine,
    private val rotationSlotResolver: RotationSlotResolver,
    private val wallpaperDelivery: WallpaperDelivery,
    private val appDataStore: AppDataStore,
    private val atmosphereDelivery: AtmosphereDelivery,
    private val wallpaperModeResolver: WallpaperModeResolver
) {
    companion object {
        private const val TAG = "RotationCoordinator"
        private const val SWITCH_TAG = "CollectionSwitch"
        private const val NEXT_TAG = "NextWallpaper"
        private const val REVERT_TAG = "RevertToDefault"
        private const val REVERT_RETRY_DELAY_MS = 100L

        /** Upper bound on the swap pipeline, so a wedged read cannot leave the guard latched forever. */
        const val WORK_TIMEOUT_MS = 30_000L

        /** Short, because the rotation holding the guard is expected to finish within seconds. */
        const val ALREADY_RUNNING_RETRY_DELAY_MS = 5_000L
    }

    /** Held across the apply and refill. Static rotations are covered end to end; the atmosphere path releases it at delivery. */
    private val isWorkInProgress = AtomicBoolean(false)

    /**
     * Rotates every slot that is due, each under its own collection's policy, at most one call at a time.
     * [screenOn] leaves out a slot only the lock screen shows: nobody sees it change until the next lock.
     * [onApplied] fires once the images are applied or delivered, before the buffer refills, so the
     * screen-state receiver can release its broadcast early.
     */
    // TODO tests: see vault note tests/Global Rotation Policy Tests.md
    suspend fun rotateOnce(
        logTag: String,
        screenOn: Boolean = false,
        onApplied: () -> Unit = {}
    ): RotationOutcome = guarded(logTag) { rotateGuarded(logTag, screenOn, onApplied) }

    /**
     * Shows [slot]'s prepared image regardless of its rotation policy, if its collection has not been
     * shown since it was assigned. Shares the rotation guard, so the caller retries [RotationOutcome.ALREADY_RUNNING].
     */
    // TODO tests: see vault note tests/Collection Switch Rotation Gate Tests.md
    suspend fun applySwitch(slot: RotationSlot): RotationOutcome = guarded(SWITCH_TAG) { switchGuarded(slot) }

    /**
     * Shows every slot's prepared image now, whatever its rotation policy, even while rotation is paused:
     * the user asked for it. Shares the rotation guard, and the caller reports [RotationOutcome.ALREADY_RUNNING].
     */
    // TODO tests: see vault note tests/Collection Switch Rotation Gate Tests.md (next wallpaper)
    suspend fun showNextNow(): RotationOutcome = guarded(NEXT_TAG) { nextGuarded() }

    private suspend fun guarded(logTag: String, work: suspend () -> RotationOutcome): RotationOutcome {
        if (!isWorkInProgress.compareAndSet(false, true)) {
            Log.d(TAG, "$logTag: a rotation is already in progress. Skipping.")
            return RotationOutcome.ALREADY_RUNNING
        }

        return try {
            withTimeout(WORK_TIMEOUT_MS.milliseconds) { work() }
        } catch (_: TimeoutCancellationException) {
            Log.w(TAG, "$logTag: rotation timed out after ${WORK_TIMEOUT_MS}ms. Cancelled.")
            RotationOutcome.NOT_DONE
        } catch (e: CancellationException) {
            // Not a failed rotation: the scope owning this call is in teardown
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "$logTag: error during rotation", e)
            RotationOutcome.NOT_DONE
        } finally {
            isWorkInProgress.set(false)
        }
    }

    // TODO tests: see vault note tests/Rotation Slot Tests.md
    private suspend fun rotateGuarded(
        logTag: String,
        screenOn: Boolean,
        onApplied: () -> Unit
    ): RotationOutcome {
        val slots = rotationSlotResolver.current().filter { !screenOn || it.address != WallpaperDestination.LOCK }
        if (slots.isEmpty()) {
            Log.w(TAG, "$logTag: nothing to rotate. Skipping.")
            return RotationOutcome.NOT_DONE
        }

        // Every slot is applied before any refill, so the second screen never waits on a render
        val outcomes = slots.associateWith { applyIfDue(logTag, it) }
        // A skipped slot has already said why
        val attempted = outcomes.filterValues { it != null }
        if (attempted.isNotEmpty()) {
            Log.i(TAG, "$logTag: " + attempted.entries.joinToString { (slot, outcome) -> "${slot.address} $outcome" })
        }
        if (outcomes.values.any { it == DeliveryOutcome.SHOWN || it == DeliveryOutcome.DEFERRED }) onApplied()

        outcomes.forEach { (slot, outcome) ->
            if (outcome == DeliveryOutcome.SHOWN) magazine.refillDiskBuffer(slot.screen)
        }

        return when {
            DeliveryOutcome.SHOWN in outcomes.values -> RotationOutcome.ROTATED
            DeliveryOutcome.DEFERRED in outcomes.values -> RotationOutcome.HANDED_OFF
            // Nothing was delivered, so nothing to advance and nothing to refill.
            else -> RotationOutcome.NOT_DONE
        }
    }

    /** Null when [slot] is not due or has nothing prepared. A shown image stamps the rotation clock. */
    // TODO tests: see vault note tests/Collection Switch Rotation Gate Tests.md
    private suspend fun applyIfDue(logTag: String, slot: RotationSlot): DeliveryOutcome? {
        val collection = repository.getCollectionById(slot.collectionId)
        if (collection == null) {
            Log.w(TAG, "$logTag: collection ${slot.collectionId} on ${slot.address} no longer exists. Skipping.")
            return null
        }

        // Read fresh at rotation time: the global policy can have changed since the trigger was armed
        val policy = collection.rotationPolicy.policyOr(appDataStore.getRotationPolicy())
        if (!policy.shouldRotateAt(collection.lastWallpaperChangeAt)) {
            Log.d(TAG, "$logTag: ${slot.address} not due yet under $policy.")
            return null
        }

        // Pinned to the slot's collection as a switch re-anchors the gate to "due now"
        val applied = magazine.withBufferFor(slot) { wallpaperDelivery.applyBufferWallpaper(slot) }
        if (applied == null) {
            Log.w(TAG, "$logTag: nothing prepared for collection ${slot.collectionId} on ${slot.address} yet. Skipping.")
        }
        if (applied == DeliveryOutcome.SHOWN) repository.markWallpaperChanged(slot.collectionId)
        return applied
    }

    private suspend fun switchGuarded(slot: RotationSlot): RotationOutcome {
        // The assignments may have moved on while this waited for the guard
        if (slot !in rotationSlotResolver.current()) return RotationOutcome.NOT_DONE
        val collection = repository.getCollectionById(slot.collectionId) ?: return RotationOutcome.NOT_DONE

        // Assigning cleared it, so a stamp means a rotation has already shown this collection since
        if (collection.lastWallpaperChangeAt != null) {
            Log.d(TAG, "$SWITCH_TAG: collection ${collection.id} was already shown since it was assigned.")
            return RotationOutcome.NOT_DONE
        }

        val atmosphere = wallpaperModeResolver.effectiveMode() == WallpaperMode.ATMOSPHERE
        // Lock-only shows nothing until the next lock, which the cleared anchor already makes due
        if (!atmosphere && slot.address == WallpaperDestination.LOCK) return RotationOutcome.NOT_DONE

        if (!showNow(SWITCH_TAG, slot, atmosphere)) return RotationOutcome.NOT_DONE
        magazine.refillDiskBuffer(slot.screen)
        return RotationOutcome.ROTATED
    }

    private suspend fun nextGuarded(): RotationOutcome {
        val slots = rotationSlotResolver.current()
        val atmosphere = wallpaperModeResolver.effectiveMode() == WallpaperMode.ATMOSPHERE

        // Every slot is applied before any refill, so the second screen never waits on a render
        val shown = slots.filter { showNow(NEXT_TAG, it, atmosphere) }
        shown.forEach { magazine.refillDiskBuffer(it.screen) }
        return if (shown.isEmpty()) RotationOutcome.NOT_DONE else RotationOutcome.ROTATED
    }

    /** Shows [slot]'s prepared image at once and stamps its rotation clock; the caller refills. */
    private suspend fun showNow(logTag: String, slot: RotationSlot, atmosphere: Boolean): Boolean {
        val applied = magazine.withBufferFor(slot) {
            if (!atmosphere) wallpaperDelivery.applyBufferWallpaper(slot)
            else if (atmosphereDelivery.deliverPreparedNow()) DeliveryOutcome.SHOWN
            else DeliveryOutcome.FAILED
        }
        if (applied != DeliveryOutcome.SHOWN) {
            Log.w(TAG, "$logTag: nothing shown for collection ${slot.collectionId} on ${slot.address} ($applied).")
            return false
        }

        Log.i(TAG, "$logTag: showed collection ${slot.collectionId} on ${slot.address}.")
        repository.markWallpaperChanged(slot.collectionId)
        return true
    }

    /**
     * The deferred second half of an atmosphere rotation: the engine reports it has shown the image.
     * A [RotationOutcome.HANDED_OFF] without a call here is legitimate; a never-shown delivery must not burn a rotation.
     */
    // TODO tests: see vault note tests/Collection Switch Rotation Gate Tests.md
    suspend fun confirmDeferredDisplay() {
        // Consuming the latch is what records the delivered image as the live one
        val deliveredId = atmosphereDelivery.confirmDisplayed()

        if (deliveredId == null) {
            Log.w(TAG, "Atmosphere display with no delivery on record; not advancing.")
            return
        }

        Log.i(TAG, "The engine showed the delivery for collection $deliveredId; advancing.")
        repository.markWallpaperChanged(deliveredId)

        rotationSlotResolver.current()
            .firstOrNull { it.collectionId == deliveredId }
            ?.let { magazine.refillDiskBuffer(it.screen) }
    }

    /**
     * What a service stop does: each slot lands on its own collection's default override, else the global
     * default. Slots that land on the same image share one write. Waits out an apply already in flight, so
     * the default is the last image written.
     */
    // TODO tests: see vault note tests/Default Wallpaper Membership Tests.md (per-collection override)
    suspend fun revertToDefault() {
        while (guarded(REVERT_TAG) { revertGuarded(); RotationOutcome.ROTATED } == RotationOutcome.ALREADY_RUNNING) {
            delay(REVERT_RETRY_DELAY_MS.milliseconds)
        }
    }

    private suspend fun revertGuarded() {
        val slots = rotationSlotResolver.current()
        if (slots.isEmpty()) {
            wallpaperDelivery.applyDefaultWallpaper()
            return
        }

        slots.mapNotNull { slot -> repository.getCollectionDefaultOrGlobal(slot.collectionId)?.let { it to slot.address } }
            .groupBy({ it.first }, { it.second })
            .forEach { (wallpaper, addresses) ->
                wallpaperDelivery.applyWallpaper(wallpaper, addresses.singleOrNull() ?: WallpaperDestination.BOTH)
            }
    }
}
