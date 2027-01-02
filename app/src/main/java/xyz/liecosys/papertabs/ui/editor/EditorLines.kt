// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import android.content.res.Resources
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imeNestedScroll
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.numberLines
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.voice.VoicePlayer
import xyz.liecosys.papertabs.data.voice.lengthText
import xyz.liecosys.papertabs.ui.components.CursorKeeper
import xyz.liecosys.papertabs.ui.components.DragBin
import xyz.liecosys.papertabs.ui.components.Feel
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.components.rememberFeel
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.voice.VoiceTile

internal const val LINE_DELETED = "line-deleted"
private const val ITEMS_ABOVE_LINES = 1
private const val MIN_EDGE_SPEED = 0.25f
private const val KEY_HEADER = "header"
private const val KEY_FOOTER = "footer"
internal val PageMargin = 12.dp

internal val TextEdge = HandleWidth + BoxInset

private const val MAX_PUSH = 20f
private const val FOCUS_TIMEOUT_MS = 1_500L

internal data class TappedSpan(val span: SmartSpan, val key: Long?)

internal class EditorLinesController(
    private val viewModel: NoteEditorViewModel,
    val list: LazyListState,
    private val scope: CoroutineScope,
    private val feel: Feel,
    private val resources: Resources,
    private val edgePx: Float,
    private val maxScrollPerSecond: Float,
    private val clearancePx: Float
) : CursorKeeper {
    val title = LineField("")
    var isTitleFocused by mutableStateOf(false)
    var isReady by mutableStateOf(true)
    var isKeyboardOpen: () -> Boolean = { false }
    var flashingKey by mutableStateOf<Long?>(null)
        private set
    val flash = Animatable(0f)
    val fields = mutableStateMapOf<Long, LineField>()
    var draggingKey by mutableStateOf<Long?>(null)
        private set
    var focusedKey by mutableStateOf<Long?>(null)
    val find = FindState()
    var tapped by mutableStateOf<TappedSpan?>(null)
    var viewing by mutableStateOf<Long?>(null)
    val pictureBounds = HashMap<Long, Rect>()
    var clearTyping: () -> Unit = {}

    var onUnreadable: (Throwable) -> Unit = {}

    fun view(key: Long) {
        viewModel.forgetCursor()
        clearTyping()
        val line = viewModel.uiState.value.lines.firstOrNull { it.clientKey == key }
        if (line?.picture?.let(Picture::read)?.isVoice == true) return
        if (line?.isSketch == true) viewModel.openSketch(key) { onUnreadable(it) } else viewing = key
    }

    val store get() = viewModel.pictures
    var recordMore: (Picture) -> Unit = {}

    @Composable
    fun voiceTile(voice: Picture, key: Long, modifier: Modifier) {
        val state by viewModel.uiState.collectAsStateWithLifecycle()
        VoiceTile(
            picture = voice,
            noteId = state.noteId,
            isLocked = state.isLocked,
            onChange = { viewModel.changePicture(key, it.write()) },
            onRecordMore = { recordMore(voice) },
            onCut = { from, to, keepsInside -> viewModel.cutRecording(key, voice, from, to, keepsInside) },
            modifier = modifier
        )
    }

    @Composable
    fun momentChip(uuid: String) {
        val state by viewModel.uiState.collectAsStateWithLifecycle()
        val context = LocalContext.current
        val found by remember(uuid) {
            derivedStateOf {
                state.lines.firstNotNullOfOrNull { line ->
                    val voice = line.picture?.takeIf { uuid in it }?.let(Picture::read)
                    voice?.voice?.moments?.get(uuid)?.let { voice to it }
                }
            }
        }
        val (voice, at) = found ?: return
        val time = lengthText(at)
        val spoken = stringResource(R.string.voice_hear_from, time)
        Box(
            modifier = Modifier
                .padding(start = 8.dp)
                .paperPress(onClickLabel = spoken) {
                    VoicePlayer.load(context, voice, state.noteId, state.isLocked)
                    VoicePlayer.seek(at)
                    VoicePlayer.play()
                }
                .semantics { contentDescription = spoken }
        ) {
            Text(time, style = MaterialTheme.typography.labelMedium.copy(color = PaperPalette.MutedOliveTaupe))
        }
    }
    var showKeyboard: () -> Unit = {}
    var droppedKey by mutableStateOf<Long?>(null)
        private set
    private var dropShare by mutableFloatStateOf(0f)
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
        if (viewModel.putCursorBack()) runCatching { title.focus.requestFocus() }
    }

    fun editAt(key: Long?, at: Int) {
        viewModel.forgetCursor()
        scope.launch {
            repeat(3) { withFrameNanos { } }
            val field = if (key == null) title else fields[key] ?: return@launch
            val text = if (key == null) viewModel.uiState.value.title else viewModel.lineText(key) ?: return@launch
            field.takeFocus(text, at)
            showKeyboard()
        }
    }

    suspend fun showMatch(match: FindMatch) {
        val key = match.key
        if (key == null) {
            list.animateScrollToItem(0)
        } else if (rowOf(key)?.let(::isInView) != true) {
            scrollTo(key)
        }
    }

    suspend fun showVoice(blob: String) {
        val key = viewModel.uiState.value.lines.firstOrNull { it.picture?.let(Picture::read)?.blob == blob }?.clientKey ?: return
        withFrameNanos {}
        if (rowOf(key)?.let(::isInView) != true) scrollTo(key)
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
        try {
            flash.snapTo(0.25f)
            flash.animateTo(0f, tween(durationMillis = 500))
        } finally {
            flashingKey = null
        }
    }

    private fun buzz(type: HapticFeedbackType) {
        feel(type)
    }

    private fun rowOf(key: Long): LazyListItemInfo? =
        list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }

    private fun isInView(row: LazyListItemInfo): Boolean {
        val info = list.layoutInfo
        return row.offset < info.viewportEndOffset && row.offset + row.size > 0
    }

    fun type(key: Long, field: LineField, next: TextFieldValue) {
        viewModel.wasRefused = false
        if (viewModel.type(key, field, next)) bringBack(key)
        if (viewModel.wasRefused) viewModel.lineText(key)?.let { kept -> field.place(kept, minOf(next.selection.end, kept.length)) }
    }

    fun backspaceAtStart(key: Long, field: LineField): Boolean =
        viewModel.backspaceAtLineStart(key, field.isSettled)

    fun onKey(line: EditableLine, field: LineField, event: KeyEvent): Boolean {
        val move = cursorMove(event, field) ?: return viewModel.onLineKey(line, field, event)
        val all = lines
        val at = all.indexOfFirst { it.clientKey == line.clientKey }
        var next = at + move.by
        while (all.getOrNull(next)?.isPicture == true) next += move.by
        val to = all.getOrNull(next)
        return when {
            at == -1 -> false
            to != null -> {
                if (event.type == KeyEventType.KeyDown) {
                    viewModel.focusLine(to.clientKey, landingOffset(move, fields[to.clientKey], to.text.length))
                }
                true
            }
            next < 0 -> {
                if (event.type == KeyEventType.KeyDown) {
                    title.place(title.value.text, landingOffset(move, title, title.value.text.length))
                    runCatching { title.focus.requestFocus() }
                }
                true
            }
            else -> move is CursorMove.ToLine
        }
    }

    fun onTitleKey(event: KeyEvent): Boolean {
        val isEnter = event.key == Key.Enter || event.key == Key.NumPadEnter
        val move = if (isEnter && !event.isCtrlPressed) CursorMove.ToEdge(1) else cursorMove(event, title)?.takeIf { it.by > 0 }
            ?: return false
        val first = lines.firstOrNull { !it.isPicture } ?: return false
        if (event.type == KeyEventType.KeyDown) {
            viewModel.focusLine(first.clientKey, landingOffset(move, fields[first.clientKey], first.text.length))
        }
        return true
    }

    fun typeTitle(next: TextFieldValue) {
        val before = title.value.text
        if (next.text != before && next.text.withoutBreaks() == before.withoutBreaks()) {
            title.place(before, next.selection.end)
            viewModel.focusFirstLine()
            return
        }
        title.type(next)
        viewModel.updateTitle(next.text)
        val kept = viewModel.uiState.value.title
        if (kept != next.text) title.place(kept, minOf(next.selection.end, kept.length))
    }

    fun onShortcut(event: KeyEvent): Boolean {
        val shortcut = event.undoShortcut() ?: return false
        if (event.type == KeyEventType.KeyDown) {
            if (shortcut == UndoShortcut.Undo) undo() else redo()
        }
        return true
    }

    fun toggleChecked(key: Long) {
        viewModel.toggleLineChecked(key)
    }

    var menuKey by mutableStateOf<Long?>(null)

    var menuChoice by mutableStateOf<TextRange?>(null)
        private set
    var changesAllRows by mutableStateOf(false)

    fun changeType(key: Long, lineType: String) {
        val chosen = menuChoice?.takeIf { !changesAllRows }
        if (chosen != null) viewModel.forgetCursor()
        if (!viewModel.setLineType(key, lineType, chosen)) return
        PaperSonarController.show(
            message = resources.getString(R.string.line_now_plain),
            actionLabel = resources.getString(R.string.join_lines),
            onAction = { viewModel.joinPlainLines(key) },
            key = "line-type"
        )
    }

    fun openMenuForCursor() = focusedKey?.let(::openMenu) ?: Unit

    fun openMenu(key: Long) {
        val text = viewModel.lineText(key).orEmpty()
        menuChoice = fields[key]?.value?.selection?.takeIf { focusedKey == key && '\n' in text }
        changesAllRows = false
        menuKey = key
    }

    fun move(key: Long, by: Int) = viewModel.moveLine(key, by)

    fun setIndented(key: Long, isIndented: Boolean) = viewModel.setIndented(key, isIndented)

    fun canMoveIn(key: Long) = viewModel.canMoveIn(key)

    fun delete(key: Long) = viewModel.deleteLine(key)

    fun tapBelow(y: Float) {
        val last = list.layoutInfo.visibleItemsInfo.lastOrNull() ?: return
        if (last.key == KEY_FOOTER && y > last.offset) viewModel.writeAtTheEnd()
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
            if (hidden > 0f) list.animateScrollBy(hidden, PaperMotion.move())
        }
    }

    fun dragOffset(key: Long): Float {
        val row = rowOf(key) ?: return 0f
        return (dragTop - row.offset) * if (droppedKey == key) dropShare else 1f
    }

    fun startDrag(key: Long) {
        val row = rowOf(key) ?: return
        buzz(HapticFeedbackType.LongPress)
        viewModel.beginLineDrag(key)
        dragTop = row.offset.toFloat()
        dragged = 0f
        droppedKey = null
        draggingKey = key
        scope.launch { followFinger(key) }
    }

    fun dragBy(amount: Float) {
        if (draggingKey == null) return
        dragTop += amount
        dragged += amount
    }

    fun endDrag(cancelled: Boolean, speed: Float) {
        val key = draggingKey ?: return
        viewModel.endLineDrag(cancelled)
        buzz(HapticFeedbackType.GestureEnd)
        val way = dragTop - (rowOf(key)?.offset ?: dragTop.toInt())
        dropShare = 1f
        droppedKey = key
        draggingKey = null
        scope.launch {
            val push = if (abs(way) < 1f) 0f else (speed / way).coerceIn(-MAX_PUSH, MAX_PUSH)
            animate(1f, 0f, push, PaperMotion.list()) { value, _ -> if (droppedKey == key) dropShare = value }
            if (droppedKey == key) droppedKey = null
        }
    }

    fun deleteDropped(key: Long) {
        val line = lines.firstOrNull { it.clientKey == key } ?: return
        val picture = line.picture?.let(Picture::read)
        val removed = viewModel.deleteLine(key)
        if (removed.isEmpty()) return
        PaperSonarController.show(
            message = resources.getString(
                when {
                    picture == null -> R.string.line_deleted
                    picture.isVoice -> R.string.voice_deleted
                    picture.isSketch -> R.string.board_deleted
                    else -> R.string.picture_deleted
                }
            ),
            morphIcon = PaperIcons.MorphTrashOpen,
            actionLabel = resources.getString(R.string.undo),
            onAction = {
                if (!viewModel.putLinesBack(removed)) {
                    PaperSonarController.show(resources.getString(R.string.undo_too_late), tone = SonarTone.WARNING)
                }
            },
            key = LINE_DELETED
        )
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
        buzz(HapticFeedbackType.SegmentFrequentTick)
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
            if (DragBin.isOver) continue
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
    val feel = rememberFeel()
    val resources = LocalResources.current
    val density = LocalDensity.current
    return remember(viewModel) {
        with(density) {
            EditorLinesController(viewModel, list, scope, feel, resources, 56.dp.toPx(), 900.dp.toPx(), 28.dp.toPx())
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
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
    val density = LocalDensity.current
    val roomBelow = remember(density) { RoomBelow(with(density) { 32.dp.toPx() }) }
    CompositionLocalProvider(LocalBringIntoViewSpec provides roomBelow) {
        LazyColumn(
            state = controller.list,
            contentPadding = PaddingValues(bottom = 72.dp),
            modifier = Modifier
                .fillMaxSize()
                .then(if (WindowInsets.isImeVisible) Modifier.imeNestedScroll() else Modifier)
                .pointerInput(controller) { detectTapGestures { controller.tapBelow(it.y) } }
                .onPreviewKeyEvent(controller::onShortcut)
        ) {
            item(key = KEY_HEADER, contentType = KEY_HEADER) { header() }
            itemsIndexed(lines, key = { _, line -> line.clientKey }, contentType = { _, _ -> "line" }) { index, line ->
                EditorLineRow(
                    line = line,
                    number = numbers[index],
                    place = stringResource(R.string.item_of, index + 1, lines.size),
                    isOnlyLine = lines.size == 1,
                    isFirst = index == 0,
                    isLast = index == lines.lastIndex,
                    isDragging = controller.draggingKey == line.clientKey,
                    focusAt = if (pendingKey == line.clientKey) state.value.pendingFocusOffset else null,
                    controller = controller
                )
            }
            item(key = KEY_FOOTER, contentType = KEY_FOOTER) { Box(Modifier.animateItem(null, PaperMotion.list(), null)) { footer() } }
        }
    }
}

private class RoomBelow(private val room: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        super.calculateScrollDistance(offset, (size + room).coerceAtMost(maxOf(size, containerSize)), containerSize)
}

internal fun lineNumbers(lines: List<EditableLine>): IntArray = numberLines(lines, { it.lineType }, { it.text }, { it.isIndented })

private fun String.withoutBreaks() = filterNot { it == '\n' || it == '\r' }
