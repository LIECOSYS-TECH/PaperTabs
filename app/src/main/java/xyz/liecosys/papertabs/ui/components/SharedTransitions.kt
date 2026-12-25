// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
@file:OptIn(ExperimentalSharedTransitionApi::class)

package xyz.liecosys.papertabs.ui.components

import android.view.RoundedCorner
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import kotlin.math.roundToInt

val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

val LocalNavVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

private const val OPEN = 200f
private const val BACK = 300f
private val PageRise = 24.dp
private val AtRest: State<Float> = mutableFloatStateOf(1f)

private fun bounds(stiffness: Float) = spring(0.9f, stiffness, Rect.VisibilityThreshold)

private val PaperBounds = BoundsTransform { from, to -> if (to.width >= from.width) bounds(OPEN) else bounds(BACK) }

private val NoPlace = object : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = Outline.Rectangle(Rect.Zero)
}

object NoteTransitionKeys {
    var fabNoteId: Long = -1L

    fun cardKey(noteId: Long): String = "note-$noteId"

    fun consume(noteId: Long): String {
        val fromFab = fabNoteId == noteId
        if (fromFab) fabNoteId = -1L
        return if (fromFab) "fab" else cardKey(noteId)
    }
}

class PageSource(val color: Color, val corner: Dp, val top: Dp = 0.dp, val tilt: Float = 0f)

@Composable
private fun presence(visibility: AnimatedVisibilityScope, isPage: Boolean): State<Float> = visibility.transition.animateFloat(
    transitionSpec = {
        val opens = (targetState == EnterExitState.Visible) == isPage
        val spec: FiniteAnimationSpec<Float> = spring(0.9f, if (opens) OPEN else BACK, 0.001f)
        spec
    },
    label = "presence"
) { if (it == EnterExitState.Visible) 1f else 0f }

@Composable
fun SharedPage(key: Any, color: Color, source: PageSource, content: @Composable () -> Unit) {
    val scope = LocalSharedTransitionScope.current
    val visibility = LocalNavVisibilityScope.current
    if (scope == null || visibility == null) {
        Box(Modifier.fillMaxSize().drawBehind { drawRect(color) }) { content() }
        return
    }
    val shared = with(scope) { rememberSharedContentState(key) }
    val open = presence(visibility, isPage = true)
    val isLeaving = visibility.transition.targetState != EnterExitState.Visible
    val screenCorner = rememberScreenCorner()
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                if (!shared.isMatchFound) {
                    alpha = open.value.coerceIn(0f, 1f)
                    translationY = PageRise.toPx() * (1f - open.value)
                } else if (isLeaving) {
                    shape = NoPlace
                    clip = true
                }
            }
    ) {
        Box(
            with(scope) {
                Modifier
                    .fillMaxSize()
                    .sharedBounds(
                        sharedContentState = shared,
                        animatedVisibilityScope = visibility,
                        enter = EnterTransition.None,
                        exit = ExitTransition.None,
                        boundsTransform = PaperBounds,
                        resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
                        clipInOverlayDuringTransition = NoClip
                    )
            }
                .insetTop { source.top.toPx() * (1f - open.value) }
                .graphicsLayer {
                    val p = open.value.coerceIn(0f, 1f)
                    if (p < 1f) {
                        val far = 1f - p
                        rotationZ = source.tilt * far
                        shape = RoundedCornerShape(source.corner.toPx() * far + screenCorner * p)
                        clip = true
                        shadowElevation = 3.dp.toPx() * far
                    }
                }
                .drawBehind { drawRect(lerp(source.color, color, open.value.coerceIn(0f, 1f))) }
                .keepItsLayout()
                .graphicsLayer { alpha = if (shared.isMatchFound) ((open.value - 0.2f) / 0.45f).coerceIn(0f, 1f) else 1f }
        ) { content() }
    }
}

@Composable
fun Modifier.sharedSource(key: Any): Modifier {
    val scope = LocalSharedTransitionScope.current ?: return this
    val visibility = LocalNavVisibilityScope.current ?: return this
    val base = this
    return with(scope) {
        base.sharedBounds(
            sharedContentState = rememberSharedContentState(key),
            animatedVisibilityScope = visibility,
            enter = fadeIn(tween(100, delayMillis = 200)),
            exit = fadeOut(tween(90)),
            boundsTransform = PaperBounds,
            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.FillWidth, Alignment.TopCenter),
            zIndexInOverlay = 0.5f,
            clipInOverlayDuringTransition = NoClip
        )
    }
}

class SharedCard internal constructor(val modifier: Modifier, val rest: State<Float>)

@Composable
fun sharedCard(key: Any): SharedCard {
    val scope = LocalSharedTransitionScope.current ?: return SharedCard(Modifier, AtRest)
    val visibility = LocalNavVisibilityScope.current ?: return SharedCard(Modifier, AtRest)
    val rest = presence(visibility, isPage = false)
    val modifier = with(scope) {
        Modifier.sharedBounds(
            sharedContentState = rememberSharedContentState(key),
            animatedVisibilityScope = visibility,
            enter = fadeIn(tween(130, delayMillis = 60)),
            exit = fadeOut(tween(110)),
            boundsTransform = PaperBounds,
            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
            zIndexInOverlay = 0.5f,
            clipInOverlayDuringTransition = NoClip
        )
    }
    return SharedCard(modifier, rest)
}

@Composable
fun Modifier.aboveSharedPages(slides: Boolean = false): Modifier {
    val scope = LocalSharedTransitionScope.current ?: return this
    val visibility = LocalNavVisibilityScope.current ?: return this
    val base = this
    val enter = fadeIn(tween(140, delayMillis = 60))
    val exit = fadeOut(tween(90))
    return with(scope) {
        with(visibility) {
            base
                .renderInSharedTransitionScopeOverlay(zIndexInOverlay = 1f)
                .animateEnterExit(
                    enter = if (slides) enter + slideInVertically(tween(200)) { it / 3 } else enter,
                    exit = if (slides) exit + slideOutVertically(tween(160)) { it / 3 } else exit
                )
        }
    }
}

@Composable
private fun rememberScreenCorner(): Float {
    val view = LocalView.current
    return remember(view) {
        view.rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius?.toFloat() ?: 0f
    }
}

private object NoClip : SharedTransitionScope.OverlayClip {
    override fun getClipPath(
        sharedContentState: SharedTransitionScope.SharedContentState,
        bounds: Rect,
        layoutDirection: LayoutDirection,
        density: Density
    ) = null
}

private fun Modifier.insetTop(inset: Density.() -> Float): Modifier = layout { measurable, constraints ->
    val top = if (isLookingAhead) 0 else inset().roundToInt().coerceAtLeast(0)
    val placeable = measurable.measure(constraints.offset(vertical = -top))
    layout(placeable.width, placeable.height + top) { placeable.place(0, top) }
}

private class OwnLayout {
    var constraints: Constraints? = null
}

@Composable
fun Modifier.keepItsLayout(): Modifier {
    val own = remember { OwnLayout() }
    return layout { measurable, constraints ->
        if (isLookingAhead) own.constraints = constraints
        val final = own.constraints ?: constraints
        val placeable = measurable.measure(final)
        val scale = if (constraints.hasBoundedWidth && final.hasBoundedWidth && final.maxWidth > 0) {
            constraints.maxWidth / final.maxWidth.toFloat()
        } else {
            1f
        }
        layout(constraints.constrainWidth(placeable.width), constraints.constrainHeight(placeable.height)) {
            if (scale == 1f) {
                placeable.place(0, 0)
            } else {
                placeable.placeWithLayer(0, 0) {
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(0f, 0f)
                }
            }
        }
    }
}
