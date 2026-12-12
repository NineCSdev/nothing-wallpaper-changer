package com.ninecsdev.wallpaperchanger.ui.settings.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ninecsdev.wallpaperchanger.R
import com.ninecsdev.wallpaperchanger.model.WallpaperCollection
import com.ninecsdev.wallpaperchanger.model.enums.CollectionType
import com.ninecsdev.wallpaperchanger.model.resolveDisplayName
import com.ninecsdev.wallpaperchanger.ui.components.CollectionGridItem
import com.ninecsdev.wallpaperchanger.ui.components.CollectionPreviewState
import com.ninecsdev.wallpaperchanger.ui.components.NewCollectionGridItem
import com.ninecsdev.wallpaperchanger.ui.designsystem.SettingsRowHeader
import com.ninecsdev.wallpaperchanger.ui.settings.CollectionTileTarget
import com.ninecsdev.wallpaperchanger.ui.theme.NothingBlack
import com.ninecsdev.wallpaperchanger.ui.theme.WallpaperChangerTheme

private val TileSize = 72.dp

/** The target's name lives in the subtitle: at this size a name under the tile would be cut short. */
@Composable
internal fun CollectionTileRow(
    target: CollectionTileTarget?,
    onPick: () -> Unit
) {
    val tileLabel = stringResource(R.string.tile_collection_label)
    val targetName = target?.collection?.resolveDisplayName(LocalContext.current::getString)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsRowHeader(
            title = stringResource(R.string.settings_collection_tile_title),
            subtitle = if (targetName != null) {
                stringResource(R.string.settings_collection_tile_subtitle, tileLabel, targetName)
            } else {
                stringResource(R.string.settings_collection_tile_subtitle_unset, tileLabel)
            },
            modifier = Modifier.weight(1f),
            infoDialogTitle = stringResource(R.string.settings_collection_tile_dialog_title),
            infoDialogBody = stringResource(R.string.settings_collection_tile_dialog_body, tileLabel)
        )

        Spacer(modifier = Modifier.width(12.dp))

        if (target != null && targetName != null) {
            CollectionGridItem(
                name = targetName,
                state = target.preview,
                onClick = onPick,
                modifier = Modifier.width(TileSize),
                showName = false
            )
        } else {
            NewCollectionGridItem(
                onClick = onPick,
                modifier = Modifier.width(TileSize),
                showLabel = false
            )
        }
    }
}

@Preview
@Composable
private fun CollectionTileRowPreview() {
    WallpaperChangerTheme {
        Column(modifier = Modifier.background(NothingBlack).padding(16.dp)) {
            CollectionTileRow(
                target = CollectionTileTarget(
                    collection = WallpaperCollection(id = 1, name = "Work", type = CollectionType.FOLDER, createdAt = 0L, lastUsedAt = 0L),
                    preview = CollectionPreviewState(totalCount = 48)
                ),
                onPick = {}
            )
            CollectionTileRow(target = null, onPick = {})
        }
    }
}
