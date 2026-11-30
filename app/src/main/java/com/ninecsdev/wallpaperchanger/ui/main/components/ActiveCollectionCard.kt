package com.ninecsdev.wallpaperchanger.ui.main.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.zIndex
import com.ninecsdev.wallpaperchanger.R
import com.ninecsdev.wallpaperchanger.model.WallpaperCollection
import com.ninecsdev.wallpaperchanger.model.WallpaperImage
import com.ninecsdev.wallpaperchanger.model.enums.CollectionType
import com.ninecsdev.wallpaperchanger.model.enums.WallpaperDestination
import com.ninecsdev.wallpaperchanger.model.resolveDisplayName
import com.ninecsdev.wallpaperchanger.ui.components.UnavailableBadge
import com.ninecsdev.wallpaperchanger.ui.components.WallpaperThumbnail
import com.ninecsdev.wallpaperchanger.ui.main.CollectionRow
import com.ninecsdev.wallpaperchanger.ui.theme.NothingBlack
import com.ninecsdev.wallpaperchanger.ui.theme.NothingType
import com.ninecsdev.wallpaperchanger.ui.theme.NothingWhite
import com.ninecsdev.wallpaperchanger.ui.theme.WallpaperChangerTheme
import kotlin.math.roundToInt

private val TileWidth = 81.dp
private val TileHeight = 108.dp

/** How far the strip behind sits below the one in front. */
private val BackStripDrop = 28.dp
private val TileCorner = 4.dp
private val TileShape = RoundedCornerShape(TileCorner)

/** Black rim drawn outside each tile, keeping it apart from the strip behind. The strip's padding makes room for it. */
private val TileOutline = 2.dp
private val StripPadding = 20.dp - TileOutline
private const val BACK_ALPHA = 0.4f

/** Share of the screen width one tile occupies; feeds Coil's decode sizing. */
private const val TILE_DECODE_FRACTION = 0.2f

private const val PLACEHOLDER_TILE_COUNT = 4

private val RowHeight = 48.dp
private val BackRowHeight = 28.dp
private val RowStackBottomGap = 8.dp
private val RowIconSize = 20.dp
private val BackRowIconSize = 16.dp

/**
 * One row per rotation in effect. Two rows are a different collection per screen: both rows and both
 * strips are drawn, one screen in front and the other showing below it.
 */
@Composable
internal fun ActiveCollectionCard(
    rows: List<CollectionRow>,
    onChangeCollection: (WallpaperDestination) -> Unit
) {
    NothingOutlinedCard {
        if (rows.size > 1) {
            SplitContent(rows = rows, onChangeCollection = onChangeCollection)
        } else {
            SingleContent(row = rows.firstOrNull(), onChangeCollection = onChangeCollection)
        }
    }
}

@Composable
private fun SingleContent(
    row: CollectionRow?,
    onChangeCollection: (WallpaperDestination) -> Unit
) {
    val displayName = row?.collection?.resolveDisplayName(LocalContext.current::getString)
        ?: stringResource(R.string.label_select_collection)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(R.drawable.icon_collection_outline),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = NothingWhite
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = displayName.uppercase(),
                style = NothingType.rowTitle,
                color = NothingWhite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        ChangeButton(
            label = if (row != null) R.string.action_change else R.string.action_select,
            onClick = { onChangeCollection(row?.target ?: WallpaperDestination.BOTH) }
        )
    }

    NothingCardDivider()

    Box(modifier = Modifier.padding(StripPadding)) {
        ImageStrip(collectionId = row?.collection?.id, images = row?.images.orEmpty())
    }
}

@Composable
private fun SplitContent(
    rows: List<CollectionRow>,
    onChangeCollection: (WallpaperDestination) -> Unit
) {
    var frontTarget by rememberSaveable { mutableStateOf(WallpaperDestination.LOCK) }
    val context = LocalContext.current

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = RowStackBottomGap)
            .height(RowHeight + BackRowHeight)
    ) {
        rows.forEach { row ->
            ScreenRow(
                icon = row.target.icon,
                label = stringResource(row.target.labelRes),
                name = row.collection.resolveDisplayName(context::getString).uppercase(),
                isFront = row.target == frontTarget,
                onSelect = { frontTarget = row.target },
                onChange = { onChangeCollection(row.target) }
            )
        }
    }

    NothingCardDivider()

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(StripPadding)
            .height(TileHeight + TileOutline * 2 + BackStripDrop)
    ) {
        rows.forEach { row ->
            StripLayer(
                row = row,
                isFront = row.target == frontTarget,
                onBringForward = { frontTarget = row.target }
            )
        }
    }
}

/** A strip that is in front scrolls. Behind, it drops below the other one, dims, and takes a single tap that brings it forward. */
@Composable
private fun StripLayer(
    row: CollectionRow,
    isFront: Boolean,
    onBringForward: () -> Unit
) {
    val front by animateFloatAsState(targetValue = if (isFront) 1f else 0f, label = "stripFront")

    Box(
        modifier = Modifier
            .zIndex(front)
            .offset { IntOffset(0, ((1f - front) * BackStripDrop.toPx()).roundToInt()) }
            .fillMaxWidth()
            .graphicsLayer { alpha = BACK_ALPHA + (1f - BACK_ALPHA) * front }
    ) {
        ImageStrip(collectionId = row.collection.id, images = row.images, scrollable = isFront)

        if (!isFront) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clickable(
                        onClickLabel = stringResource(R.string.cd_bring_strip_forward),
                        onClick = onBringForward
                    )
            )
        }
    }
}

/**
 * A screen and the collection it rotates. Behind, it sits below the other row, shrunk and dimmed like a
 * back strip; its name brings it forward and its change button still works.
 */
@Composable
private fun ScreenRow(
    icon: ImageVector,
    label: String,
    name: String,
    isFront: Boolean,
    onSelect: () -> Unit,
    onChange: () -> Unit
) {
    val front by animateFloatAsState(targetValue = if (isFront) 1f else 0f, label = "rowFront")

    Row(
        modifier = Modifier
            .zIndex(front)
            .offset { IntOffset(0, ((1f - front) * RowHeight.toPx()).roundToInt()) }
            .fillMaxWidth()
            .height(lerp(BackRowHeight, RowHeight, front))
            .graphicsLayer { alpha = BACK_ALPHA + (1f - BACK_ALPHA) * front }
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clickable(enabled = !isFront, onClick = onSelect),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(lerp(BackRowIconSize, RowIconSize, front)),
                tint = NothingWhite
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = name,
                style = if (isFront) NothingType.rowTitle else NothingType.metaLabel,
                color = NothingWhite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        ChangeButton(label = R.string.action_change, onClick = onChange)
    }
}

@Composable
private fun ChangeButton(label: Int, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        colors = ButtonDefaults.textButtonColors(contentColor = NothingWhite),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
    ) {
        Text(text = stringResource(label), style = NothingType.actionEmphasis)
    }
}

@Composable
private fun ImageStrip(
    collectionId: Long?,
    images: List<WallpaperImage>,
    scrollable: Boolean = true
) {
    val listState = remember(collectionId) { LazyListState() }

    LazyRow(
        state = listState,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(TileOutline),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        userScrollEnabled = scrollable
    ) {
        if (images.isEmpty()) {
            items(PLACEHOLDER_TILE_COUNT) { PlaceholderTile() }
        } else {
            items(images, key = { it.id }) { image ->
                WallpaperTile(image = image)
            }
        }
    }
}

private val WallpaperDestination.labelRes: Int
    get() = if (this == WallpaperDestination.HOME) R.string.settings_destination_home else R.string.settings_destination_lock

private val WallpaperDestination.icon: ImageVector
    get() = if (this == WallpaperDestination.HOME) Icons.Outlined.Home else Icons.Outlined.Lock

/** Opaque behind the tile and [TileOutline] past its edges, so the strip behind shows around a tile but never through it. */
private fun Modifier.tileBacking() = drawBehind {
    val rim = TileOutline.toPx()
    drawRoundRect(
        color = NothingBlack,
        topLeft = Offset(-rim, -rim),
        size = Size(size.width + rim * 2, size.height + rim * 2),
        cornerRadius = CornerRadius(TileCorner.toPx() + rim)
    )
}

@Composable
private fun WallpaperTile(image: WallpaperImage) {
    Box(modifier = Modifier.size(width = TileWidth, height = TileHeight).tileBacking()) {
        WallpaperThumbnail(
            wallpaper = image,
            modifier = Modifier.fillMaxSize(),
            decodeFraction = TILE_DECODE_FRACTION
        )

        // The only badge the card carries: an unreadable source renders as a blank tile, so
        // nothing else here says why. An edit is visible in the framing, and a favourite is
        // not actionable from this card.
        if (!image.isAvailable) {
            UnavailableBadge(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
            )
        }
    }
}

@Composable
private fun PlaceholderTile() {
    Box(
        modifier = Modifier
            .size(width = TileWidth, height = TileHeight)
            .tileBacking()
            .clip(TileShape)
            .background(NothingWhite.copy(alpha = 0.05f))
            .border(1.dp, NothingWhite.copy(alpha = 0.05f), TileShape)
    )
}

private fun previewRow(name: String, target: WallpaperDestination, id: Long) = CollectionRow(
    target = target,
    collection = WallpaperCollection(id = id, name = name, type = CollectionType.FOLDER, createdAt = 0L, lastUsedAt = 0L),
    images = List(8) { WallpaperImage(id = id * 100 + it, collectionId = id, uriString = "") }
)

@Preview(name = "Selection: one collection", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun PreviewSelectionCardSingle() {
    WallpaperChangerTheme {
        Box(Modifier.padding(16.dp)) {
            ActiveCollectionCard(
                rows = listOf(previewRow("Amoled Collection", WallpaperDestination.BOTH, 1L)),
                onChangeCollection = {}
            )
        }
    }
}

@Preview(name = "Selection: one per screen", showBackground = true, locale= "es",backgroundColor = 0xFF000000)
@Composable
private fun PreviewSelectionCardSplit() {
    WallpaperChangerTheme {
        Box(Modifier.padding(16.dp)) {
            ActiveCollectionCard(
                rows = listOf(
                    previewRow("Amoled Collection", WallpaperDestination.LOCK, 1L),
                    previewRow("Nature", WallpaperDestination.HOME, 2L)
                ),
                onChangeCollection = {}
            )
        }
    }
}
