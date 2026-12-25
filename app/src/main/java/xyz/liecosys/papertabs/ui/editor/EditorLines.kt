// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import android.content.res.Resources
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.ui.components.CursorKeeper
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.PaperCheckbox
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperKeyboard
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.awaitHold
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

private const val ITEMS_ABOVE_LINES = 1
private const val MIN_EDGE_SPEED = 0.25f
private const val KEY_HEADER = "header"
private const val KEY_FOOTER = "footer"
private const val FOCUS_TIMEOUT_MS = 1_500L

internal class EditorLinesController(
    private val viewModel: NoteEditorViewModel,
    val list: LazyListState,
    private val scope: CoroutineScope,
    private val haptics: HapticFeedback,
    private val resources: Resources,
    private val edgePx: Float,
    private val maxScrollPerSecond: Float,
    private val clearancePx: Float
) : CursorKeeper {
    val titleFocus = FocusRequester()
    var isTitleFocused by mutableStateOf(false)
    var isKeyboardOpen: () -> Boolean = { false }
    var flashingKey by mutableStateOf<Long?>(null)
        private set
    val flash = Animatable(0f)
    val fields = mutableStateMapOf<Long, LineField>()
    var draggingKey by mutableStateOf<Long?>(null)
        private set
    var focusedKey by mutableStateOf<Long?>(null)
    private var dragTop by mutableFloatStateOf(0f)
    private var dragged = 0f

    private val lines get() = viewModel.uiState.value.lines

    val isTyping get() = (focusedKey != null || isTitleFocused) && isKeyboardOpen()

    override fun keep() {
        if (!isTyping) return viewModel.forgetCursor()
        val key = focusedKey
        viewModel.keepCursor(key, key?.let { fields[it] }?.value?.selection?.end ?: 0)
    }

    override fun giveBack() {
        if (viewModel.putCursorBack()) runCatching { titleFocus.requestFocus() }
    }

    fun undo() = viewModel.undo(withCursor = isTyping)

    fun redo() = viewModel.redo(withCursor = isTyping)

    suspend fun showChange(change: ShownChange) {
        val key = change.key
        if (key == null) {
            list.animateScrollToItem(0)
            return
        }
        val row = rowOf(key)
        val height = list.layoutInfo.viewportSize.height
        if (row == null || row.offset < 0 || row.offset + minOf(row.size, height / 3) > height) scrollTo(key)
        flashingKey = key
        flash.snapTo(0.25f)
        flash.animateTo(0f, tween(durationMillis = 500))
        flashingKey = null
    }

    private fun buzz(type: HapticFeedbackType) {
        if (FontStyleStore.hapticsEnabled.value) haptics.performHapticFeedback(type)
    }

    private fun rowOf(key: Long): LazyListItemInfo? =
        list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }

    private fun isInView(row: LazyListItemInfo): Boolean {
        val info = list.layoutInfo
        return row.offset < info.viewportEndOffset && row.offset + row.size > 0
    }

    fun type(key: Long, field: LineField, next: TextFieldValue) {
        if (viewModel.type(key, field, next)) bringBack(key)
    }

    fun backspaceAtStart(key: Long, field: LineField): Boolean =
        viewModel.backspaceAtLineStart(key, field.isSettled)

    fun onKey(line: EditableLine, field: LineField, event: KeyEvent): Boolean = viewModel.onLineKey(line, field, event)

    fun onShortcut(event: KeyEvent): Boolean {
        val shortcut = event.undoShortcut() ?: return false
        if (event.type == KeyEventType.KeyDown) {
            if (shortcut == UndoShortcut.Undo) undo() else redo()
        }
        return true
    }

    fun toggleChecked(key: Long) {
        buzz(HapticFeedbackType.TextHandleMove)
        viewModel.toggleLineChecked(key)
    }

    fun changeType(key: Long) {
        if (!viewModel.cycleLineType(key)) return
        PaperSonarController.show(
            message = resources.getString(R.string.line_now_plain),
            actionLabel = resources.getString(R.string.join_lines),
            onAction = { viewModel.joinPlainLines(key) },
            key = "line-type"
        )
    }

    fun cycleFocusedType() {
        focusedKey?.let(::changeType)
    }

    private fun bringBack(key: Long) {
        if (rowOf(key)?.let(::isInView) == true) return
        scope.launch { scrollTo(key) }
    }

    private suspend fun scrollTo(key: Long) {
        val index = lines.indexOfFirst { it.clientKey == key }
        if (index < 0) return
        val item = index + ITEMS_ABOVE_LINES
        val visible = list.layoutInfo.visibleItemsInfo
        val last = visible.lastOrNull { it.key is Long }
        if (last != null && item == last.index + 1) {
            list.scrollBy(last.size.toFloat() + edgePx)
        } else {
            val height = list.layoutInfo.viewportSize.height
            list.scrollToItem(item, -height / 3)
        }
    }

    suspend fun bringPendingIntoReach(key: Long) {
        if (rowOf(key)?.let(::isInView) != true && fields[key] == null) scrollTo(key)
        delay(FOCUS_TIMEOUT_MS)
        if (viewModel.uiState.value.pendingFocusKey == key) viewModel.clearPendingFocus()
    }

    suspend fun landFocus(key: Long, field: LineField) {
        val state = viewModel.uiState.value
        if (state.pendingFocusKey != key) return
        field.takeFocus(viewModel.lineText(key) ?: return, state.pendingFocusOffset)
        if (viewModel.uiState.value.pendingFocusKey == key) viewModel.clearPendingFocus()
    }

    suspend fun keepFocusedRowClear() {
        snapshotFlow {
            val key = focusedKey
            Triple(key, list.layoutInfo.viewportSize.height, key?.let(::rowOf)?.size)
        }.collectLatest { (key, _, size) ->
            if (key == null || size == null) return@collectLatest
            repeat(2) { withFrameNanos { } }
            val row = rowOf(key) ?: return@collectLatest
            val field = fields[key]?.value ?: return@collectLatest
            val height = list.layoutInfo.viewportSize.height
            val cursorIsAtTheEnd = field.selection.end == field.text.length
            if (!isInView(row) || (row.size > height / 2 && !cursorIsAtTheEnd)) return@collectLatest
            val hidden = row.offset + row.size + clearancePx - height
            if (hidden > 0f) list.animateScrollBy(hidden, tween(durationMillis = 120))
        }
    }

    fun dragOffset(key: Long): Float {
        val row = rowOf(key) ?: return 0f
        return dragTop - row.offset
    }

    fun startDrag(key: Long) {
        val row = rowOf(key) ?: return
        buzz(HapticFeedbackType.LongPress)
        viewModel.beginLineDrag()
        dragTop = row.offset.toFloat()
        dragged = 0f
        draggingKey = key
        scope.launch { followFinger(key) }
    }

    fun dragBy(amount: Float) {
        if (draggingKey == null) return
        dragTop += amount
        dragged += amount
    }

    fun endDrag(cancelled: Boolean) {
        if (draggingKey == null) return
        viewModel.endLineDrag(cancelled)
        draggingKey = null
    }

    fun holdPlaceWhileDragging() {
        if (draggingKey == null) return
        list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
    }

    private fun bringBackDragged(key: Long) {
        val from = lines.indexOfFirst { it.clientKey == key }
        val nearest = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key is Long } ?: return
        val to = nearest.index - ITEMS_ABOVE_LINES
        if (from < 0 || lines.getOrNull(to)?.clientKey != nearest.key) return
        viewModel.moveLineDuringDrag(from, to)
    }

    private fun moveToFinger() {
        val key = draggingKey ?: return
        val row = rowOf(key) ?: return
        val from = lines.indexOfFirst { it.clientKey == key }
        if (from < 0 || row.index != from + ITEMS_ABOVE_LINES) return
        val bottom = dragTop + row.size
        val rows = list.layoutInfo.visibleItemsInfo.filter { it.key is Long }
        val target = rows.lastOrNull { it.index > row.index && bottom > it.offset + it.size / 2f }
            ?: rows.firstOrNull { it.index < row.index && dragTop < it.offset + it.size / 2f }
            ?: return
        buzz(HapticFeedbackType.TextHandleMove)
        viewModel.moveLineDuringDrag(from, target.index - ITEMS_ABOVE_LINES)
    }

    private suspend fun followFinger(key: Long) {
        var last = 0L
        while (draggingKey == key) {
            val now = withFrameNanos { it }
            val seconds = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.05f)
            last = now
            val row = rowOf(key)
            if (row == null) {
                bringBackDragged(key)
                continue
            }
            if (row.index != lines.indexOfFirst { it.clientKey == key } + ITEMS_ABOVE_LINES) continue
            val height = row.size
            val info = list.layoutInfo
            val bottomEdge = info.viewportSize.height - edgePx
            val past = when {
                dragged < 0f && dragTop < edgePx -> dragTop - edgePx
                dragged > 0f && dragTop + height > bottomEdge -> dragTop + height - bottomEdge
                else -> 0f
            }
            if (past != 0f) {
                val share = (abs(past) / edgePx).coerceIn(MIN_EDGE_SPEED, 1f)
                val speed = sign(past) * share * maxScrollPerSecond
                list.scrollBy(speed * seconds)
            }
            moveToFinger()
        }
    }
}

@Composable
internal fun rememberEditorLinesController(viewModel: NoteEditorViewModel): EditorLinesController {
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val resources = LocalResources.current
    val density = LocalDensity.current
    return remember(viewModel) {
        with(density) {
            EditorLinesController(viewModel, list, scope, haptics, resources, 56.dp.toPx(), 900.dp.toPx(), 28.dp.toPx())
        }
    }
}

@Composable
internal fun EditorLines(
    state: State<NoteEditorUiState>,
    controller: EditorLinesController,
    header: @Composable () -> Unit,
    footer: @Composable () -> Unit
) {
    val lines = state.value.lines
    val numbers = remember(lines) { lineNumbers(lines) }
    val pendingKey = state.value.pendingFocusKey
    LaunchedEffect(pendingKey) {
        if (pendingKey != null) controller.bringPendingIntoReach(pendingKey)
    }
    LaunchedEffect(controller) { controller.keepFocusedRowClear() }
    val change = state.value.shownChange
    LaunchedEffect(change) { if (change != null) controller.showChange(change) }
    val shownLines = remember { arrayOf(lines) }
    SideEffect {
        if (shownLines[0] !== lines) {
            shownLines[0] = lines
            controller.holdPlaceWhileDragging()
        }
    }
    LazyColumn(
        state = controller.list,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 72.dp),
        modifier = Modifier.fillMaxSize().onPreviewKeyEvent(controller::onShortcut)
    ) {
        item(key = KEY_HEADER, contentType = KEY_HEADER) { header() }
        itemsIndexed(lines, key = { _, line -> line.clientKey }, contentType = { _, _ -> "line" }) { index, line ->
            EditorLineRow(
                line = line,
                number = numbers[index],
                isOnlyLine = lines.size == 1,
                isDragging = controller.draggingKey == line.clientKey,
                focusAt = if (pendingKey == line.clientKey) state.value.pendingFocusOffset else null,
                controller = controller
            )
        }
        item(key = KEY_FOOTER, contentType = KEY_FOOTER) { footer() }
    }
}

internal fun lineNumbers(lines: List<EditableLine>): IntArray {
    var counter = 0
    return IntArray(lines.size) { index ->
        counter = if (lines[index].lineType == NoteLineEntity.TYPE_NUMBER) counter + 1 else 0
        counter
    }
}

@Composable
private fun LazyItemScope.EditorLineRow(
    line: EditableLine,
    number: Int,
    isOnlyLine: Boolean,
    isDragging: Boolean,
    focusAt: Int?,
    controller: EditorLinesController
) {
    val key = line.clientKey
    val field = remember(key) { LineField(line.text) }
    remember(field, line.text) { line.text.also(field::follow) }
    val shown = field.value
    SideEffect { field.onDrawn(shown, line.text) }
    DisposableEffect(key) {
        controller.fields[key] = field
        onDispose { if (controller.fields[key] === field) controller.fields.remove(key) }
    }
    var isFocused by remember { mutableStateOf(false) }
    val container = LocalPinnableContainer.current
    if (isFocused || isDragging) {
        DisposableEffect(container) {
            val pinned = container?.pin()
            onDispose { pinned?.release() }
        }
    }
    val scale by animateFloatAsState(
        targetValue = if (isDragging) 1.015f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "lineScale"
    )

    Row(
        modifier = Modifier
            .zIndex(if (isDragging) 1f else 0f)
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                if (isDragging) translationY = controller.dragOffset(key)
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(width = 28.dp, height = 38.dp)
                .pointerInput(key) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        awaitHold(down) ?: return@awaitEachGesture
                        controller.startDrag(key)
                        var finished = false
                        try {
                            finished = verticalDrag(down.id) { change ->
                                controller.dragBy(change.positionChange().y)
                                change.consume()
                            }
                        } finally {
                            controller.endDrag(cancelled = !finished)
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = PaperIcons.DragEquals,
                contentDescription = "Reorder line",
                tint = if (isDragging) PaperPalette.PrimaryInk else PaperPalette.MutedOliveTaupe,
                modifier = Modifier.size(20.dp)
            )
        }

        Spacer(modifier = Modifier.width(4.dp))

        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(PaperTokens.CornerMedium))
                .background(PaperPalette.NoteWell)
                .drawBehind { if (controller.flashingKey == key) drawRect(PaperPalette.AccentTint.copy(alpha = controller.flash.value)) }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LineMark(line, number, onToggle = { controller.toggleChecked(key) })

            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (isOnlyLine && line.text.isEmpty()) {
                    Text(
                        text = "Write a note...",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 15.sp,
                            color = PaperPalette.TitlePlaceholderInk
                        )
                    )
                }
                val isDone = line.isChecklist && line.isChecked
                PaperKeyboard(onBackspaceAtStart = { controller.backspaceAtStart(key, field) }) {
                    BasicTextField(
                        value = shown,
                        onValueChange = { controller.type(key, field, it) },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 15.sp,
                            color = if (isDone) PaperPalette.CheckedTextInk else PaperPalette.PrimaryInk,
                            textDecoration = if (isDone) TextDecoration.LineThrough else TextDecoration.None
                        ),
                        cursorBrush = SolidColor(PaperPalette.PrimaryInk),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(field.focus)
                            .onFocusChanged {
                                isFocused = it.isFocused
                                if (it.isFocused) {
                                    controller.focusedKey = key
                                } else if (controller.focusedKey == key) {
                                    controller.focusedKey = null
                                }
                            }
                            .onPreviewKeyEvent { controller.onKey(line, field, it) }
                    )
                }
            }

            LaunchedEffect(focusAt) {
                if (focusAt != null) controller.landFocus(key, field)
            }

            Spacer(modifier = Modifier.width(6.dp))
            LineTypeButton(
                line.lineType,
                onClick = {
                    controller.changeType(key)
                }
            )
        }
    }
}

@Composable
private fun LineMark(line: EditableLine, number: Int, onToggle: () -> Unit) {
    when (line.lineType) {
        NoteLineEntity.TYPE_CHECKBOX -> {
            PaperCheckbox(checked = line.isChecked, onCheckedChange = onToggle, boxSize = 18.dp)
            Spacer(modifier = Modifier.width(6.dp))
        }
        NoteLineEntity.TYPE_BULLET -> {
            Text(
                text = "•",
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = PaperPalette.PrimaryInk
                )
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        NoteLineEntity.TYPE_NUMBER -> {
            Text(
                text = "$number.",
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = PaperPalette.MutedOliveTaupe
                )
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
    }
}

@Composable
private fun LineTypeButton(lineType: String, onClick: () -> Unit) {
    val isStyled = lineType != NoteLineEntity.TYPE_TEXT
    val background by animateColorAsState(
        targetValue = if (isStyled) PaperPalette.ChecklistActiveBg else Color.Transparent,
        animationSpec = tween(durationMillis = 180),
        label = "lineTypeToggleBg"
    )
    Box(
        modifier = Modifier
            .size(28.dp)
            .paperPress(pressScale = 0.86f, onClick = onClick)
            .clip(RoundedCornerShape(PaperTokens.CornerSmall))
            .background(background),
        contentAlignment = Alignment.Center
    ) {
        MorphIcon(
            icon = when (lineType) {
                NoteLineEntity.TYPE_CHECKBOX -> PaperIcons.MorphChecklistOn
                NoteLineEntity.TYPE_BULLET -> PaperIcons.MorphBulletList
                NoteLineEntity.TYPE_NUMBER -> PaperIcons.MorphNumberList
                else -> PaperIcons.MorphChecklistOff
            },
            contentDescription = "Cycle line type",
            tint = if (isStyled) PaperPalette.ChecklistActiveTint else PaperPalette.MutedOliveTaupe,
            modifier = Modifier.size(19.dp)
        )
    }
}
