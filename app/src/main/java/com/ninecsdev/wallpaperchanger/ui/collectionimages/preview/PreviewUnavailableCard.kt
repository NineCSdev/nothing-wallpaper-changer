package com.ninecsdev.wallpaperchanger.ui.collectionimages.preview

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ninecsdev.wallpaperchanger.R
import com.ninecsdev.wallpaperchanger.ui.components.UnavailableBadge
import com.ninecsdev.wallpaperchanger.ui.designsystem.safeClick
import com.ninecsdev.wallpaperchanger.ui.theme.CardCornerRadius
import com.ninecsdev.wallpaperchanger.ui.theme.NothingBlack
import com.ninecsdev.wallpaperchanger.ui.theme.NothingType
import com.ninecsdev.wallpaperchanger.ui.theme.NothingWhite
import com.ninecsdev.wallpaperchanger.ui.theme.SmallCornerRadius
import com.ninecsdev.wallpaperchanger.ui.theme.WallpaperChangerTheme

/** Not part of the chrome: it stays while the bars hide, so the state can be fixed but not dismissed. */
@Composable
internal fun PreviewUnavailableCard(onRelink: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier
            .padding(horizontal = 32.dp)
            .widthIn(max = 320.dp),
        shape = RoundedCornerShape(CardCornerRadius),
        colors = CardDefaults.cardColors(containerColor = NothingBlack.copy(alpha = 0.85f)),
        border = BorderStroke(1.dp, NothingWhite.copy(alpha = 0.2f))
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            UnavailableBadge(size = 20)

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = stringResource(R.string.relink_dialog_title),
                style = NothingType.titleCaps,
                color = NothingWhite
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = stringResource(R.string.relink_dialog_message),
                style = MaterialTheme.typography.bodySmall,
                color = NothingWhite,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(20.dp))

            Button(
                onClick = safeClick(onRelink),
                shape = RoundedCornerShape(SmallCornerRadius),
                colors = ButtonDefaults.buttonColors(
                    containerColor = NothingWhite,
                    contentColor = NothingBlack
                )
            ) {
                Text(stringResource(R.string.relink_dialog_confirm), style = NothingType.badgeCaps)
            }
        }
    }
}

@Preview(name = "Preview unavailable card", backgroundColor = 0xFF444444, showBackground = true)
@Composable
private fun PreviewUnavailableCardPreview() {
    WallpaperChangerTheme {
        Box(modifier = Modifier.padding(vertical = 32.dp)) {
            PreviewUnavailableCard(onRelink = {})
        }
    }
}
