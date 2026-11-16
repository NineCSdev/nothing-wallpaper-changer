package com.ninecsdev.wallpaperchanger.logic.rotation

import com.ninecsdev.wallpaperchanger.util.Log
import com.ninecsdev.wallpaperchanger.data.WallpaperRepository
import com.ninecsdev.wallpaperchanger.logic.delivery.WallpaperBuffer
import com.ninecsdev.wallpaperchanger.logic.delivery.BufferPreparationResult
import com.ninecsdev.wallpaperchanger.model.RotationSlot
import com.ninecsdev.wallpaperchanger.model.enums.CropRule
import com.ninecsdev.wallpaperchanger.model.WallpaperCollection
import com.ninecsdev.wallpaperchanger.model.WallpaperImage
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperScreen
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Owns the in-memory rotation state (a "magazine" per screen) and the shuffle cycle. All mutable state
 * is guarded by a single [Mutex], so a screen-off refill and a reactive reload cannot interleave and
 * only one image is ever being rendered.
 */
@Singleton
class Magazine @Inject constructor(
    private val repository: WallpaperRepository,
    private val wallpaperBuffer: WallpaperBuffer,
    private val rotationSlotResolver: RotationSlotResolver
) {
    private companion object {
        const val TAG = "Magazine"
    }

    /** One screen's shuffled images. Only touch while holding [mutex]. */
    private class Shuffle {
        val images = mutableListOf<WallpaperImage>()
        var pointer = -1
        var cropRule: CropRule = WallpaperCollection.DEFAULT_CROP_RULE

        /** The collection it was last loaded from, set once its buffer refill has been attempted. */
        val loadedCollectionId = MutableStateFlow<Long?>(null)

        fun clear() {
            images.clear()
            pointer = -1
        }
    }

    private val mutex = Mutex()
    private val shuffles = WallpaperScreen.entries.associateWith { Shuffle() }

    private var collectorJobs: List<Job> = emptyList()

    /** The slots in effect whose magazine is loaded, and so have had their buffer refill attempted. */
    val readySlots: Flow<Set<RotationSlot>> = combine(
        rotationSlotResolver.slots,
        shuffles.getValue(WallpaperScreen.LOCK).loadedCollectionId,
        shuffles.getValue(WallpaperScreen.HOME).loadedCollectionId
    ) { slots, lock, home ->
        slots.filterTo(mutableSetOf()) { slot ->
            slot.collectionId == if (slot.screen == WallpaperScreen.LOCK) lock else home
        }
    }.distinctUntilChanged()

    /**
     * Idempotent across service restarts. Suspends until every screen's first load and refill complete,
     * so the buffers are ready before the caller marks the service Running. Cancelling [scope] tears it down.
     */
    suspend fun start(scope: CoroutineScope) {
        collectorJobs.forEach { it.cancel() }

        val firstLoads = mutableListOf<CompletableDeferred<Unit>>()
        collectorJobs = shuffles.map { (screen, shuffle) ->
            val firstLoad = CompletableDeferred<Unit>().also(firstLoads::add)
            // Collect off the main thread: the magazine shuffle/rebuild runs in the collector block.
            scope.launch(Dispatchers.IO) {
                slotImagesFlow(screen).collectLatest { snapshot ->
                    try {
                        reloadAndRefill(screen, shuffle, snapshot)
                    } finally {
                        firstLoad.complete(Unit)
                    }
                }
            }
        }
        firstLoads.forEach { it.await() }
    }

    /** The collection rotating on [screen] with its available images; null while no slot uses the screen. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun slotImagesFlow(screen: WallpaperScreen): Flow<Pair<WallpaperCollection, List<WallpaperImage>>?> =
        rotationSlotResolver.slots
            .map { slots -> slots.firstOrNull { it.screen == screen }?.collectionId }
            .distinctUntilChanged()
            .flatMapLatest { collectionId ->
                if (collectionId == null) flowOf(null) else repository.collectionImagesFlow(collectionId)
            }

    /** Atomic with respect to a concurrent screen-off refill. A null snapshot (no slot on the screen) clears its magazine. */
    private suspend fun reloadAndRefill(
        screen: WallpaperScreen,
        shuffle: Shuffle,
        snapshot: Pair<WallpaperCollection, List<WallpaperImage>>?
    ) {
        mutex.withLock {
            if (snapshot == null) {
                shuffle.clear()
                shuffle.loadedCollectionId.value = null
                return
            }
            val (collection, images) = snapshot
            shuffle.images.clear()
            shuffle.images.addAll(images.shuffled())
            shuffle.pointer = -1
            shuffle.cropRule = collection.defaultCropRule
            Log.d(TAG, "Loaded collection ${collection.id} for $screen: ${shuffle.images.size} images.")

            refillLocked(screen, shuffle, reuse = false)
            shuffle.loadedCollectionId.value = collection.id
        }
    }

    /**
     * Advances [screen] to its next image and pre-renders it. A definitively gone source is marked unavailable,
     * never deleted, so the user's curation survives and [WallpaperRepository.reprobeUnavailableFiles] can restore it.
     */
    suspend fun refillDiskBuffer(screen: WallpaperScreen): Boolean = mutex.withLock {
        refillLocked(screen, shuffles.getValue(screen), reuse = true)
    }

    /** Re-prepares every screen that has a magazine, for a change in how a buffer must be framed. */
    suspend fun refillDiskBuffers() = mutex.withLock {
        shuffles.forEach { (screen, shuffle) ->
            if (shuffle.images.isNotEmpty()) refillLocked(screen, shuffle, reuse = false)
        }
    }

    /**
     * Runs [block] only if the buffer prepared for [slot]'s screen belongs to its collection, else returns
     * null. Takes the reload lock, so an in-flight rebuild is waited out and none starts meanwhile.
     * [block] must not re-enter the magazine.
     */
    // TODO tests: see vault note tests/Collection Switch Rotation Gate Tests.md
    suspend fun <T> withBufferFor(slot: RotationSlot, block: suspend () -> T): T? = mutex.withLock {
        val prepared = wallpaperBuffer.preparedCollectionId(slot.screen)

        if (prepared != slot.collectionId) {
            Log.w(TAG, "The buffer prepared for ${slot.screen} belongs to collection $prepared, not ${slot.collectionId}.")
            return@withLock null
        }
        block()
    }

    /** [reuse] is for the refill that follows a rotation; a reload or a framing change always renders afresh. */
    private suspend fun refillLocked(screen: WallpaperScreen, shuffle: Shuffle, reuse: Boolean): Boolean {
        val images = shuffle.images
        val maxAttempts = images.size
        if (maxAttempts == 0) return forgetPreparedAndFail(screen)

        for (attempt in 0 until maxAttempts) {
            if (images.isEmpty()) break

            shuffle.pointer++
            if (shuffle.pointer >= images.size) {
                Log.d(TAG, "Cycle complete for $screen. Reshuffling for new sequence.")
                reshuffle(images)
                shuffle.pointer = 0
            }
            val nextImage = images[shuffle.pointer]

            when (val result = wallpaperBuffer.prepareNextWallpaper(screen, nextImage, shuffle.cropRule, reuse)) {
                is BufferPreparationResult.Success -> return true
                is BufferPreparationResult.Failure -> {
                    if (result.definitive) {
                        Log.w(TAG, "Marking wallpaper ${nextImage.id} unavailable: its source is definitively gone.")
                        repository.markFileUnavailable(nextImage.fileId)

                        images.removeAt(shuffle.pointer)
                        // Step back so the next iteration's increment lands on the element that
                        // shifted into this slot instead of skipping it. Empties end at -1 naturally.
                        shuffle.pointer--
                    } else {
                        Log.w(TAG, "Could not prepare wallpaper ${nextImage.id}; it stays in rotation for a later try.")
                    }
                }
            }
        }

        return forgetPreparedAndFail(screen)
    }

    /** Nothing renderable was left, so the stamp on whatever is still on disk is withdrawn */
    private suspend fun forgetPreparedAndFail(screen: WallpaperScreen): Boolean {
        wallpaperBuffer.forgetPrepared(screen)
        return false
    }

    /** Ensures the image that just closed the previous cycle doesn't land first. */
    private fun reshuffle(images: MutableList<WallpaperImage>) {
        val lastShown = images.last()
        images.shuffle()
        if (images.size > 1 && images[0] == lastShown) {
            val swapIndex = (1..images.lastIndex).random()
            images[0] = images[swapIndex]
            images[swapIndex] = lastShown
        }
    }

    /** Only call during teardown, when the magazines won't be read afterward. */
    fun clearMagazine() {
        shuffles.values.forEach { it.clear() }
    }
}
