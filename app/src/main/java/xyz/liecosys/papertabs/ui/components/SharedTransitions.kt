// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

val LocalNavVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

const val SHARED_MS = 560
val SharedEasing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

object NoteTransitionKeys {
    var fabNoteId: Long = -1L

    fun cardKey(noteId: Long): String = "note-$noteId"

    fun consume(noteId: Long): String {
        val fromFab = fabNoteId == noteId
        if (fromFab) fabNoteId = -1L
        return if (fromFab) "fab" else cardKey(noteId)
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedContainer(key: Any, cornerRadius: Dp = 20.dp, small: Boolean = false): Modifier {
    val scope = LocalSharedTransitionScope.current ?: return this
    val visibility = LocalNavVisibilityScope.current ?: return this
    val base = this
    return with(scope) {
        base.sharedBounds(
            sharedContentState = rememberSharedContentState(key = key),
            animatedVisibilityScope = visibility,
            enter = if (small) fadeIn(tween(160, delayMillis = 380)) else fadeIn(tween(200)),
            exit = if (small) fadeOut(tween(140)) else fadeOut(tween(260, delayMillis = 120)),
            boundsTransform = BoundsTransform { _, _ ->
                tween<Rect>(durationMillis = SHARED_MS, easing = SharedEasing)
            },
            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                ContentScale.FillWidth,
                Alignment.TopCenter
            ),
            clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(cornerRadius))
        )
    }
}
