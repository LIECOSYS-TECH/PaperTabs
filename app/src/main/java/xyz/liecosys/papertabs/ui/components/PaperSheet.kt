// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val DrawerEasing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
private const val DRAWER_MS = 500
private const val FLICK_DP_PER_MS = 0.4f
private const val CLOSE_SHARE = 0.25f

val LocalPaperSheets = staticCompositionLocalOf { false }

@Stable
internal class SheetEntry(val id: Long) {
    var content by mutableStateOf<@Composable ColumnScope.() -> Unit>({})
    var onDismiss by mutableStateOf({})
    var container by mutableStateOf(Color.Unspecified)
    var attached by mutableStateOf(true)
    var keepOnLock = false
    var progress by mutableFloatStateOf(0f)
    var requestClose: (() -> Unit)? = null
}

internal object PaperSheetRegistry {
    val entries = mutableStateListOf<SheetEntry>()
    private val ids = AtomicLong(0)
    fun create() = SheetEntry(ids.incrementAndGet())
    fun closeForLock() {
        entries.filter { it.attached && !it.keepOnLock }.forEach { it.onDismiss() }
    }
    fun progress(): Float {
        var p = 0f
        for (e in entries) p = max(p, e.progress)
        return p
    }
}

@Composable
fun PaperSheet(
    onDismissRequest: () -> Unit,
    containerColor: Color = Color.Unspecified,
    keepOnLock: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val entry = remember { PaperSheetRegistry.create() }
    SideEffect {
        entry.content = content
        entry.onDismiss = onDismissRequest
        entry.container = containerColor
        entry.keepOnLock = keepOnLock
    }
    DisposableEffect(Unit) {
        PaperSheetRegistry.entries.add(entry)
        onDispose { entry.attached = false }
    }
}

@Composable
fun PaperSheetProvider(pill: Boolean = false, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val topInset = WindowInsets.statusBars.getTop(density)
    CompositionLocalProvider(LocalPaperSheets provides true) {
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = PaperSheetRegistry.progress()
                        if (p > 0f) {
                            val s = 1f - (16.dp.toPx() / max(size.width, 1f)) * p
                            scaleX = s
                            scaleY = s
                            transformOrigin = TransformOrigin(0.5f, 0f)
                            translationY = (14.dp.toPx() + topInset) * p
                            shape = RoundedCornerShape(12.dp.toPx() * p)
                            clip = true
                        }
                    }
            ) { content() }
            PaperSheetHost()
            if (pill) PaperSonarHost(Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun PaperSheetHost() {
    val entries = PaperSheetRegistry.entries
    for (e in entries.toList()) key(e.id) { SheetLayer(e) }
    val top = entries.lastOrNull { it.attached }
    BackHandler(enabled = top != null) { top?.requestClose?.invoke() }
}

@Composable
private fun SheetLayer(entry: SheetEntry) {
    val density = LocalDensity.current
    val dp = density.density
    val reduced = rememberReducedMotion()
    val night = rememberNightTheme()
    val scope = rememberCoroutineScope()
    var panelH by remember { mutableIntStateOf(0) }
    var shown by remember { mutableStateOf(false) }
    val y = remember { Animatable(0f) }
    val fade = remember { Animatable(0f) }
    val raw = remember { floatArrayOf(0f) }
    val flags = remember { booleanArrayOf(false, false) }

    fun progress(): Float {
        if (!shown || panelH <= 0) return 0f
        return 1f - y.value.coerceIn(0f, panelH.toFloat()) / panelH
    }

    fun display(r: Float): Float =
        if (r >= 0f) r else -(max(0f, 8f * (ln(-r / dp + 1f) - 2f)) * dp)

    fun applyRaw(r: Float) {
        raw[0] = r
        scope.launch(start = CoroutineStart.UNDISPATCHED) { y.snapTo(display(r)) }
    }

    fun beginDrag() {
        flags[0] = true
        scope.launch(start = CoroutineStart.UNDISPATCHED) { y.stop() }
        raw[0] = max(y.value, 0f)
    }

    fun requestClose() {
        if (flags[1]) return
        flags[1] = true
        scope.launch {
            if (reduced) {
                fade.animateTo(0f, tween(150))
            } else {
                y.animateTo(panelH.toFloat(), tween(DRAWER_MS, easing = DrawerEasing))
            }
            entry.onDismiss()
            delay(48)
            if (entry.attached) {
                flags[1] = false
                if (reduced) fade.animateTo(1f, tween(150))
                else y.animateTo(0f, tween(DRAWER_MS, easing = DrawerEasing))
            }
        }
    }

    fun release(velocityY: Float) {
        flags[0] = false
        val r = raw[0]
        raw[0] = 0f
        val flick = velocityY / 1000f / dp > FLICK_DP_PER_MS
        if (r > 0f && (flick || r > panelH * CLOSE_SHARE)) {
            requestClose()
        } else {
            scope.launch { y.animateTo(0f, tween(DRAWER_MS, easing = DrawerEasing)) }
        }
    }

    SideEffect { entry.requestClose = ::requestClose }

    LaunchedEffect(Unit) {
        snapshotFlow { if (reduced) 0f else progress() }.collect { entry.progress = it }
    }

    LaunchedEffect(Unit) {
        delay(450)
        if (!shown && entry.attached) {
            y.snapTo(0f)
            fade.snapTo(1f)
            shown = true
        }
    }

    LaunchedEffect(entry.attached, panelH > 0) {
        if (entry.attached) {
            if (panelH > 0) {
                if (reduced) {
                    if (!shown) {
                        fade.snapTo(0f)
                        shown = true
                    }
                    if (fade.value < 1f && !flags[1]) fade.animateTo(1f, tween(150))
                } else {
                    if (!shown) {
                        y.snapTo(panelH.toFloat())
                        shown = true
                    }
                    if (y.value != 0f && !flags[0] && !flags[1]) {
                        y.animateTo(0f, tween(DRAWER_MS, easing = DrawerEasing))
                    }
                }
            }
        } else {
            if (shown && !flags[1]) {
                if (reduced) fade.animateTo(0f, tween(150))
                else y.animateTo(max(panelH.toFloat(), y.value), tween(DRAWER_MS, easing = DrawerEasing))
            }
            PaperSheetRegistry.entries.remove(entry)
        }
    }

    val connection = remember(reduced) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (reduced || flags[1] || !flags[0]) return Offset.Zero
                val dy = available.y
                val r = raw[0]
                if ((dy < 0f && r > 0f) || (dy > 0f && r < 0f)) {
                    val used = if (dy < 0f) max(dy, -r) else min(dy, -r)
                    applyRaw(r + used)
                    return Offset(0f, used)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (reduced || flags[1] || source != NestedScrollSource.UserInput) return Offset.Zero
                val dy = available.y
                if (dy == 0f) return Offset.Zero
                if (!flags[0]) beginDrag()
                applyRaw(raw[0] + dy)
                return Offset(0f, dy)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!flags[0]) return Velocity.Zero
                release(available.y)
                return available
            }
        }
    }

    val dragState = rememberDraggableState { d ->
        if (!reduced && !flags[1]) {
            if (!flags[0]) beginDrag()
            applyRaw(raw[0] + d)
        }
    }

    val ink = PaperPalette.PrimaryInk
    val container = if (entry.container == Color.Unspecified) PaperPalette.BoardCanvas else entry.container
    val borderColor = if (night) Color(0xFF303237) else Color(0xFFD0D3D8)
    val topShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    val borderDp = with(density) { max(1, dp.roundToInt()).toDp() }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val maxPanel = maxHeight * 0.9f
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = if (reduced) fade.value else progress() * 0.4f / 0.4f }
                .background(ink.copy(alpha = 0.4f))
                .pointerInput(Unit) { detectTapGestures { requestClose() } }
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .imePadding()
                .graphicsLayer {
                    translationY = if (reduced) 0f else y.value
                    alpha = if (!shown) 0f else if (reduced) fade.value else 1f
                }
                .onSizeChanged { panelH = it.height }
                .nestedScroll(connection)
                .draggable(
                    state = dragState,
                    orientation = Orientation.Vertical,
                    enabled = !reduced,
                    onDragStopped = { v -> if (flags[0]) release(v) }
                )
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxPanel)
                    .clip(topShape)
                    .background(container)
                    .border(borderDp, borderColor, topShape)
                    .navigationBarsPadding()
            ) {
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(top = 10.dp, bottom = 4.dp)
                        .size(40.dp, 6.dp)
                        .background(borderColor, RoundedCornerShape(50))
                )
                Column(Modifier.weight(1f, fill = false)) {
                    CompositionLocalProvider(LocalContentColor provides ink) {
                        entry.content.invoke(this)
                    }
                }
            }
        }
    }
}

@Composable
fun PaperAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    shape: Shape = RoundedCornerShape(24.dp),
    containerColor: Color = Color.Unspecified,
    iconContentColor: Color = Color.Unspecified,
    titleContentColor: Color = Color.Unspecified,
    textContentColor: Color = Color.Unspecified,
    tonalElevation: Dp = AlertDialogDefaults.TonalElevation,
    keepOnLock: Boolean = false
) {
    if (!LocalPaperSheets.current) {
        AlertDialog(
            onDismissRequest = onDismissRequest,
            confirmButton = confirmButton,
            modifier = modifier,
            dismissButton = dismissButton,
            icon = icon,
            title = title,
            text = text,
            shape = shape,
            containerColor = if (containerColor == Color.Unspecified) AlertDialogDefaults.containerColor else containerColor,
            iconContentColor = if (iconContentColor == Color.Unspecified) AlertDialogDefaults.iconContentColor else iconContentColor,
            titleContentColor = if (titleContentColor == Color.Unspecified) AlertDialogDefaults.titleContentColor else titleContentColor,
            textContentColor = if (textContentColor == Color.Unspecified) AlertDialogDefaults.textContentColor else textContentColor,
            tonalElevation = tonalElevation
        )
        return
    }
    val ink = PaperPalette.PrimaryInk
    PaperSheet(onDismissRequest, containerColor, keepOnLock) {
        Column(
            modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 20.dp)
        ) {
            if (icon != null) {
                Box(Modifier.align(Alignment.CenterHorizontally)) {
                    CompositionLocalProvider(
                        LocalContentColor provides (if (iconContentColor == Color.Unspecified) ink else iconContentColor)
                    ) { icon() }
                }
                Spacer(Modifier.height(12.dp))
            }
            if (title != null) {
                CompositionLocalProvider(
                    LocalContentColor provides (if (titleContentColor == Color.Unspecified) ink else titleContentColor)
                ) {
                    ProvideTextStyle(MaterialTheme.typography.titleLarge) { title() }
                }
                Spacer(Modifier.height(12.dp))
            }
            if (text != null) {
                CompositionLocalProvider(
                    LocalContentColor provides (if (textContentColor == Color.Unspecified) ink else textContentColor)
                ) {
                    ProvideTextStyle(MaterialTheme.typography.bodyMedium) { text() }
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                dismissButton?.invoke()
                confirmButton()
            }
        }
    }
}

@Composable
fun PaperDatePickerDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    shape: Shape = RoundedCornerShape(24.dp),
    containerColor: Color = Color.Unspecified,
    content: @Composable ColumnScope.() -> Unit
) {
    if (!LocalPaperSheets.current) {
        DatePickerDialog(
            onDismissRequest = onDismissRequest,
            confirmButton = confirmButton,
            modifier = modifier,
            dismissButton = dismissButton,
            shape = shape,
            content = content
        )
        return
    }
    PaperSheet(onDismissRequest, containerColor) {
        Column(modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            content()
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                dismissButton?.invoke()
                confirmButton()
            }
        }
    }
}

@Composable
fun PaperMenuSheet(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    shape: Shape = RoundedCornerShape(24.dp),
    containerColor: Color = Color.Unspecified,
    content: @Composable ColumnScope.() -> Unit
) {
    if (!expanded) return
    PaperSheet(onDismissRequest, containerColor) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) { content() }
    }
}
