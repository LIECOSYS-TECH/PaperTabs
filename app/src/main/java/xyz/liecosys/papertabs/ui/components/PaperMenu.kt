// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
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
    content: @Composable ColumnScope.() -> Unit
) {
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
                .widthIn(min = 200.dp, max = 280.dp)
                .width(IntrinsicSize.Max)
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
    tint: Color = PaperPalette.PrimaryInk
) {
    val interactions = remember { MutableInteractionSource() }
    val isPressed by interactions.collectIsPressedAsState()
    PaperTapSurface(
        onClick = onClick,
        enabled = enabled,
        pressScale = 0.98f,
        color = if (isPressed) PaperPalette.PrimaryInk.copy(alpha = 0.06f) else Color.Transparent,
        interactionSource = interactions,
        modifier = modifier.fillMaxWidth().alpha(if (enabled) 1f else PALE),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier.heightIn(min = PaperTokens.Touch).padding(horizontal = PaperTokens.Space4),
            horizontalArrangement = Arrangement.spacedBy(PaperTokens.Space3),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) MorphIcon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(PaperTokens.IconMedium))
            Text(text, fontSize = PaperTokens.TextList, color = tint)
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

@Composable
fun PaperMenuTitle(text: String, onBack: () -> Unit) {
    val label = stringResource(R.string.back)
    PaperTapSurface(
        onClick = onBack,
        pressScale = 0.98f,
        onClickLabel = label,
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier.heightIn(min = PaperTokens.Touch).padding(horizontal = PaperTokens.Space4),
            horizontalArrangement = Arrangement.spacedBy(PaperTokens.Space3),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MorphIcon(PaperIcons.MorphBackArrow, contentDescription = null, tint = PaperPalette.PrimaryInk, modifier = Modifier.size(PaperTokens.IconMedium))
            Text(text, fontSize = PaperTokens.TextList, fontWeight = FontWeight.SemiBold, color = PaperPalette.PrimaryInk)
        }
    }
    PaperMenuLine()
}

@Composable
fun PaperMenuPages(isInside: Boolean, content: @Composable ColumnScope.(Boolean) -> Unit) = AnimatedContent(
    targetState = isInside,
    transitionSpec = {
        val way = if (targetState) 1 else -1
        (fadeIn(PaperMotion.move()) + slideInHorizontally(PaperMotion.move()) { way * it / 5 }) togetherWith
            (fadeOut(PaperMotion.fade()) + slideOutHorizontally(PaperMotion.move()) { -way * it / 5 }) using
            SizeTransform(clip = false) { _, _ -> PaperMotion.move() }
    },
    label = "menuPages"
) { inside -> Column { content(inside) } }
