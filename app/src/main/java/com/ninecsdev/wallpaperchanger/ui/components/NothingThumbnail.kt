package com.ninecsdev.wallpaperchanger.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ninecsdev.wallpaperchanger.R
import com.ninecsdev.wallpaperchanger.model.WallpaperImage
import com.ninecsdev.wallpaperchanger.ui.theme.NothingWhite
import com.ninecsdev.wallpaperchanger.ui.thumbnails.GRID_COLUMNS
import com.ninecsdev.wallpaperchanger.ui.thumbnails.rememberThumbnailRequest
import com.ninecsdev.wallpaperchanger.ui.thumbnails.wallpaperOriginalCacheKey

/** [content] replaces the plain image for callers that draw the thumbnail themselves. */
@Composable
internal fun NothingThumbnail(
    wallpaper: WallpaperImage?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    cornerRadius: Int = 4,
    content: (@Composable BoxScope.() -> Unit)? = null
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius.dp))
            .background(NothingWhite.copy(alpha = 0.05f))
            .border(1.dp, NothingWhite.copy(alpha = 0.15f), RoundedCornerShape(cornerRadius.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (content != null) {
            content()
        } else if (wallpaper != null) {
            AsyncImage(
                model = rememberThumbnailRequest(wallpaper),
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .unavailableGrayscale(wallpaper.isAvailable),
                contentScale = contentScale
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.icon_preview_placeholder),
                contentDescription = null,
                tint = NothingWhite.copy(alpha = 0.2f)
            )
        }
    }
}

/** Honors the wallpaper's framing: an edited membership renders through [EditableWallpaperImage]. */
@Composable
internal fun WallpaperThumbnail(
    wallpaper: WallpaperImage?,
    modifier: Modifier = Modifier
) {
    if (wallpaper?.editParams == null) {
        NothingThumbnail(wallpaper = wallpaper, modifier = modifier)
        return
    }

    // Drawn as the frame's content, so the edited render is clipped to its corners and keeps its border
    NothingThumbnail(wallpaper = null, modifier = modifier) {
        EditableWallpaperImage(
            wallpaper = wallpaper,
            contentDescription = null,
            modifier = Modifier
                .fillMaxSize()
                .unavailableGrayscale(wallpaper.isAvailable),
            // Past this zoom a grid cell's thumbnail fills the screen: far more than a tile this small can show
            thumbnailZoom = wallpaper.editParams.zoom.coerceAtMost(GRID_COLUMNS.toFloat()),
            // An edit just saved has no thumbnail yet: the editor's own pixels stand in
            placeholderMemoryCacheKey = wallpaperOriginalCacheKey(wallpaper.uriString)
        )
    }
}
