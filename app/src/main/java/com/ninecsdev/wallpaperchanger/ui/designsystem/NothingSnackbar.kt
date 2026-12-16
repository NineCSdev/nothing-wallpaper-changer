package com.ninecsdev.wallpaperchanger.ui.designsystem

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ninecsdev.wallpaperchanger.ui.theme.CardCornerRadius
import com.ninecsdev.wallpaperchanger.ui.theme.NothingBlack
import com.ninecsdev.wallpaperchanger.ui.theme.NothingRed
import com.ninecsdev.wallpaperchanger.ui.theme.NothingType
import com.ninecsdev.wallpaperchanger.ui.theme.NothingWhite

/** Raised above the default position so it clears the screens' FAB. */
@Composable
fun NothingSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier
) {
    SnackbarHost(
        hostState = hostState,
        modifier = modifier.padding(bottom = 30.dp)
    ) { data ->
        Snackbar(
            modifier = Modifier.padding(horizontal = 12.dp),
            containerColor = NothingWhite,
            contentColor = NothingBlack,
            shape = RoundedCornerShape(CardCornerRadius),
            action = data.visuals.actionLabel?.let { label ->
                {
                    TextButton(
                        onClick = data::performAction,
                        colors = ButtonDefaults.textButtonColors(contentColor = NothingRed)
                    ) {
                        Text(label, style = NothingType.dialogButton)
                    }
                }
            }
        ) {
            Text(
                text = data.visuals.message.uppercase(),
                style = NothingType.overline
            )
        }
    }
}

@Preview(name = "Nothing Snackbar preview", backgroundColor = 0xFF000000)
@Composable
private fun NothingSnackbarPreview() {
    Surface(color = NothingBlack) {
        Snackbar(
            containerColor = NothingWhite,
            contentColor = NothingBlack,
            shape = RoundedCornerShape(CardCornerRadius),
            modifier = Modifier.padding(16.dp)
        ) {
            Text(
                text = "3 ADDED AS REFERENCES • 1 SKIPPED",
                style = NothingType.overline
            )
        }
    }
}
