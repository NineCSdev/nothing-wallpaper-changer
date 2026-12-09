package com.ninecsdev.wallpaperchanger.service

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Icon
import android.widget.Toast
import androidx.core.graphics.createBitmap
import com.ninecsdev.wallpaperchanger.R
import com.ninecsdev.wallpaperchanger.data.WallpaperRepository
import com.ninecsdev.wallpaperchanger.data.local.PreviewFile
import com.ninecsdev.wallpaperchanger.data.source.GridThumbnailCache
import com.ninecsdev.wallpaperchanger.data.source.ThumbnailBox
import com.ninecsdev.wallpaperchanger.di.ApplicationScope
import com.ninecsdev.wallpaperchanger.model.WallpaperCollection
import com.ninecsdev.wallpaperchanger.model.resolveCollectionDisplayName
import com.ninecsdev.wallpaperchanger.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds

/**
 * Keeps the launcher shortcuts in step with the collections: "Next wallpaper" plus the most recently used
 * collections that are not showing, and pinned "Switch to" shortcuts renamed or disabled with their collection.
 */
@Singleton
class ShortcutPublisher @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val repository: WallpaperRepository,
    private val gridThumbnailCache: GridThumbnailCache,
    @param:ApplicationScope private val scope: CoroutineScope
) {
    private companion object {
        const val TAG = "ShortcutPublisher"
        const val NEXT_ID = "next_wallpaper"
        const val COLLECTION_PREFIX = "collection_"
        const val RECENT_COLLECTIONS = 3
        const val EMPTY_CELL = 0xFF1A1A1A.toInt()

        /** Lets a switch's several writes (assignment, use time, previews) settle into one publish. */
        const val SETTLE_MS = 500L
    }

    /** Only what a shortcut shows. [covers] are the up to four images its card shows. */
    private data class Entry(
        val id: Long,
        val name: String,
        val isFavorites: Boolean,
        val covers: List<PreviewFile>
    )

    /** The launcher's "recent" collections in order, and every collection a pinned shortcut may name. */
    private data class Shortcuts(val recent: List<Entry>, val all: List<Entry>)

    private fun WallpaperCollection.toEntry(previews: List<PreviewFile>?) =
        Entry(id, name, isFavorites, previews.orEmpty().take(4))

    private val shortcutManager: ShortcutManager = appContext.getSystemService(ShortcutManager::class.java)

    // Background updates are rate-limited, so only what changed is sent; a refused call is retried next time
    private var publishedRecent: List<Entry>? = null
    private var publishedPinned: Map<String, Entry> = emptyMap()

    @OptIn(FlowPreview::class)
    fun start() {
        combine(repository.getAllCollections(), repository.observeCollectionPreviews()) { all, previews ->
            val collections = all.filterNot { it.isDefaults }
            Shortcuts(
                recent = collections.filterNot { it.isActive }.sortedByDescending { it.lastUsedAt }
                    .take(RECENT_COLLECTIONS).map { it.toEntry(previews[it.id]?.previewFiles) },
                all = collections.map { it.toEntry(previews[it.id]?.previewFiles) }
            )
        }
            .distinctUntilChanged()
            .debounce(SETTLE_MS.milliseconds)
            .onEach(::publish)
            .launchIn(scope)
    }

    /** Asks the launcher to pin a "Switch to" shortcut; the launcher shows its own confirmation. */
    suspend fun requestPin(collection: WallpaperCollection) {
        val previews = repository.observeCollectionPreviews().first()[collection.id]?.previewFiles
        val shortcut = collectionShortcut(collection.toEntry(previews))
        val requested = try {
            shortcutManager.isRequestPinShortcutSupported && shortcutManager.requestPinShortcut(shortcut, null)
        } catch (e: Exception) {
            Log.w(TAG, "Could not pin a shortcut for collection ${collection.id}", e)
            false
        }
        if (!requested) Toast.makeText(appContext, R.string.quick_pin_unsupported, Toast.LENGTH_SHORT).show()
    }

    /** Lets the launcher rank the shortcuts by use. A null [collectionId] is "Next wallpaper". */
    fun reportUsed(collectionId: Long?) {
        try {
            shortcutManager.reportShortcutUsed(collectionId?.let(::idFor) ?: NEXT_ID)
        } catch (e: Exception) {
            Log.w(TAG, "Could not report a shortcut's use", e)
        }
    }

    private suspend fun publish(shortcuts: Shortcuts) {
        try {
            if (shortcuts.recent != publishedRecent) {
                val shown = listOf(nextShortcut()) + shortcuts.recent.mapIndexed { i, entry -> collectionShortcut(entry, rank = i + 1) }
                if (shortcutManager.setDynamicShortcuts(shown)) publishedRecent = shortcuts.recent
                else Log.w(TAG, "The launcher shortcuts were rate-limited; retrying on the next change")
            }

            val byId = shortcuts.all.associateBy { idFor(it.id) }
            val (live, gone) = shortcutManager.pinnedShortcuts
                .filter { it.id.startsWith(COLLECTION_PREFIX) }
                .partition { it.id in byId }
            val changed = live.map { byId.getValue(it.id) }.filter { publishedPinned[idFor(it.id)] != it }
            if (changed.isNotEmpty()) {
                val ids = changed.map { idFor(it.id) }
                shortcutManager.enableShortcuts(ids)
                if (shortcutManager.updateShortcuts(changed.map { collectionShortcut(it) })) publishedPinned = publishedPinned + changed.associateBy { idFor(it.id) }
                else Log.w(TAG, "The pinned shortcuts were rate-limited; retrying on the next change")
            }
            if (gone.isNotEmpty()) {
                shortcutManager.disableShortcuts(gone.map { it.id }, appContext.getString(R.string.quick_collection_gone))
                publishedPinned = publishedPinned - gone.map { it.id }.toSet()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not publish the launcher shortcuts", e)
        }
    }

    private fun idFor(collectionId: Long) = "$COLLECTION_PREFIX$collectionId"

    private fun nextShortcut(): ShortcutInfo =
        ShortcutInfo.Builder(appContext, NEXT_ID)
            .setShortLabel(appContext.getString(R.string.shortcut_next_short))
            .setLongLabel(appContext.getString(R.string.shortcut_next_long))
            .setIcon(Icon.createWithResource(appContext, R.drawable.ic_shortcut_next))
            .setIntent(Intent(appContext, ShortcutActivity::class.java).setAction(ShortcutActivity.ACTION_NEXT_WALLPAPER))
            .setRank(0)
            .build()

    private suspend fun collectionShortcut(entry: Entry, rank: Int = 0): ShortcutInfo {
        val name = resolveCollectionDisplayName(appContext::getString, entry.name, entry.isFavorites)
        return ShortcutInfo.Builder(appContext, idFor(entry.id))
            .setShortLabel(name)
            .setLongLabel(appContext.getString(R.string.shortcut_switch_long, name))
            .setIcon(gridIcon(entry.covers) ?: Icon.createWithResource(appContext, R.drawable.ic_shortcut_collection))
            .setIntent(
                Intent(appContext, ShortcutActivity::class.java)
                    .setAction(ShortcutActivity.ACTION_SWITCH_COLLECTION)
                    .putExtra(ShortcutActivity.EXTRA_COLLECTION_ID, entry.id)
            )
            .setRank(rank)
            .build()
    }

    /**
     * The collection's card grid as an adaptive bitmap: four squares filling the middle two thirds the
     * launcher shows, which it masks to its icon shape. Null (the generic icon) when no picture was decoded.
     */
    private suspend fun gridIcon(covers: List<PreviewFile>): Icon? = withContext(Dispatchers.IO) {
        try {
            val size = shortcutManager.iconMaxWidth
            val inset = size / 6
            val cell = size / 3
            val cells = covers.map { cellBitmap(it, cell) }
            if (cells.all { it == null }) return@withContext null

            val bitmap = createBitmap(size, size)
            val canvas = Canvas(bitmap).apply { drawColor(android.graphics.Color.BLACK) }
            val empty = Paint().apply { color = EMPTY_CELL }
            for (i in 0 until 4) {
                val left = (inset + (i % 2) * cell).toFloat()
                val top = (inset + (i / 2) * cell).toFloat()
                val image = cells.getOrNull(i)
                if (image != null) canvas.drawBitmap(image, centerSquare(image), RectF(left, top, left + cell, top + cell), null)
                else canvas.drawRect(left, top, left + cell, top + cell, empty)
            }
            Icon.createWithAdaptiveBitmap(bitmap)
        } catch (e: Exception) {
            Log.w(TAG, "Could not draw a collection grid as a shortcut icon", e)
            null
        }
    }

    private suspend fun cellBitmap(file: PreviewFile, size: Int): Bitmap? =
        gridThumbnailCache.fileFor(file.fileId, file.uriString, file.sourceType, file.isAvailable, ThumbnailBox(size, size, fill = true))
            ?.let { BitmapFactory.decodeFile(it.path) }

    private fun centerSquare(source: Bitmap): Rect {
        val side = minOf(source.width, source.height)
        val left = (source.width - side) / 2
        val top = (source.height - side) / 2
        return Rect(left, top, left + side, top + side)
    }
}
