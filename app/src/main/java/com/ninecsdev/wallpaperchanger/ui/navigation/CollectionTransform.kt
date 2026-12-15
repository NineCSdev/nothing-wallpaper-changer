@file:Suppress("ModifierFactoryExtensionFunction") // Receivers are the transition scopes these modifiers need

package com.ninecsdev.wallpaperchanger.ui.navigation

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionDefaults
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import com.ninecsdev.wallpaperchanger.ui.components.CollectionTileShape

/*
 * Opening a collection grows its tile into the collection's screen, and going back shrinks the
 * screen into the tile. The screen dissolves over the tile while the container is still near tile
 * size; the tile stays opaque underneath until it is covered, so no frame is see-through.
 */

private const val OPEN_MILLIS = 500
private const val BACK_MILLIS = 400
private const val OPEN_FADE_MILLIS = 100
// Longer than the open's: the curve's slow tail spends this long within a few percent of tile size
private const val BACK_FADE_MILLIS = 200
private const val DIM_ALPHA = 0.4f

private val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)

// Shared by both sides: each lays itself out with its own transform, so they must agree
private val ContainerBounds = BoundsTransform { initial, target ->
    tween(if (target.width > initial.width) OPEN_MILLIS else BACK_MILLIS, easing = Emphasized)
}

private fun containerKey(collectionId: Long) = "collection-container-$collectionId"

private val TileAlone = object : SharedTransitionScope.SharedContentConfig {
    override val SharedTransitionScope.SharedContentState.isEnabled: Boolean get() = false
}

@Composable
internal fun SharedTransitionScope.collectionTileModifier(
    collectionId: Long,
    animatedVisibilityScope: AnimatedVisibilityScope,
    collectionScreenShown: Boolean
): Modifier = Modifier.sharedBounds(
    rememberSharedContentState(
        containerKey(collectionId),
        if (collectionScreenShown) SharedTransitionDefaults.SharedContentConfig else TileAlone
    ),
    animatedVisibilityScope,
    enter = fadeIn(snap(delayMillis = BACK_MILLIS - BACK_FADE_MILLIS)),
    exit = fadeOut(snap(delayMillis = OPEN_FADE_MILLIS)),
    boundsTransform = ContainerBounds,
    clipInOverlayDuringTransition = OverlayClip(CollectionTileShape)
)

@Composable
internal fun SharedTransitionScope.collectionScreenModifier(
    collectionId: Long,
    animatedVisibilityScope: AnimatedVisibilityScope
): Modifier = Modifier.sharedBounds(
    rememberSharedContentState(containerKey(collectionId)),
    animatedVisibilityScope,
    enter = fadeIn(tween(OPEN_FADE_MILLIS)),
    exit = fadeOut(tween(BACK_FADE_MILLIS, delayMillis = BACK_MILLIS - BACK_FADE_MILLIS)),
    boundsTransform = ContainerBounds,
    // Near the top, so at tile size the screen shows its first grid rows
    resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.FillWidth, BiasAlignment(0f, -0.6f)),
    zIndexInOverlay = 1f,
    clipInOverlayDuringTransition = OverlayClip(CollectionTileShape)
)

// Both screens' add button sits in the same place, so Collections' stays on top
internal fun SharedTransitionScope.addButtonAboveTransform(): Modifier =
    Modifier.renderInSharedTransitionScopeOverlay(zIndexInOverlay = 2f)

internal fun SharedTransitionScope.addButtonHiddenDuringTransform(): Modifier =
    Modifier.graphicsLayer { alpha = if (isTransitionActive) 0f else 1f }

internal fun SharedTransitionScope.untouchableDuringTransform(): Modifier = Modifier.pointerInput(this) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (isTransitionActive) event.changes.forEach { it.consume() }
        }
    }
}

internal val dimUnderCollection: ExitTransition = fadeOut(tween(OPEN_MILLIS), targetAlpha = DIM_ALPHA)
internal val undimFromCollection: EnterTransition = fadeIn(tween(BACK_MILLIS), initialAlpha = DIM_ALPHA)
