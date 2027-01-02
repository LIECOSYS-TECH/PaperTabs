// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import android.text.TextDirectionHeuristics
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.withTimeoutOrNull
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

fun Modifier.paperPress(
    enabled: Boolean = true,
    role: Role? = Role.Button,
    onClickLabel: String? = null,
    interactionSource: MutableInteractionSource? = null,
    onLongClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    tapSource: TapSource? = null,
    onClick: () -> Unit
): Modifier = composed {
    val source = tapSource ?: remember { TapSource() }
    val host = LocalTapHost.current
    val view = LocalView.current
    val feel = rememberFeel()
    val sonarSource = remember { PaperSonarController.newSource() }
    val interactions = interactionSource ?: remember { MutableInteractionSource() }
    val isFocused by interactions.collectIsFocusedAsState()
    val isReduced = rememberReducedMotion()
    val pressed = remember { Animatable(0f) }
    LaunchedEffect(interactions) {
        interactions.interactions.filterIsInstance<PressInteraction>().collectLatest {
            when (it) {
                is PressInteraction.Press -> pressed.animateTo(1f, PaperMotion.press())
                is PressInteraction.Release -> {
                    withTimeoutOrNull(SHORTEST_PRESS_MS) {
                        pressed.animateTo(1f, PaperMotion.press())
                        if (isReducedMotion(view.context)) awaitCancellation()
                    }
                    pressed.animateTo(0f, PaperMotion.press())
                }
                else -> pressed.animateTo(0f, PaperMotion.press())
            }
        }
    }
    val click = {
        PaperSonarController.noteTouch(sonarSource)
        LastTap.remember(source, host)
        onClick()
    }
    val press = if (onLongClick == null) {
        clickable(interactions, indication = null, enabled = enabled, onClickLabel = onClickLabel, role = role, onClick = click)
    } else {
        combinedClickable(
            interactionSource = interactions,
            indication = null,
            enabled = enabled,
            onClickLabel = onClickLabel,
            role = role,
            onLongClickLabel = onLongClickLabel,
            onLongClick = {
                feel(HapticFeedbackType.LongPress)
                onLongClick()
            },
            hapticFeedbackEnabled = false,
            onClick = click
        )
    }
    press
        .onPlaced { source.place = it }
        .graphicsLayer {
            if (!isReduced) pressDown(pressed.value)
            alpha = source.seen
        }
        .then(if (isReduced) Modifier.pressTint { pressed.value } else Modifier)
        .focusRing(isFocused)
}

private const val SHORTEST_PRESS_MS = 100L
private val PressDepth = 4.dp

internal fun GraphicsLayerScope.pressDown(share: Float) {
    val scale = 1f - (1f - pressedScale(size.width, PressDepth.toPx())) * share
    scaleX = scale
    scaleY = scale
}

internal fun pressedScale(width: Float, depth: Float): Float = if (width <= 0f) 1f else (1f - depth / width).coerceIn(0.90f, 0.985f)

internal fun Modifier.pressTint(share: () -> Float): Modifier = drawWithContent {
    drawContent()
    val alpha = 0.06f * share()
    if (alpha <= 0f) return@drawWithContent
    val corner = if (size.minDimension <= 64.dp.toPx()) size.minDimension / 2 else PaperTokens.CornerMedium.toPx()
    drawRoundRect(PaperPalette.PrimaryInk, cornerRadius = CornerRadius(corner), alpha = alpha)
}

@Composable
internal fun Modifier.opensWithKeys(onOpen: () -> Unit): Modifier {
    val open by rememberUpdatedState(onOpen)
    var isFocused by remember { mutableStateOf(false) }
    return onFocusChanged { isFocused = it.isFocused }
        .onKeyEvent {
            val isOpening = it.key == Key.Enter || it.key == Key.NumPadEnter || it.key == Key.DirectionCenter || it.key == Key.Spacebar
            if (isOpening && it.type == KeyEventType.KeyUp) open()
            isOpening
        }
        .focusable()
        .focusRing(isFocused)
}

private fun Modifier.focusRing(isFocused: Boolean): Modifier = if (!isFocused) this else drawWithContent {
    drawContent()
    val line = 2.dp.toPx()
    drawRoundRect(
        color = PaperPalette.AccentTint,
        topLeft = Offset(line / 2, line / 2),
        size = Size(size.width - line, size.height - line),
        cornerRadius = CornerRadius(minOf(size.minDimension / 2, PaperTokens.CornerMedium.toPx())),
        style = Stroke(line)
    )
}

@Composable
fun PaperTapSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    outer: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RectangleShape,
    color: Color = Color.Transparent,
    borderColor: Color? = null,
    role: Role? = Role.Button,
    onClickLabel: String? = null,
    interactionSource: MutableInteractionSource? = null,
    onPlaced: (LayoutCoordinates) -> Unit = {},
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = outer
            .minimumInteractiveComponentSize()
            .paperPress(enabled, role = role, onClickLabel = onClickLabel, interactionSource = interactionSource, onClick = onClick)
            .onPlaced(onPlaced)
            .then(modifier)
            .clip(shape)
            .background(color)
            .then(if (borderColor == null) Modifier else Modifier.paperBorder(1.dp, borderColor, shape)),
        contentAlignment = contentAlignment,
        content = content
    )
}

fun Modifier.paperSelected(selected: Boolean, label: String? = null): Modifier =
    semantics {
        this.selected = selected
        if (label != null) contentDescription = label
    }

@Composable
fun SpokenField(label: String, field: @Composable () -> Unit) {
    Box(modifier = Modifier.semantics { contentDescription = label }, propagateMinConstraints = true) { field() }
}

@Composable
fun LineDirection(text: String, content: @Composable () -> Unit) {
    val direction = remember(text) { directionOf(text) } ?: LocalLayoutDirection.current
    CompositionLocalProvider(LocalLayoutDirection provides direction, content = content)
}

internal fun directionOf(text: String): LayoutDirection? = when {
    TextDirectionHeuristics.FIRSTSTRONG_LTR.isRtl(text, 0, text.length) -> LayoutDirection.Rtl
    !TextDirectionHeuristics.FIRSTSTRONG_RTL.isRtl(text, 0, text.length) -> LayoutDirection.Ltr
    else -> null
}

private val PageWidth = 640.dp

fun Modifier.paperPageWidth(max: Dp = PageWidth): Modifier =
    fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = max)
