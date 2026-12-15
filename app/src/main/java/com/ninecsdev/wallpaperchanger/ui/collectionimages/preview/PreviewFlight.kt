package com.ninecsdev.wallpaperchanger.ui.collectionimages.preview

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import coil3.compose.AsyncImagePainter
import com.ninecsdev.wallpaperchanger.model.WallpaperImage
import kotlinx.coroutines.flow.first

internal const val PREVIEW_FLIGHT_STIFFNESS = 1000f // how fast the flight plays

// The library default is near-instant on device; no-bounce keeps the landing clean
private val PreviewFlightBoundsTransform = BoundsTransform { _, _ ->
    spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = PREVIEW_FLIGHT_STIFFNESS,
        visibilityThreshold = Rect.VisibilityThreshold
    )
}

/**
 * The preview's open and close, shared by its two ends: the grid cell and the overlay.
 *
 * An open runs [open] -> fly -> [isSettled]. A close runs [close] -> fly back -> [hasLanded], and only
 * then does the ViewModel forget the wallpaper ([rememberPreviewFlight]'s `onLanded`): clearing it at
 * [close] would take away the cell the image flies back to.
 */
@Stable
internal class PreviewFlight(
    val sharedScope: SharedTransitionScope,
    initialPage: Int?,
    framedByRuleState: MutableState<Boolean>
) {
    /** Drives the overlay's `AnimatedVisibility`. */
    val visibility = MutableTransitionState(initialPage != null)

    /** Pinned at open, so page swipes never yank the pager back to the tapped page. */
    var startPage by mutableIntStateOf(initialPage ?: 0)
        private set

    var framedByRule by framedByRuleState
        private set

    /** By wallpaper id. Stops a page falling back to fullscreen framing until its full-res image decodes. */
    val aspectRatios = mutableStateMapOf<Long, Float>()

    val isOpen: Boolean get() = visibility.targetState

    /** Open with nothing left moving */
    val isSettled: Boolean
        get() = visibility.currentState && visibility.targetState && !sharedScope.isTransitionActive

    /** Closed with nothing left moving */
    val hasLanded: Boolean
        get() = visibility.isIdle && !visibility.currentState && !sharedScope.isTransitionActive

    fun open(page: Int) {
        startPage = page
        framedByRule = false
        visibility.targetState = true
    }

    fun close() { visibility.targetState = false }

    fun toggleFramedByRule() { framedByRule = !framedByRule }

    /** From a grid thumbnail, whose ratio can be a rounding pixel off, so it never replaces a known one. */
    fun seedAspectRatio(wallpaperId: Long, ratio: Float) {
        if (wallpaperId !in aspectRatios) aspectRatios[wallpaperId] = ratio
    }

    suspend fun awaitSettled() {
        snapshotFlow { isSettled }.first { it }
    }
}

/** Opens and closes the flight as [previewed] appears and clears. */
@Composable
internal fun rememberPreviewFlight(
    sharedScope: SharedTransitionScope,
    previewed: WallpaperImage?,
    wallpapers: List<WallpaperImage>,
    onLanded: () -> Unit
): PreviewFlight {
    fun pageOf(wallpaper: WallpaperImage) = wallpapers.indexOfFirst { it.id == wallpaper.id }.coerceAtLeast(0)

    val framedByRule = rememberSaveable { mutableStateOf(false) }
    val flight = remember(sharedScope) { PreviewFlight(sharedScope, previewed?.let(::pageOf), framedByRule) }
    val currentPreviewed by rememberUpdatedState(previewed)
    val currentOnLanded by rememberUpdatedState(onLanded)

    LaunchedEffect(previewed?.id) {
        if (previewed == null) {
            // Also the previewed wallpaper vanishing, e.g. deleted by a sync: a plain fade, with no cell to fly to
            flight.close()
        } else if (!flight.isOpen) {
            flight.open(pageOf(previewed))
        }
    }

    LaunchedEffect(flight) {
        snapshotFlow { flight.hasLanded }.collect { landed ->
            if (landed && currentPreviewed != null) currentOnLanded()
        }
    }

    return flight
}

/** The grid cell and the overlay page must use the same [key] for the shared-element flight to run. */
@Suppress("ModifierFactoryExtensionFunction") // Receiver is SharedTransitionScope, not Modifier, intentional.
@Composable
internal fun SharedTransitionScope.previewFlightModifier(
    key: Any,
    animatedVisibilityScope: AnimatedVisibilityScope
): Modifier = Modifier.sharedElement(
    rememberSharedContentState(key = key),
    animatedVisibilityScope = animatedVisibilityScope,
    boundsTransform = PreviewFlightBoundsTransform
)

internal fun AsyncImagePainter.State.Success.intrinsicAspectRatio(): Float? {
    val size = painter.intrinsicSize
    return if (size.width > 0f && size.height > 0f) size.width / size.height else null
}
