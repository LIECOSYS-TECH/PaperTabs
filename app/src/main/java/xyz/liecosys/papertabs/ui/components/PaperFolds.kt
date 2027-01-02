// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import kotlin.math.min
import kotlin.math.pow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import xyz.liecosys.papertabs.ui.security.AppLockSession

private const val FOLD_MS = 300
private const val APART_MS = 20L
private const val MOST_AT_ONCE = 6

private const val MESSAGE_WITHIN_MS = 1_000L
internal const val SAVE_FAILED = "board-save-failed"

private fun frontMessage() = PaperSonarController.toasts.value.firstOrNull { !it.leaving }?.let { it.uid to it.version }

internal class CardShot(private val context: GraphicsContext) {
    val layer = context.createGraphicsLayer()
    val home = context.createGraphicsLayer()
    var place: LayoutCoordinates? = null
    var isFlying = false

    fun release() {
        context.releaseGraphicsLayer(home)
        context.releaseGraphicsLayer(layer)
    }
}

internal class Fold(val shot: CardShot, val from: Rect, val wait: Long, val before: Pair<Long, Int>?)

object PaperFolds {
    private val shots = HashMap<Long, CardShot>()
    internal var folds by mutableStateOf(emptyList<Fold>())
        private set
    var message by mutableStateOf<Rect?>(null)
        internal set

    internal fun add(id: Long, shot: CardShot) {
        shots[id] = shot
    }

    internal fun drop(id: Long, shot: CardShot) {
        if (shots[id] === shot) shots.remove(id)
        if (!shot.isFlying) shot.release()
    }

    fun fold(noteIds: Collection<Long>) {
        if (message == null) return
        val seen = noteIds.mapNotNull { id ->
            val shot = shots[id]?.takeIf { !it.isFlying } ?: return@mapNotNull null
            val place = shot.place?.takeIf { it.isAttached } ?: return@mapNotNull null
            Triple(id, shot, Rect(place.positionInRoot(), place.size.toSize()))
        }
        val before = frontMessage()
        folds = folds + seen.sortedBy { -it.third.top }.take(MOST_AT_ONCE).mapIndexed { index, (id, shot, rect) ->
            shot.isFlying = true
            shot.home.alpha = 0f
            shots.remove(id)
            Fold(shot, rect, index * APART_MS, before)
        }
    }

    internal fun end(fold: Fold) {
        if (fold !in folds) return
        folds = folds - fold
        fold.shot.release()
    }

    fun clear() {
        val old = folds
        folds = emptyList()
        old.forEach { it.shot.release() }
    }
}

@Composable
fun Modifier.foldable(id: Long, isReady: Boolean = true): Modifier {
    if (!isReady) return this
    val context = LocalGraphicsContext.current
    val shot = remember(id, context) { CardShot(context) }
    DisposableEffect(shot) {
        PaperFolds.add(id, shot)
        onDispose { PaperFolds.drop(id, shot) }
    }
    return onGloballyPositioned { shot.place = it }.drawWithContent {
        if (shot.isFlying) return@drawWithContent
        shot.layer.record { this@drawWithContent.drawContent() }
        shot.home.record { drawLayer(shot.layer) }
        drawLayer(shot.home)
    }
}

@Composable
internal fun FoldingCards(modifier: Modifier = Modifier) {
    val isReduced = rememberReducedMotion()
    DisposableEffect(Unit) {
        val forget = {
            PaperFolds.clear()
            false
        }
        AppLockSession.addNoteHolder(forget)
        onDispose {
            AppLockSession.removeNoteHolder(forget)
            PaperFolds.clear()
        }
    }
    PaperFolds.folds.forEach { fold ->
        key(fold) {
            val way = remember { Animatable(0f) }
            LaunchedEffect(Unit) {
                val said = withTimeoutOrNull(MESSAGE_WITHIN_MS) {
                    PaperSonarController.toasts.first { frontMessage() != null && frontMessage() != fold.before }.first()
                }
                if (!isReduced && said != null && said.source != SAVE_FAILED) {
                    delay(fold.wait)
                    way.animateTo(1f, tween(FOLD_MS, easing = FastOutSlowInEasing))
                }
                PaperFolds.end(fold)
            }
            Canvas(modifier.fillMaxSize()) {
                val to = PaperFolds.message ?: return@Canvas
                val part = way.value
                val scale = scaleAt(part, fold.from.size, to.size)
                val center = arc(fold.from.center, to.center, part)
                fold.shot.layer.alpha = ((1f - part) / 0.35f).coerceIn(0f, 1f)
                withTransform({
                    translate(center.x - fold.from.width * scale / 2f, center.y - fold.from.height * scale / 2f)
                    scale(scale, scale, Offset.Zero)
                }) { drawLayer(fold.shot.layer) }
            }
        }
    }
}

private fun scaleAt(part: Float, card: Size, message: Size): Float =
    lerp(1f, min(message.width / card.width, message.height / card.height).coerceAtMost(1f), part)

internal fun arc(from: Offset, to: Offset, part: Float) =
    Offset(lerp(from.x, to.x, part.pow(0.75f)), lerp(from.y, to.y, part.pow(1.25f)))

@Composable
fun Modifier.unfolding(isBack: Boolean): Modifier {
    val way = remember { Animatable(if (isBack) 0f else 1f) }
    LaunchedEffect(isBack) {
        if (isBack) {
            way.snapTo(0f)
            way.animateTo(1f, tween(FOLD_MS, easing = FastOutSlowInEasing))
        }
    }
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    return onGloballyPositioned { place[0] = it }.graphicsLayer {
        val part = way.value
        if (part >= 1f) return@graphicsLayer
        val from = PaperFolds.message
        val home = place[0]?.takeIf { it.isAttached }
        if (from == null || home == null) {
            alpha = 0f
            return@graphicsLayer
        }
        val middle = home.positionInRoot() + Offset(size.width / 2f, size.height / 2f)
        val now = arc(middle, from.center, 1f - part)
        val scale = scaleAt(1f - part, size, from.size)
        translationX = now.x - middle.x
        translationY = now.y - middle.y
        scaleX = scale
        scaleY = scale
        alpha = (part / 0.35f).coerceIn(0f, 1f)
    }
}
