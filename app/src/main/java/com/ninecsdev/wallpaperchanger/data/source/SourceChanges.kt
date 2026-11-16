package com.ninecsdev.wallpaperchanger.data.source

import android.os.SystemClock
import com.ninecsdev.wallpaperchanger.util.Log
import com.ninecsdev.wallpaperchanger.di.ApplicationScope
import com.ninecsdev.wallpaperchanger.model.enums.SourceType
import com.ninecsdev.wallpaperchanger.util.mapConcurrently
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Notices a file rewritten in place by another app, which keeps its uri and so keeps hitting the
 * decodes already in memory. Remembers the stamp of the outside files shown most recently this process,
 * the lifetime of the memory those decodes sit in, and compares them again on [reprobe].
 */
@Singleton
class SourceChanges @Inject constructor(
    private val wallpaperSources: WallpaperSources,
    @param:ApplicationScope private val scope: CoroutineScope
) {
    private companion object {
        const val TAG = "SourceChanges"
        const val PROBE_CONCURRENCY = 10

        /** More files than the memory cache holds decodes of, so one dropped from here has no decode left to go stale. */
        const val MAX_TRACKED = 500
    }

    /** A null [stamp] is a picture of unknown age, which the next probe takes as changed. */
    private class Shown(val sourceType: SourceType, val stamp: String?)

    /** Least recently requested first; guarded by itself. */
    private val shown = object : LinkedHashMap<String, Shown>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Shown>?) = size > MAX_TRACKED
    }

    // Conflated: a reprobe asked for while one runs is run once more after it, never alongside it
    private val reprobeRequests = Channel<Unit>(Channel.CONFLATED)
    private var round = 0

    private val _stamps = MutableStateFlow<Map<String, String>>(emptyMap())

    /**
     * By uri, a token that moves each time the file is found changed, to key its decodes by.
     * An unchanged file has no entry, so its cache keys never move.
     */
    val stamps: StateFlow<Map<String, String>> = _stamps.asStateFlow()

    init {
        scope.launch { for (request in reprobeRequests) probe() }
    }

    /**
     * [stamp] is the source's as read before the picture about to be shown was decoded: never newer than it,
     * or a change between the two is missed. Null when the picture may be older than anything known of the source.
     */
    fun record(uri: String, sourceType: SourceType, stamp: String?) {
        // Nothing outside the app can rewrite an internal copy
        if (sourceType == SourceType.INTERNALIZED) return
        synchronized(shown) {
            // The first stamp stands, being the oldest decode's; an unknown one always replaces it
            if (stamp == null || shown[uri] == null) shown[uri] = Shown(sourceType, stamp)
        }
    }

    /** For a file about to be shown with no stamp at hand. Suspends only the first time, to read one before the decode. */
    suspend fun track(uri: String, sourceType: SourceType) {
        if (sourceType == SourceType.INTERNALIZED || touch(uri)) return
        record(uri, sourceType, wallpaperSources.fingerprint(uri, sourceType).stamp)
    }

    /** Marks [uri] as still in use, so it outlasts the files requested longer ago. False if it is not tracked. */
    fun touch(uri: String): Boolean = synchronized(shown) { shown[uri] != null }

    /** A file that cannot be read changes nothing here: it keeps its last picture, and availability is decided elsewhere. */
    fun reprobe() {
        reprobeRequests.trySend(Unit)
    }

    private suspend fun probe() {
        val tracked = synchronized(shown) { shown.toMap() }
        if (tracked.isEmpty()) return

        val startedAt = SystemClock.elapsedRealtime()
        val current = currentFingerprints(tracked)
        round++
        val changed = buildMap {
            tracked.forEach { (uri, entry) ->
                val stamp = current[uri]?.stamp ?: return@forEach
                if (stamp == entry.stamp) return@forEach
                synchronized(shown) {
                    // Recorded again while probing: that record is the one to compare next time
                    if (shown[uri] === entry) shown[uri] = Shown(entry.sourceType, stamp)
                }
                // Not the stamp: the same one is found changed again after a failed reload
                put(uri, round.toString())
            }
        }
        if (changed.isEmpty()) return
        Log.d(TAG, "Re-probed ${tracked.size} files in ${SystemClock.elapsedRealtime() - startedAt} ms, ${changed.size} changed")
        _stamps.update { it + changed }
    }

    private suspend fun currentFingerprints(tracked: Map<String, Shown>): Map<String, SourceFingerprint> {
        val (media, documents) = tracked.keys.partition { tracked[it]?.sourceType == SourceType.MEDIA_STORE }
        // One by one: listing their folder instead costs by the folder's size, not by how much of it was shown.
        // IMPORTANT: assumes FOLDER_DOC is the only outside type besides MediaStore; pass each entry's own type once there is a third
        val probed = documents.mapConcurrently(PROBE_CONCURRENCY) { it to wallpaperSources.fingerprint(it, SourceType.FOLDER_DOC) }
        return wallpaperSources.fingerprintMediaStore(media) + probed
    }
}
