// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.delay
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.theme.fadingColor

private const val SINK_MS = 260
private const val CLOSE_MS = 220L
private const val GONE_WITHIN_MS = 500L
private const val HELD = 0.94f
private val OPEN_HEIGHT = 112.dp
private val REACH = 20.dp
private val STAYS = 44.dp

internal class BinItem(val layer: GraphicsLayer) {
    var place: LayoutCoordinates? = null

    fun rect(): Rect? {
        val now = place?.takeIf { it.isAttached } ?: return null
        return now.findRootCoordinates().localBoundingBoxOf(now, clipBounds = false).takeIf { it.width > 0f && it.height > 0f }
    }
}

internal object DragBin {
    var id by mutableStateOf<Any?>(null)
        private set
    var isOffered by mutableStateOf(false)
        private set
    var isOver by mutableStateOf(false)
        private set
    var hold by mutableFloatStateOf(0f)
        internal set
    var sink by mutableFloatStateOf(0f)
        internal set
    var finger by mutableStateOf(Offset.Zero)
        private set
    var falling by mutableStateOf<(() -> Unit)?>(null)
        private set
    var item by mutableStateOf<BinItem?>(null)
    var fellFrom: Rect? = null
        private set
    var bin: LayoutCoordinates? = null
    var mouth: LayoutCoordinates? = null
    internal var reach = 0f
    internal var stays = 0f

    val bounds: Rect? get() = bin?.takeIf { it.isAttached }?.boundsInRoot()?.takeIf { it.height > 0f }

    fun lift(id: Any) {
        if (sink < 1f) falling?.invoke()
        clear()
        this.id = id
        isOffered = true
    }

    fun move(at: Offset): Boolean {
        if (!isOffered || falling != null) return false
        finger = at
        val room = if (isOver) stays else reach
        isOver = bounds?.let { at.y >= it.top - room && at.x in it.left - room..it.right + room } == true
        return isOver
    }

    fun drop(isReleased: Boolean, onBinned: () -> Unit): Boolean {
        if (!isOffered || falling != null) return false
        if (isReleased && isOver) {
            fellFrom = item?.rect()?.let(::held)
            falling = onBinned
            return true
        }
        clear()
        return false
    }

    fun held(rect: Rect): Rect {
        val scale = 1f - (1f - HELD) * hold
        val from = finger + (rect.topLeft - finger) * scale
        return Rect(from, rect.size * scale)
    }

    fun clear() {
        id = null
        item = null
        isOffered = false
        isOver = false
        falling = null
        fellFrom = null
        hold = 0f
        sink = 0f
    }
}

@Composable
internal fun Modifier.binnable(id: Any): Modifier {
    val isMine by remember(id) { derivedStateOf { DragBin.id == id } }
    if (!isMine) return this
    val layer = rememberGraphicsLayer()
    val item = remember(id, layer) { BinItem(layer) }
    DisposableEffect(item) {
        DragBin.item = item
        onDispose { if (DragBin.item === item) DragBin.item = null }
    }
    return onGloballyPositioned { item.place = it }.drawWithContent {
        layer.record { this@drawWithContent.drawContent() }
        if (DragBin.item !== item) drawLayer(layer)
    }
}

@Composable
internal fun DragBinLayer() {
    val feel = rememberFeel()
    val isReduced = rememberReducedMotion()
    val isOver = DragBin.isOver
    val id = DragBin.id
    val falling = DragBin.falling
    val isOpen = isOver && DragBin.sink < 1f
    val density = LocalDensity.current
    SideEffect {
        with(density) {
            DragBin.reach = REACH.toPx()
            DragBin.stays = STAYS.toPx()
        }
    }
    DisposableEffect(Unit) {
        val forget = {
            if (DragBin.sink < 1f) DragBin.falling?.invoke()
            DragBin.clear()
            false
        }
        AppLockSession.addNoteHolder(forget)
        onDispose { AppLockSession.removeNoteHolder(forget) }
    }
    LaunchedEffect(id, isOver) {
        if (id == null) return@LaunchedEffect
        if (isOver) feel(HapticFeedbackType.GestureThresholdActivate)
        animate(
            DragBin.hold,
            if (isOver) 1f else 0f,
            animationSpec = if (isReduced) snap() else PaperMotion.move()
        ) { value, _ -> DragBin.hold = value }
    }
    LaunchedEffect(falling) {
        if (falling == null) return@LaunchedEffect
        animate(
            0f,
            1f,
            animationSpec = if (isReduced) snap() else tween(SINK_MS, easing = FastOutSlowInEasing)
        ) { value, _ -> DragBin.sink = value }
        falling()
        delay(GONE_WITHIN_MS)
        DragBin.clear()
    }
    var isShown by remember { mutableStateOf(false) }
    LaunchedEffect(id == null, falling != null, DragBin.sink >= 1f) {
        if (falling != null && DragBin.sink >= 1f && !isReduced) delay(CLOSE_MS)
        isShown = id != null && (falling == null || DragBin.sink < 1f)
    }
    Box(Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(screenInsets().union(WindowInsets.ime).only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(start = PaperTokens.Space3, end = PaperTokens.Space3, bottom = PaperTokens.Space2)
                .widthIn(max = 488.dp)
                .fillMaxWidth()
                .height(BarHeight)
                .onGloballyPositioned { DragBin.bin = it }
                .wrapContentHeight(Alignment.Bottom, unbounded = true),
            contentAlignment = Alignment.BottomCenter
        ) {
            AnimatedVisibility(
                visible = isShown,
                enter = scaleIn(PaperMotion.move(), 0.4f) + fadeIn(PaperMotion.fade()),
                exit = scaleOut(PaperMotion.move(), 0.4f) + fadeOut(PaperMotion.fade())
            ) {
                OpenBin(isOver, isOpen, isReduced)
            }
        }
        FallingItem()
    }
}

private val BinShape = RoundedCornerShape(28.dp)

@Composable
private fun FallingItem() {
    Canvas(Modifier.fillMaxSize()) {
        val item = DragBin.item ?: return@Canvas
        val sink = DragBin.sink
        if (sink >= 1f) return@Canvas
        val at = DragBin.fellFrom ?: item.rect()?.let(DragBin::held) ?: return@Canvas
        val into = DragBin.mouth?.takeIf { it.isAttached }?.boundsInRoot()?.center ?: DragBin.bounds?.center ?: at.center
        val center = Offset(lerp(at.center.x, into.x, sink), lerp(at.center.y, into.y, sink))
        val scale = at.width / item.layer.size.width.coerceAtLeast(1) * lerp(1f, 0.05f, sink)
        item.layer.alpha = lerp(1f, 0.9f, DragBin.hold) * ((1f - sink) / 0.3f).coerceIn(0f, 1f)
        withTransform({
            translate(center.x - item.layer.size.width * scale / 2f, center.y - item.layer.size.height * scale / 2f)
            scale(scale, scale, Offset.Zero)
        }) { drawLayer(item.layer) }
    }
}

@Composable
private fun OpenBin(isOver: Boolean, isOpen: Boolean, isReduced: Boolean) {
    val height by animateDpAsState(
        if (isOpen) OPEN_HEIGHT else BarHeight,
        if (isReduced) snap() else spring(0.62f, 420f),
        label = "binHeight"
    )
    val grown by animateFloatAsState(if (isOpen) 1.45f else 1f, if (isReduced) snap() else spring(0.5f, 420f), label = "binIcon")
    val fill by fadingColor(if (isOver) PaperPalette.DestroyFill else PaperPalette.AddButtonFill, PaperMotion.fade(), label = "binFill")
    val ink by fadingColor(if (isOver) PaperPalette.DestroyInk else PaperPalette.DeleteIconTint, PaperMotion.fade(), label = "binInk")
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height.coerceAtLeast(BarHeight * 0.8f))
            .shadow(5.dp, BinShape)
            .clip(BinShape)
            .background(fill)
            .paperBorder(1.dp, PaperPalette.AddButtonBorder, BinShape),
        contentAlignment = Alignment.TopCenter
    ) {
        Row(
            modifier = Modifier.height(BarHeight),
            horizontalArrangement = Arrangement.spacedBy(PaperTokens.Space3, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MorphIcon(
                if (isOpen) PaperIcons.MorphTrashOpen else PaperIcons.MorphTrashIdle,
                null,
                tint = ink,
                modifier = Modifier
                    .size(PaperTokens.IconMedium)
                    .onGloballyPositioned { DragBin.mouth = it }
                    .graphicsLayer {
                        scaleX = grown
                        scaleY = grown
                    }
            )
            Text(
                stringResource(if (isOver) R.string.bin_let_go else R.string.bin_drop),
                style = MaterialTheme.typography.labelLarge,
                color = ink,
                maxLines = 1
            )
        }
    }
}
