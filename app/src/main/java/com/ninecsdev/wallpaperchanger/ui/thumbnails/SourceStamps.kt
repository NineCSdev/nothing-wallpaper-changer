package com.ninecsdev.wallpaperchanger.ui.thumbnails

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import coil3.Extras
import coil3.getExtra
import coil3.intercept.Interceptor
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import com.ninecsdev.wallpaperchanger.data.source.SourceChanges
import com.ninecsdev.wallpaperchanger.model.WallpaperImage
import com.ninecsdev.wallpaperchanger.model.enums.SourceType

/** [SourceChanges.stamps]: by uri, a token for each file rewritten since it was first shown. */
internal val LocalSourceStamps = compositionLocalOf<Map<String, String>> { emptyMap() }

private const val STAMP_EXTRA = "source-stamp"
private val SOURCE_TYPE = Extras.Key<SourceType?>(default = null)

/**
 * Makes the request a new one when the file is rewritten, which is what restarts an image already on screen.
 * Keying the cache does not depend on it: [sourceStampInterceptor] stamps every request for a wallpaper's pixels.
 */
internal fun ImageRequest.Builder.sourceStamp(stamp: String?) = memoryCacheKeyExtra(STAMP_EXTRA, stamp)

/** The key a stamped request is cached under, for a placeholder lookup, which runs before any interceptor. */
internal fun stampedCacheKey(key: String, stamp: String?) =
    MemoryCache.Key(key, if (stamp == null) emptyMap() else mapOf(STAMP_EXTRA to stamp))

/** The key every [original] request caches under, so a grid tile can borrow those pixels as its placeholder. */
internal fun wallpaperOriginalCacheKey(uri: String) = "wallpaper-original-$uri"

/** Loads the wallpaper's own file, not its grid thumbnail. */
internal fun ImageRequest.Builder.original(wallpaper: WallpaperImage, stamp: String?) = apply {
    data(wallpaper.uriString)
    memoryCacheKey(wallpaperOriginalCacheKey(wallpaper.uriString))
    extras[SOURCE_TYPE] = wallpaper.sourceType
    sourceStamp(stamp)
}

/** A plain [original] request, kept across recompositions until the file is rewritten. */
@Composable
internal fun rememberOriginalRequest(wallpaper: WallpaperImage): ImageRequest {
    val context = LocalContext.current
    val stamp = LocalSourceStamps.current[wallpaper.uriString]
    return remember(context, wallpaper.uriString, wallpaper.sourceType, stamp) {
        ImageRequest.Builder(context).original(wallpaper, stamp).build()
    }
}

/**
 * Moves every request for a wallpaper's pixels off the decodes cached before its file was rewritten, and keeps
 * the file watched: an original from its first request, a grid thumbnail from where it is made.
 */
internal fun sourceStampInterceptor(sourceChanges: SourceChanges) = Interceptor { chain ->
    val request = chain.request
    val uri = when (val data = request.data) {
        is GridThumbnail -> data.uriString.also { sourceChanges.touch(it) }
        is String -> request.getExtra(SOURCE_TYPE)?.let { sourceType -> data.also { sourceChanges.track(it, sourceType) } }
        else -> null
    }
    val stamp = uri?.let { sourceChanges.stamps.value[it] }
    if (stamp == null || request.memoryCacheKeyExtras[STAMP_EXTRA] == stamp) {
        chain.proceed()
    } else {
        chain.withRequest(request.newBuilder().sourceStamp(stamp).build()).proceed()
    }
}
