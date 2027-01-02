// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

internal const val PALE = 0.38f

@Composable
fun BoxScope.PaperMenu(
    isOpen: Boolean,
    title: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    hasPages: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    NewUnderTheFinger(isOpen)
    BackHandler(enabled = isOpen, onBack = onBack ?: onClose)
    if (isOpen) Box(Modifier.matchParentSize().pointerInput(onClose) { detectTapGestures { onClose() } })
    val growth = remember { Growth().apply { isShown = isOpen } }
    val panel = remember { TapSource() }
    var isPresent by remember { mutableStateOf(isOpen) }
    val reduced = rememberReducedMotion()
    LaunchedEffect(isOpen) {
        if (isOpen) {
            if (growth.isShown) {
                growth.share.animateTo(1f, PaperMotion.move())
                return@LaunchedEffect
            }
            panel.home = LastTap.take()?.source
            isPresent = true
            while (panel.place?.isAttached != true) withFrameNanos { }
            val place = panel.place ?: return@LaunchedEffect
            panel.home?.panel = growth
            growth.open(if (reduced) null else panel.home?.boundsIn(place), PaperMotion.menu())
        } else if (isPresent) {
            val heir = panel.heir
            val place = panel.place?.takeIf { it.isAttached }
            val end = place?.let { panel.home?.boundsIn(it) }
            when {
                heir != null -> withTimeoutOrNull(300) { snapshotFlow { heir.isShown && heir.cover >= 1f }.first { it } }
                end != null && !reduced -> growth.fold(end, PaperMotion.menuBack())
            }
            growth.isShown = false
            panel.home?.panel = null
            panel.heir = null
            isPresent = false
        }
    }
    DisposableEffect(growth) { onDispose { panel.home?.let { if (it.panel === growth) it.panel = null } } }
    if (!isPresent) return
    Box(modifier = modifier) {
        Column(
            modifier = Modifier
                .padding(PaperTokens.Space2)
                .then(if (hasPages) Modifier.width(280.dp) else Modifier.widthIn(min = 200.dp, max = 280.dp).width(IntrinsicSize.Max))
                .heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.75f).dp)
                .onPlaced { panel.place = it }
                .growing(growth, PaperPalette.SurfaceCard, PaperPalette.CardBorder, PaperTokens.CornerMedium, elevation = 8.dp)
                .pointerInput(isOpen) {
                    if (isOpen) detectTapGestures { } else awaitPointerEventScope {
                        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                    }
                }
                .semantics { paneTitle = title }
                .animateContentSize(PaperMotion.move())
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp)
        ) {
            CompositionLocalProvider(LocalTapHost provides remember { TapHost(panel, standsIn = true) }) { content() }
        }
    }
}

@Composable
fun PaperMenuRow(
    text: String,
    icon: MorphIconData?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = PaperPalette.PrimaryInk,
    spoken: String? = null,
    clickLabel: String? = null
) {
    val turn = LocalPageTurn.current?.takeIf { it.title == text }
    val interactions = remember { MutableInteractionSource() }
    val isPressed by interactions.collectIsPressedAsState()
    val lid = icon?.let { rememberLid(it) }
    PaperTapSurface(
        onClick = {
            lid?.tapped?.invoke()
            onClick()
        },
        enabled = enabled,
        color = if (isPressed) PaperPalette.PrimaryInk.copy(alpha = 0.06f) else Color.Transparent,
        interactionSource = interactions,
        onClickLabel = clickLabel,
        outer = when {
            turn == null -> Modifier
            turn.isTurned -> Modifier.graphicsLayer { alpha = 0f }.clearAndSetSemantics { }
            else -> Modifier.onPlaced { turn.top = it.positionInParent().y }
        },
        modifier = modifier.fillMaxWidth().alpha(if (enabled) 1f else PALE),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier.heightIn(min = PaperTokens.Touch).padding(horizontal = PaperTokens.Space4),
            horizontalArrangement = Arrangement.spacedBy(PaperTokens.Space3),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (lid != null) MorphIcon(lid.icon, contentDescription = null, tint = tint, modifier = Modifier.size(PaperTokens.IconMedium))
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = tint,
                modifier = if (spoken == null) Modifier else Modifier.semantics { contentDescription = spoken }
            )
        }
    }
}

@Composable
fun PaperMenuLine() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = PaperTokens.Space4, vertical = PaperTokens.Space1)
            .height(1.dp)
            .background(PaperPalette.CardBorder)
    )
}

private class PageTurn(val title: String) {
    var top by mutableFloatStateOf(0f)
    var isTurned by mutableStateOf(false)
}

private val LocalPageTurn = staticCompositionLocalOf<PageTurn?> { null }

@Composable
fun PaperMenuPages(
    isInside: Boolean,
    title: String,
    icon: MorphIconData,
    onBack: () -> Unit,
    content: @Composable ColumnScope.(Boolean) -> Unit
) {
    NewUnderTheFinger(isInside)
    val turn = remember(title) { PageTurn(title) }
    val way by animateFloatAsState(if (isInside) 1f else 0f, PaperMotion.move(), label = "menuTurn")
    val showsTitle by remember { derivedStateOf { way > 0.001f } }
    turn.isTurned = isInside || showsTitle
    Box {
        CompositionLocalProvider(LocalPageTurn provides turn) {
            AnimatedContent(
                targetState = isInside,
                transitionSpec = {
                    fadeIn(tween(160, delayMillis = 70)) togetherWith fadeOut(tween(70)) using
                        SizeTransform(clip = false) { _, _ -> PaperMotion.move() }
                },
                label = "menuPages"
            ) { inside ->
                Column {
                    if (inside) {
                        Spacer(Modifier.height(PaperTokens.Touch))
                        PaperMenuLine()
                    }
                    content(inside)
                }
            }
        }
        if (turn.isTurned) {
            PaperMenuRow(
                text = title,
                icon = if (isInside) PaperIcons.MorphBackArrow else icon,
                onClick = { if (isInside) onBack() },
                modifier = Modifier.graphicsLayer { translationY = turn.top * (1f - way) },
                clickLabel = stringResource(R.string.back)
            )
        }
    }
}
