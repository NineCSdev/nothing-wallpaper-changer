package com.ninecsdev.wallpaperchanger.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ninecsdev.wallpaperchanger.R
import com.ninecsdev.wallpaperchanger.data.local.CollectionPreview
import com.ninecsdev.wallpaperchanger.data.local.PreviewFile
import com.ninecsdev.wallpaperchanger.ui.theme.NothingBlack
import com.ninecsdev.wallpaperchanger.ui.theme.NothingGray
import com.ninecsdev.wallpaperchanger.ui.theme.NothingType
import com.ninecsdev.wallpaperchanger.ui.theme.NothingWhite
import com.ninecsdev.wallpaperchanger.ui.theme.WallpaperChangerTheme

data class CollectionPreviewState(
    val previewFiles: List<PreviewFile> = emptyList(),
    val totalCount: Int = 0
)

/** A collection with no images has no entry; call sites read a missing key as [CollectionPreviewState]'s default. */
fun Map<Long, CollectionPreview>.asPreviewStates(): Map<Long, CollectionPreviewState> =
    mapValues { (_, preview) -> CollectionPreviewState(preview.previewFiles, preview.imageCount) }

internal val CollectionTileShape = RoundedCornerShape(16.dp)

/** A marker in a tile's top-end corner. */
data class CollectionBadge(val icon: ImageVector, val description: String)

@Composable
fun CollectionGridItem(
    name: String,
    state: CollectionPreviewState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    isPinned: Boolean = false,
    isActive: Boolean = false,
    badge: CollectionBadge? = null,
    showName: Boolean = true,
    tileModifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onLongClick != null) {
                    Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
                } else {
                    Modifier.clickable { onClick() }
                }
            ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = tileModifier
                .aspectRatio(1f)
                .clip(CollectionTileShape)
                .background(color = NothingGray)
                .then(
                    if (isActive) Modifier.border(2.dp, NothingWhite, CollectionTileShape)
                    else Modifier
                )
        ) {
            GridContent(state.previewFiles, state.totalCount)

            if (isPinned) {
                CornerBadge(
                    icon = ImageVector.vectorResource(R.drawable.icon_pinned),
                    description = stringResource(R.string.cd_pinned_collection),
                    modifier = Modifier.align(Alignment.TopStart)
                )
            }

            // The active marker wins the corner; a picker never badges the collection it marks active
            val endBadge = if (isActive) CollectionBadge(Icons.Default.Check, stringResource(R.string.cd_active_collection)) else badge
            endBadge?.let {
                CornerBadge(it.icon, it.description, Modifier.align(Alignment.TopEnd))
            }
        }

        if (showName) {
            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = name.uppercase(),
                style = NothingType.metaLabel,
                color = NothingWhite.copy(alpha = 0.6f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CornerBadge(icon: ImageVector, description: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .padding(8.dp)
            .size(24.dp)
            .clip(CircleShape)
            .background(NothingWhite),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = NothingBlack,
            modifier = Modifier.size(18.dp),
        )
    }
}

/** The "new collection" slot, sized and labeled like a [CollectionGridItem]. */
@Composable
fun NewCollectionGridItem(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true
) {
    val outlineColor = NothingWhite.copy(alpha = 0.3f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onClick() },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .aspectRatio(1f)
                .drawBehind {
                    val strokeWidth = 2.dp.toPx()
                    val inset = strokeWidth / 2
                    // Zero-length dashes with round caps draw as dots
                    drawRoundRect(
                        color = outlineColor,
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - strokeWidth, size.height - strokeWidth),
                        cornerRadius = CornerRadius(16.dp.toPx() - inset),
                        style = Stroke(
                            width = strokeWidth,
                            cap = StrokeCap.Round,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(0f, 7.dp.toPx()))
                        )
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = null,
                tint = NothingWhite.copy(alpha = 0.5f),
                modifier = Modifier.size(32.dp)
            )
        }

        if (showLabel) {
            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = stringResource(R.string.picker_new_collection),
                style = NothingType.metaLabel,
                color = NothingWhite.copy(alpha = 0.6f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun GridContent(files: List<PreviewFile>, totalCount: Int) {
    val cornerRadius = 16.dp

    Column(modifier = Modifier.fillMaxSize()) {
        Row(modifier = Modifier.weight(1f)) {
            ThumbnailSlot(
                file = files.getOrNull(0),
                shape = RoundedCornerShape(topStart = cornerRadius),
                modifier = Modifier.weight(1f)
            )
            ThumbnailSlot(
                file = files.getOrNull(1),
                shape = RoundedCornerShape(topEnd = cornerRadius),
                modifier = Modifier.weight(1f)
            )
        }
        Row(modifier = Modifier.weight(1f)) {
            ThumbnailSlot(
                file = files.getOrNull(2),
                shape = RoundedCornerShape(bottomStart = cornerRadius),
                modifier = Modifier.weight(1f)
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .aspectRatio(1f)
            ) {
                ThumbnailSlot(
                    file = files.getOrNull(3),
                    shape = RoundedCornerShape(bottomEnd = cornerRadius),
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(
                            radius = if (totalCount > 4) 6.dp else 0.dp,
                            edgeTreatment = BlurredEdgeTreatment(RoundedCornerShape(0.dp))
                        )
                        .clipToBounds()
                )

                if (totalCount > 4) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(bottomEnd = cornerRadius))
                            .background(NothingBlack.copy(alpha = 0.5f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "+${totalCount - 3}",
                            color = NothingWhite,
                            style = NothingType.badgeCaps
                        )
                    }
                }
            }
        }
    }
}



@Preview(name = ">4 wallpapers",showBackground = true, backgroundColor = 0xFF000000)
@Composable
fun CollectionGridItemMoreThan4Preview() {
    WallpaperChangerTheme {
        Box(modifier = Modifier
            .padding(24.dp)
            .width(160.dp)) {
            CollectionGridItem(
                name = "AMOLED",
                state = CollectionPreviewState(previewFiles = emptyList(),totalCount = 12),
                onClick = {}
            )
        }
    }
}

@Preview(name = "4 wallpapers",showBackground = true, backgroundColor = 0xFF000000)
@Composable
fun CollectionGridItemLessOr4Preview() {
    WallpaperChangerTheme {
        Box(modifier = Modifier
            .padding(24.dp)
            .width(160.dp)) {
            CollectionGridItem(
                name = "AMOLED",
                state = CollectionPreviewState(previewFiles = emptyList(),totalCount = 4),
                onClick = {},
                isPinned = true
            )
        }
    }
}

@Preview(name = "New collection",showBackground = true, backgroundColor = 0xFF000000)
@Composable
fun NewCollectionGridItemPreview() {
    WallpaperChangerTheme {
        Box(modifier = Modifier
            .padding(24.dp)
            .width(160.dp)) {
            NewCollectionGridItem(onClick = {})
        }
    }
}
