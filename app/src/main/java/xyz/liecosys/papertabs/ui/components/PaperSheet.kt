// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

enum class SheetExit { TapOutside, Swipe, Back }

@Stable
internal class SheetEntry(val id: Long) {
    var content by mutableStateOf<@Composable ColumnScope.() -> Unit>({})
    var onDismiss by mutableStateOf({})
    var container by mutableStateOf(Color.Unspecified)
    var attached by mutableStateOf(true)
    var keepOnLock = false
    var isForTyping = false
    var canDismiss: () -> Boolean = { true }
    var onHeld: (SheetExit) -> Unit = {}
    var tap: Tap? = null
    val growth = Growth()
    val panel = TapSource()
    val host = TapHost(panel, standsIn = false)
    val main = MainButton()
    var leavesDown = false
    var fadesOut = false
    var speed = 0f
}

internal object PaperSheetRegistry {
    private val open = CopyOnWriteArraySet<PaperSheetList>()

    fun add(list: PaperSheetList) {
        open.add(list)
    }

    fun remove(list: PaperSheetList) {
        open.remove(list)
    }

    fun closeForLock() = open.forEach { it.closeForLock() }

    fun hasOpenSheet(): Boolean = open.any { it.top() != null }

    fun pressMain(): Boolean = open.firstNotNullOfOrNull { it.top()?.main?.press }?.let { it(); true } == true
}

private val sheetIds = AtomicLong(0)

internal val LocalPaperSheets = staticCompositionLocalOf<PaperSheetList?> { null }

internal interface CursorKeeper {
    fun keep()
    fun giveBack()
}

@Stable
internal class FocusKeeper(private val isKeyboardOpen: () -> Boolean) : CursorKeeper {
    private var here: FocusRequester? = null
    private var kept: FocusRequester? = null

    fun onFocus(field: FocusRequester, isFocused: Boolean) {
        if (isFocused) here = field else if (here === field) here = null
    }

    override fun keep() {
        kept = here.takeIf { isKeyboardOpen() }
    }

    override fun giveBack() {
        kept?.let { runCatching { it.requestFocus() } }
        kept = null
    }
}

@Composable
internal fun KeepCursorUnderSheets(keeper: CursorKeeper) {
    val sheets = LocalPaperSheets.current ?: return
    DisposableEffect(sheets, keeper) {
        sheets.cursor = keeper
        onDispose { if (sheets.cursor === keeper) sheets.cursor = null }
    }
}

@Stable
internal class PaperSheetList {
    val entries = mutableStateListOf<SheetEntry>()
    var cursor: CursorKeeper? = null
    var clearFocus: () -> Unit = {}
    private var isCovered = false

    fun cover() {
        if (isCovered) return
        isCovered = true
        cursor?.keep()
        clearFocus()
    }

    fun uncover() {
        if (!isCovered || entries.any { !it.isForTyping }) return
        isCovered = false
        cursor?.giveBack()
    }

    fun takesOver(tap: Tap?): Boolean =
        tap?.host != null && !tap.host.standsIn && entries.none { it.panel === tap.host.panel && it.attached }

    fun sourceOf(tap: Tap): TapSource? = if (takesOver(tap)) tap.host?.panel else tap.source

    fun top(): SheetEntry? = entries.lastOrNull { it.attached }

    fun fadeOutNext() {
        top()?.fadesOut = true
    }

    fun closeForLock() {
        entries.filter { it.attached && !it.keepOnLock }.forEach { it.onDismiss() }
    }
}

@Composable
fun PaperSheet(
    onDismissRequest: () -> Unit,
    containerColor: Color = Color.Unspecified,
    keepOnLock: Boolean = false,
    canDismiss: () -> Boolean = { true },
    onHeld: (SheetExit) -> Unit = { onDismissRequest() },
    isForTyping: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val sheets = checkNotNull(LocalPaperSheets.current)
    val entry = remember {
        SheetEntry(sheetIds.incrementAndGet()).also { entry ->
            entry.tap = LastTap.take()
            entry.tap?.host?.panel?.heir = entry.growth
        }
    }
    SideEffect {
        entry.content = content
        entry.onDismiss = onDismissRequest
        entry.container = containerColor
        entry.keepOnLock = keepOnLock
        entry.canDismiss = canDismiss
        entry.onHeld = onHeld
    }
    DisposableEffect(Unit) {
        entry.isForTyping = isForTyping
        if (!isForTyping) sheets.cover()
        sheets.entries.add(entry)
        UnderTheFinger.changed()
        onDispose {
            entry.attached = false
            UnderTheFinger.changed()
        }
    }
}

@Composable
fun PaperSheetProvider(pill: Boolean = false, isLocked: Boolean = false, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val topInset = WindowInsets.statusBars.getTop(density)
    val sheets = remember { PaperSheetList() }
    DisposableEffect(sheets) {
        PaperSheetRegistry.add(sheets)
        onDispose { PaperSheetRegistry.remove(sheets) }
    }
    val focus = LocalFocusManager.current
    SideEffect { sheets.clearFocus = { focus.clearFocus() } }
    val look = if (pill) rememberNewLook(isLocked) else null
    CompositionLocalProvider(LocalPaperSheets provides sheets, LocalNewLook provides look) {
        Box(Modifier.fillMaxSize().oneTapPerChange().then(look?.modifier ?: Modifier)) {
            val top = sheets.entries.lastOrNull { it.attached }
            Box(Modifier.fillMaxSize().then(if (top != null) Modifier.clearAndSetSemantics {} else Modifier)) { content() }
            for (e in sheets.entries.toList()) key(e.id) { SheetLayer(e, isTop = e === top, sheets) }
            if (pill) DragBinLayer()
            if (pill) PaperSonarHost(Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun SheetLayer(entry: SheetEntry, isTop: Boolean, sheets: PaperSheetList) {
    val dp = LocalDensity.current.density
    val isReduced = rememberReducedMotion()
    val scope = rememberCoroutineScope()
    val feel = rememberFeel()
    val motion = remember { SheetMotion(entry, sheets, scope, feel, dp, isReduced) }
    var isTyping by remember { mutableStateOf(entry.isForTyping) }
    PredictiveBackHandler(enabled = isTop) { swipe -> motion.followBack { move -> swipe.collect { move(it) } } }
    LaunchedEffect(Unit) { motion.showAnyway() }
    LaunchedEffect(entry.attached, motion.height > 0) { if (entry.attached) motion.open() else motion.leave() }
    DisposableEffect(entry) { onDispose { motion.letGoOfHome() } }
    val dragState = rememberDraggableState { motion.drag(it) }
    val container = if (entry.container == Color.Unspecified) PaperPalette.BoardCanvas else entry.container
    val close = stringResource(R.string.close)
    val pane = stringResource(R.string.sheet_pane)
    BoxWithConstraints(Modifier.fillMaxSize().then(if (isTop) Modifier else Modifier.clearAndSetSemantics {})) {
        val maxPanel = maxHeight * 0.9f
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = motion.scrimAlpha }
                .background(PaperPalette.Scrim)
                .semantics {
                    contentDescription = close
                    role = Role.Button
                    onClick { motion.requestClose(SheetExit.TapOutside); true }
                }
                .then(
                    if (entry.attached) Modifier.pointerInput(Unit) {
                        detectTapGestures { motion.requestClose(SheetExit.TapOutside) }
                    } else Modifier
                )
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .semantics {
                    paneTitle = pane
                    isTraversalGroup = true
                    traversalIndex = -1f
                    dismiss { motion.requestClose(SheetExit.Back); true }
                }
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .onFocusChanged { if (it.hasFocus) isTyping = true }
                .then(if (isTyping) Modifier.imePadding() else Modifier)
                .graphicsLayer {
                    translationY = motion.y.value + if (isReduced) 0f else 16.dp.toPx() * motion.rise.value
                    alpha = motion.panelAlpha
                }
                .onSizeChanged { motion.height = it.height }
                .deafWhen(remember(entry) { { !entry.attached } })
                .nestedScroll(motion.scrolling)
                .draggable(state = dragState, orientation = Orientation.Vertical, onDragStopped = { motion.dragEnded(it) })
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxPanel)
                    .onPlaced { entry.panel.place = it }
                    .growing(entry.growth, container, PaperPalette.SheetEdge, PaperTokens.CornerLarge, bottomCorner = 0.dp, below = 48.dp)
                    .navigationBarsPadding()
            ) {
                val handle by animateDpAsState(if (motion.willClose) 32.dp else 40.dp, PaperMotion.press(), label = "handle")
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .pointerInput(Unit) { detectTapGestures { motion.requestClose(SheetExit.Back) } }
                        .padding(start = 24.dp, end = 24.dp, top = 10.dp, bottom = 4.dp)
                        .size(handle, 6.dp)
                        .background(PaperPalette.SheetHandle, RoundedCornerShape(50))
                )
                Column(Modifier.weight(1f, fill = false).animateContentSize(PaperMotion.move())) {
                    CompositionLocalProvider(
                        LocalContentColor provides PaperPalette.PrimaryInk,
                        LocalTapHost provides entry.host,
                        LocalMainButton provides entry.main
                    ) { entry.content.invoke(this) }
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
    containerColor: Color = Color.Unspecified,
    iconContentColor: Color = Color.Unspecified,
    titleContentColor: Color = Color.Unspecified,
    textContentColor: Color = Color.Unspecified,
    tonalElevation: Dp = AlertDialogDefaults.TonalElevation,
    keepOnLock: Boolean = false,
    canDismiss: () -> Boolean = { true },
    onHeld: (SheetExit) -> Unit = { onDismissRequest() }
) {
    if (LocalPaperSheets.current == null) {
        AlertDialog(
            onDismissRequest = onDismissRequest,
            confirmButton = confirmButton,
            modifier = modifier,
            dismissButton = dismissButton,
            icon = icon,
            title = title,
            text = text,
            shape = RoundedCornerShape(PaperTokens.CornerLarge),
            containerColor = if (containerColor == Color.Unspecified) AlertDialogDefaults.containerColor else containerColor,
            iconContentColor = if (iconContentColor == Color.Unspecified) AlertDialogDefaults.iconContentColor else iconContentColor,
            titleContentColor = if (titleContentColor == Color.Unspecified) AlertDialogDefaults.titleContentColor else titleContentColor,
            textContentColor = if (textContentColor == Color.Unspecified) AlertDialogDefaults.textContentColor else textContentColor,
            tonalElevation = tonalElevation
        )
        return
    }
    val ink = PaperPalette.PrimaryInk
    PaperSheet(onDismissRequest, containerColor, keepOnLock, canDismiss, onHeld) {
        Column(
            modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 24.dp)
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
                    ProvideTextStyle(MaterialTheme.typography.titleLarge) {
                        Box(Modifier.semantics(mergeDescendants = true) { heading() }) { title() }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            if (text != null) {
                CompositionLocalProvider(
                    LocalContentColor provides (if (textContentColor == Color.Unspecified) ink else textContentColor)
                ) {
                    ProvideTextStyle(MaterialTheme.typography.bodyMedium) {
                        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) { text() }
                    }
                }
            }
            SheetButtons(Modifier.padding(top = 20.dp), dismissButton, confirmButton)
        }
    }
}

@Composable
fun PaperDatePickerDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    containerColor: Color = Color.Unspecified,
    canDismiss: () -> Boolean = { true },
    onHeld: (SheetExit) -> Unit = { onDismissRequest() },
    content: @Composable ColumnScope.() -> Unit
) {
    if (LocalPaperSheets.current == null) {
        DatePickerDialog(
            onDismissRequest = onDismissRequest,
            confirmButton = confirmButton,
            modifier = modifier,
            dismissButton = dismissButton,
            shape = RoundedCornerShape(PaperTokens.CornerLarge),
            content = content
        )
        return
    }
    PaperSheet(onDismissRequest, containerColor, canDismiss = canDismiss, onHeld = onHeld) {
        Column(modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            Column(
                modifier = Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                content = content
            )
            SheetButtons(Modifier.padding(horizontal = 24.dp), dismissButton, confirmButton)
        }
    }
}

@Composable
fun PaperMenuSheet(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    containerColor: Color = Color.Unspecified,
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    if (!expanded) return
    PaperSheet(onDismissRequest, containerColor) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp)) {
            if (title != null) Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                color = PaperPalette.PrimaryInk,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { heading() }
            )
            content()
        }
    }
}

@Composable
private fun SheetButtons(modifier: Modifier, dismiss: (@Composable () -> Unit)?, confirm: @Composable () -> Unit) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        dismiss?.invoke()
        confirm()
    }
}
