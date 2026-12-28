// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import xyz.liecosys.papertabs.ui.sketch.drawingProblem
import xyz.liecosys.papertabs.ui.components.SonarTone
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.layout.LayoutCoordinates
import xyz.liecosys.papertabs.ui.components.binnable
import xyz.liecosys.papertabs.ui.components.DragBin
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.liecosys.papertabs.ui.voice.VoiceTile
import xyz.liecosys.papertabs.data.voice.lengthText
import xyz.liecosys.papertabs.data.voice.VoicePlayer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.ui.pictures.rememberPicture
import xyz.liecosys.papertabs.ui.components.paperPress
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.imeNestedScroll
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.WindowInsets
import xyz.liecosys.papertabs.ui.components.rememberStrike
import xyz.liecosys.papertabs.ui.components.rememberFeel
import xyz.liecosys.papertabs.ui.components.Feel
import androidx.compose.ui.draw.clip
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.brandTyping
import xyz.liecosys.papertabs.ui.components.SpokenField
import xyz.liecosys.papertabs.ui.components.LineDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import android.content.res.Resources
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.material3.MaterialTheme
import xyz.liecosys.papertabs.ui.components.Text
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.numberLines
import xyz.liecosys.papertabs.ui.components.CursorKeeper
import xyz.liecosys.papertabs.ui.components.PaperCheckbox
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperKeyboard
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.awaitHold
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.theme.written

internal const val LINE_DELETED = "line-deleted"
private const val ITEMS_ABOVE_LINES = 1
private const val MIN_EDGE_SPEED = 0.25f
private const val KEY_HEADER = "header"
private const val KEY_FOOTER = "footer"
internal val PageMargin = 12.dp
private val HandleWidth = 40.dp
private val BoxInset = 10.dp
private val MarkSlot = 24.dp
internal val TextEdge = HandleWidth + BoxInset
private val LineShape = RoundedCornerShape(PaperTokens.CornerMedium)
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
        if (viewModel.type(key, field, next)) bringBack(key)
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
                if (event.type == KeyEventType.KeyDown) viewModel.focusLine(to.clientKey, landingOffset(move, fields[to.clientKey], to.text.length))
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
        val move = if (isEnter && !event.isCtrlPressed) CursorMove.ToEdge(1) else cursorMove(event, title)?.takeIf { it.by > 0 } ?: return false
        val first = lines.firstOrNull { !it.isPicture } ?: return false
        if (event.type == KeyEventType.KeyDown) viewModel.focusLine(first.clientKey, landingOffset(move, fields[first.clientKey], first.text.length))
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

    fun changeType(key: Long, lineType: String) {
        if (!viewModel.setLineType(key, lineType)) return
        PaperSonarController.show(
            message = resources.getString(R.string.line_now_plain),
            actionLabel = resources.getString(R.string.join_lines),
            onAction = { viewModel.joinPlainLines(key) },
            key = "line-type"
        )
    }

    fun openMenuForCursor() {
        menuKey = focusedKey
    }

    fun move(key: Long, by: Int) = viewModel.moveLine(key, by)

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
        viewModel.beginLineDrag()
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
            onAction = { if (!viewModel.putLinesBack(removed)) PaperSonarController.show(resources.getString(R.string.undo_too_late), tone = SonarTone.WARNING) },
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

internal fun lineNumbers(lines: List<EditableLine>): IntArray = numberLines(lines, { it.lineType }, { it.text })

@Composable
private fun LazyItemScope.EditorLineRow(
    line: EditableLine,
    number: Int,
    place: String,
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
    val isLifted = isDragging || controller.droppedKey == key
    if (isFocused || isLifted) {
        DisposableEffect(container) {
            val pinned = container?.pin()
            onDispose { pinned?.release() }
        }
    }
    val scale by animateFloatAsState(
        targetValue = if (isDragging) 1.015f else 1f,
        animationSpec = PaperMotion.move(),
        label = "lineScale"
    )

    val spans = rememberSpans(line.text)
    val matches by remember(key) { derivedStateOf { controller.find.matches.filter { it.key == key } } }
    val activeMatch by remember(key) { derivedStateOf { controller.find.current?.takeIf { it.key == key } } }
    val reveal = remember { BringIntoViewRequester() }
    LaunchedEffect(activeMatch, controller.find.moves) {
        val match = activeMatch ?: return@LaunchedEffect
        withFrameNanos { }
        val drawn = field.layout ?: return@LaunchedEffect
        if (match.end <= drawn.layoutInput.text.length) reveal.bringIntoView(drawn.getBoundingBox(match.start))
    }
    val isSketch = remember(line.picture) { line.isSketch }
    val isVoice = remember(line.picture) { line.picture?.let(Picture::read)?.isVoice == true }
    val openPicture = stringResource(if (isSketch) R.string.open_drawing else R.string.open_picture)
    val openWords = spans.map { stringResource(R.string.open_named, it.text) }
    val canMove = !isOnlyLine
    val moveUp = stringResource(R.string.move_up)
    val moveDown = stringResource(R.string.move_down)
    val lineType = stringResource(R.string.line_type)
    val deleteLine = stringResource(R.string.delete_line)
    val actions = Modifier.semantics {
        customActions = (if (line.isPicture && !isVoice) listOf(CustomAccessibilityAction(openPicture) { controller.view(key); true }) else emptyList()) + spans.mapIndexed { at, span ->
            CustomAccessibilityAction(openWords[at]) { controller.tapped = TappedSpan(span, key); true }
        } + listOfNotNull(
            if (canMove) CustomAccessibilityAction(moveUp) { controller.move(key, -1); true } else null,
            if (canMove) CustomAccessibilityAction(moveDown) { controller.move(key, 1); true } else null,
            if (line.isPicture) null else CustomAccessibilityAction(lineType) { controller.menuKey = key; true },
            CustomAccessibilityAction(deleteLine) { controller.delete(key); true }
        )
    }
    val binId = remember(key) { "line:$key" }
    val handle = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val hasHandle = canMove || line.isPicture
    val canDrag by rememberUpdatedState(hasHandle)
    val lift by animateDpAsState(if (isDragging) 6.dp else 0.dp, PaperMotion.move(), label = "lineLift")
    val arrival = remember { Animatable(if (line.dbId == 0L && focusAt == null) 0f else 1f) }
    LaunchedEffect(Unit) { arrival.animateTo(1f, PaperMotion.fade()) }
    Box(
        modifier = Modifier
            .then(if (isLifted) Modifier else Modifier.animateItem(null, PaperMotion.list(), PaperMotion.fade()))
            .zIndex(if (isLifted) 1f else 0f)
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = arrival.value
                if (isLifted) translationY = controller.dragOffset(key)
            }
            .binnable(binId)
    ) {
        LineDirection(line.text) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = HandleWidth, end = PageMargin)
                    .shadow(lift, LineShape)
                    .clip(LineShape)
                    .background(if (isLifted) PaperPalette.SurfaceCard else PaperPalette.NoteWell)
                    .drawBehind { if (controller.flashingKey == key) drawRect(PaperPalette.AccentTint.copy(alpha = controller.flash.value)) }
                    .padding(horizontal = BoxInset, vertical = 8.dp),
                verticalAlignment = Alignment.Top
            ) {
                LineMark(line, number, onToggle = { controller.toggleChecked(key) })
                val voice = remember(line.picture) { line.picture?.let(Picture::read)?.takeIf { it.isVoice } }
                if (voice != null) {
                    controller.voiceTile(voice, key, Modifier.weight(1f).then(actions))
                } else if (line.picture != null) {
                    PictureTile(line.picture, key, controller, Modifier.weight(1f).then(actions))
                } else Box(modifier = Modifier.weight(1f).alignByBaseline(), contentAlignment = Alignment.CenterStart) {
                    if (isOnlyLine && line.text.isEmpty()) {
                        Text(
                            text = stringResource(R.string.write_a_note),
                            style = MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.TitlePlaceholderInk).written()
                        )
                    }
                    val strike = rememberStrike(line.isChecklist && line.isChecked)
                    PaperKeyboard(onBackspaceAtStart = { controller.backspaceAtStart(key, field) }) {
                        BasicTextField(
                            value = shown,
                            visualTransformation = noteTyping(spans, matches, activeMatch),
                            onValueChange = { controller.type(key, field, it) },
                            onTextLayout = {
                                field.layout = it
                                strike.onLayout(it)
                            },
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = strike.color).written(),
                            cursorBrush = SolidColor(PaperPalette.PrimaryInk),
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(strike.line)
                                .then(actions)
                                .bringIntoViewRequester(reveal)
                                .tapOnSpan(spans, { field.layout }) { controller.tapped = TappedSpan(it, key) }
                                .focusRequester(field.focus)
                                .onFocusChanged {
                                    isFocused = it.isFocused
                                    if (it.isFocused) {
                                        controller.focusedKey = key
                                    } else if (controller.focusedKey == key) {
                                        controller.focusedKey = null
                                    }
                                }
                                .onPreviewKeyEvent { controller.onKey(line, field, it) },
                            decorationBox = { SpokenField(place, it) }
                        )
                    }
                }
                if (line.picture == null) line.uuid?.let { controller.momentChip(it) }
            }
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .wrapContentWidth(Alignment.Start)
                .width(HandleWidth)
                .onGloballyPositioned { handle[0] = it }
                .pointerInput(key) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        awaitHold(down) ?: return@awaitEachGesture
                        if (!canDrag) return@awaitEachGesture
                        controller.startDrag(key)
                        DragBin.lift(binId)
                        var finished = false
                        val speed = VelocityTracker()
                        var way = 0f
                        try {
                            finished = verticalDrag(down.id) { change ->
                                val by = change.positionChange().y
                                way += by
                                speed.addPosition(change.uptimeMillis, Offset(0f, way))
                                controller.dragBy(by)
                                handle[0]?.takeIf { it.isAttached }?.let { DragBin.move(it.localToRoot(change.position)) }
                                change.consume()
                            }
                        } finally {
                            val isBinned = DragBin.drop(finished) { controller.deleteDropped(key) }
                            controller.endDrag(cancelled = !finished || isBinned, speed = speed.calculateVelocity().y)
                        }
                    }
                }
        ) {
            if (hasHandle) {
                Box(
                    modifier = Modifier.padding(start = 6.dp, top = 8.dp).fillMaxWidth().height(firstRow()),
                    contentAlignment = Alignment.Center
                ) {
                    MorphIcon(
                        icon = PaperIcons.MorphDrag,
                        contentDescription = stringResource(if (isVoice) R.string.reorder_voice else if (isSketch) R.string.reorder_drawing else if (line.isPicture) R.string.reorder_picture else R.string.reorder_line),
                        tint = if (isDragging) PaperPalette.PrimaryInk else PaperPalette.MutedOliveTaupe,
                        modifier = Modifier.size(PaperTokens.IconMedium)
                    )
                }
            }
        }
        LaunchedEffect(focusAt) {
            if (focusAt != null) controller.landFocus(key, field)
        }
    }
}

@Composable
private fun PictureTile(written: String, key: Long, controller: EditorLinesController, modifier: Modifier) {
    val picture = remember(written) { Picture.read(written) }
    if (picture == null) {
        Text(stringResource(R.string.picture_unreadable), modifier = modifier)
        return
    }
    val side = LocalWindowInfo.current.containerSize.width
    val loaded = rememberPicture(controller.store, picture, side)
    val description = stringResource(if (picture.isSketch) R.string.drawing_board else R.string.picture)
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .heightIn(max = 360.dp)
                .aspectRatio(picture.shownWidth.toFloat() / picture.shownHeight)
                .onGloballyPositioned { controller.pictureBounds[key] = it.boundsInRoot() }
                .paperPress { controller.view(key) }
                .clip(LineShape)
                .background(PaperPalette.NoteWell)
                .semantics { contentDescription = description },
            contentAlignment = Alignment.Center
        ) {
            val bitmap = loaded.bitmap
            if (bitmap != null) {
                Image(bitmap.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize())
            } else if (loaded.isMissing) {
                Text(stringResource(loaded.problem?.let { drawingProblem(it, R.string.board_unreadable) } ?: R.string.picture_unreadable), modifier = Modifier.padding(12.dp))
            }
        }
    }
}

@Composable
private fun firstRow(): Dp {
    val density = LocalDensity.current
    val style = MaterialTheme.typography.bodyMedium
    return remember(density, style) { with(density) { style.lineHeight.toDp() } }
}

@Composable
private fun RowScope.LineMark(line: EditableLine, number: Int, onToggle: () -> Unit) {
    Crossfade(
        targetState = line.lineType,
        animationSpec = PaperMotion.fade(),
        label = "lineMark",
        modifier = Modifier.alignBy(FirstBaseline).layout { measurable, constraints ->
            val mark = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
            val width = mark.width
            layout(width, mark.height) { mark.placeRelative(width - mark.width, 0) }
        }
    ) { lineType ->
        when (lineType) {
            NoteLineEntity.TYPE_CHECKBOX -> Box(Modifier.width(MarkSlot).height(firstRow()), contentAlignment = Alignment.CenterStart) {
                PaperCheckbox(
                    checked = line.isChecked,
                    onCheckedChange = onToggle,
                    modifier = Modifier.offset(x = (-3).dp),
                    boxSize = 18.dp,
                    label = line.text.ifBlank { stringResource(R.string.empty_line) }
                )
            }
            NoteLineEntity.TYPE_BULLET -> MarkText("•", MaterialTheme.typography.titleSmall)
            NoteLineEntity.TYPE_NUMBER -> MarkText("$number.", MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.MutedOliveTaupe))
        }
    }
}

private fun String.withoutBreaks() = filterNot { it == '\n' || it == '\r' }

@Composable
private fun MarkText(text: String, style: TextStyle) = Text(
    text = text,
    style = style.written(),
    maxLines = 1,
    softWrap = false,
    textAlign = TextAlign.End,
    modifier = Modifier.widthIn(min = MarkSlot).padding(end = 6.dp)
)
