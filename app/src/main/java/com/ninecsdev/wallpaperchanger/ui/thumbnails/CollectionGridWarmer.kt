package com.ninecsdev.wallpaperchanger.ui.thumbnails

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import coil3.Extras
import coil3.getExtra
import coil3.imageLoader
import coil3.intercept.Interceptor
import coil3.request.ImageRequest
import coil3.request.ImageResult
import coil3.size.Scale
import com.ninecsdev.wallpaperchanger.data.WallpaperRepository
import com.ninecsdev.wallpaperchanger.di.ApplicationScope
import com.ninecsdev.wallpaperchanger.model.WallpaperImage
import com.ninecsdev.wallpaperchanger.util.Bitmaps
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

internal const val GRID_COLUMNS = 3

internal val GRID_CELL_INSET = 1.dp

/** Memory-cache key of a grid thumbnail, reused as the preview's placeholder. Keyed by uri, not id: wallpapers sharing a file share the thumbnail. */
internal fun wallpaperThumbCacheKey(uri: String) = "wallpaper-thumb-$uri"

// Separate key: edited tiles are sized to the screen-aspect frame, so their bitmaps differ
internal fun wallpaperEditThumbCacheKey(uri: String, zoom: Float) = "wallpaper-edit-thumb-$zoom-$uri"

/**
 * An unedited wallpaper's thumbnail, for places smaller than a grid cell. It asks for the cell's own size whatever
 * it draws at: one file is kept per image, so any other size could replace the one the grid draws from.
 */
@Composable
internal fun rememberThumbnailRequest(wallpaper: WallpaperImage): ImageRequest {
    val context = LocalContext.current
    val stamp = LocalSourceStamps.current[wallpaper.uriString]
    val inset = with(LocalDensity.current) { GRID_CELL_INSET.roundToPx() }
    val thumbnail = GridThumbnail(wallpaper.fileId, wallpaper.uriString, wallpaper.sourceType, wallpaper.isAvailable)
    return remember(context, thumbnail, stamp, inset) {
        // Rounded up, because the first columns take the pixels that don't divide evenly
        val screenPx = Bitmaps.getWallpaperCanvasSize(context).first
        val imagePx = (screenPx + GRID_COLUMNS - 1) / GRID_COLUMNS - inset * 2
        ImageRequest.Builder(context)
            .data(thumbnail)
            .memoryCacheKey(wallpaperThumbCacheKey(thumbnail.uriString))
            // After an edit is reset there is no thumbnail yet: the editor's own pixels stand in
            .placeholderMemoryCacheKey(stampedCacheKey(wallpaperOriginalCacheKey(thumbnail.uriString), stamp))
            .size(imagePx)
            .scale(Scale.FILL)
            .sourceStamp(stamp)
            .build()
    }
}

/** Decodes the first screen of a collection's grid into Coil's memory cache when the collection is tapped. */
@Singleton
class CollectionGridWarmer @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val repository: WallpaperRepository,
    @param:ApplicationScope private val scope: CoroutineScope
) {
    private val inFlight = ConcurrentHashMap<String, Deferred<ImageResult>>()

    fun warm(collectionId: Long) {
        scope.launch {
            val metrics = appContext.resources.displayMetrics
            // Whole cell, padding included, keeps the bitmap at least as large as the tile's request
            val cellPx = metrics.widthPixels / GRID_COLUMNS
            val firstScreen = (metrics.heightPixels + cellPx - 1) / cellPx * GRID_COLUMNS
            val imageLoader = appContext.imageLoader

            repository.getImagesForCollection(collectionId).first()
                .take(firstScreen)
                // Edited tiles are sized to their frame and cached under another key
                .filter { it.editParams == null }
                .forEach { wallpaper ->
                    val key = wallpaperThumbCacheKey(wallpaper.uriString)
                    val job = imageLoader.enqueue(
                        ImageRequest.Builder(appContext)
                            .data(GridThumbnail(wallpaper.fileId, wallpaper.uriString, wallpaper.sourceType, wallpaper.isAvailable))
                            .memoryCacheKey(key)
                            .size(cellPx)
                            .scale(Scale.FILL)
                            .interceptorCoroutineContext(Dispatchers.IO)
                            .apply { extras[WARM_UP] = true }
                            .build()
                    ).job
                    inFlight[key] = job
                    job.invokeOnCompletion { inFlight.remove(key, job) }
                }
        }
    }

    /** Holds a grid request until the warm-up for the same tile lands, so it isn't loaded twice. */
    val interceptor = Interceptor { chain ->
        val request = chain.request
        if (!request.getExtra(WARM_UP)) {
            // join, not await: a canceled warm-up must not cancel the request waiting on it
            request.memoryCacheKey?.let { inFlight[it] }?.join()
        }
        chain.proceed()
    }

    private companion object {
        // Extras stay out of the memory cache key, so a warm-up fills the grid's own entry
        val WARM_UP = Extras.Key(default = false)
    }
}
