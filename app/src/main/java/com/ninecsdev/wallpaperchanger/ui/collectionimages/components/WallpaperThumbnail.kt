package com.ninecsdev.wallpaperchanger.ui.collectionimages.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.ninecsdev.wallpaperchanger.R
import com.ninecsdev.wallpaperchanger.model.WallpaperImage
import com.ninecsdev.wallpaperchanger.ui.collectionimages.preview.PREVIEW_FLIGHT_STIFFNESS
import com.ninecsdev.wallpaperchanger.ui.collectionimages.preview.intrinsicAspectRatio
import com.ninecsdev.wallpaperchanger.ui.collectionimages.preview.previewFlightModifier
import com.ninecsdev.wallpaperchanger.ui.components.EditableWallpaperImage
import com.ninecsdev.wallpaperchanger.ui.components.UnavailableBadge
import com.ninecsdev.wallpaperchanger.ui.components.unavailableGrayscale
import com.ninecsdev.wallpaperchanger.ui.theme.NothingBlack
import com.ninecsdev.wallpaperchanger.ui.theme.NothingGray
import com.ninecsdev.wallpaperchanger.ui.theme.NothingWhite
import com.ninecsdev.wallpaperchanger.ui.thumbnails.GRID_CELL_INSET
import com.ninecsdev.wallpaperchanger.ui.thumbnails.GridThumbnail
import com.ninecsdev.wallpaperchanger.ui.thumbnails.LocalSourceStamps
import com.ninecsdev.wallpaperchanger.ui.thumbnails.sourceStamp
import com.ninecsdev.wallpaperchanger.ui.thumbnails.stampedCacheKey
import com.ninecsdev.wallpaperchanger.ui.thumbnails.wallpaperOriginalCacheKey
import com.ninecsdev.wallpaperchanger.ui.thumbnails.wallpaperThumbCacheKey

// Short enough that badges are gone before the flight has traveled, and land rather than drift in on return
private val CellChromeFade = tween<Float>(durationMillis = 120)

/**
 * The cell carries the flight modifier only while the preview opens or closes
 * ([sharesPreviewBounds]), so pager swipes in a settled preview cannot re-match a cell and fire
 * stray flights. On open the modifier is registered a frame before the cell hides
 * ([hiddenForPreview]), since flights need a pre-registered origin.
 */
@Composable
internal fun SharedTransitionScope.WallpaperThumbnail(
    wallpaper: WallpaperImage,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    isFavorite: Boolean,
    sharesPreviewBounds: Boolean,
    hiddenForPreview: Boolean,
    previewHorizontalBias: Float,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onAspectRatioResolved: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        AnimatedVisibility(
            visible = !hiddenForPreview,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            val flightModifier = if (!sharesPreviewBounds) Modifier
            else previewFlightModifier(
                key = wallpaper.id,
                animatedVisibilityScope = this@AnimatedVisibility
            )
            // A close from a crop-rule-framed page departs at that page's alignment and settles centred as it lands
            val horizontalBias by transition.animateFloat(
                transitionSpec = {
                    spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = PREVIEW_FLIGHT_STIFFNESS)
                },
                label = "previewHorizontalBias"
            ) { state -> if (state == EnterExitState.Visible) 0f else previewHorizontalBias }
            val alignment = remember { CropRuleAlignment { horizontalBias } }
            Box(modifier = flightModifier.fillMaxSize()) {
                val imageModifier = Modifier
                    .fillMaxSize()
                    .padding(GRID_CELL_INSET)
                    .clip(RoundedCornerShape(if (isSelectionMode && isSelected) 8.dp else 0.dp))
                    .then(if (sharesPreviewBounds) Modifier else Modifier.background(NothingGray))
                    .unavailableGrayscale(wallpaper.isAvailable)
                // Both branches render a centered crop at any bounds, so the shared-element
                // bounds animation (square cell to overlay rect) is itself the crop-rect morph.
                // A close draws only this end, so the page's own pixels stand in until the
                // thumbnail lands: after an edit there is none yet and the flight would be empty
                val originalKey = wallpaperOriginalCacheKey(wallpaper.uriString)
                if (wallpaper.editParams == null) {
                    val stamp = LocalSourceStamps.current[wallpaper.uriString]
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(GridThumbnail(wallpaper.fileId, wallpaper.uriString, wallpaper.sourceType, wallpaper.isAvailable))
                            .memoryCacheKey(wallpaperThumbCacheKey(wallpaper.uriString))
                            .placeholderMemoryCacheKey(stampedCacheKey(originalKey, stamp))
                            .sourceStamp(stamp)
                            .build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alignment = alignment,
                        onSuccess = { state ->
                            state.intrinsicAspectRatio()?.let(onAspectRatioResolved)
                        },
                        modifier = imageModifier
                    )
                } else {
                    EditableWallpaperImage(
                        wallpaper = wallpaper,
                        contentDescription = null,
                        thumbnailZoom = wallpaper.editParams.zoom,
                        placeholderMemoryCacheKey = originalKey,
                        modifier = imageModifier
                    )
                }
            }
        }

        // Corner chrome, outside the flight so they don't follow the wallpaper to its full-screen state
        AnimatedVisibility(
            visible = !hiddenForPreview && !sharesPreviewBounds,
            enter = fadeIn(CellChromeFade),
            exit = fadeOut(CellChromeFade),
            modifier = Modifier.matchParentSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (wallpaper.editParams != null) {
                    EditedBadge(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                    )
                }

                if (!wallpaper.isAvailable) {
                    UnavailableBadge(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp)
                    )
                }

                if (isFavorite) {
                    FavoriteBadge(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                    )
                }

                if (isSelectionMode && isSelected) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .padding(GRID_CELL_INSET)
                            .border(3.dp, NothingWhite, RoundedCornerShape(5.dp))
                    )

                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(NothingWhite),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = stringResource(R.string.cd_selected),
                            tint = NothingBlack,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }
        }
    }
}
