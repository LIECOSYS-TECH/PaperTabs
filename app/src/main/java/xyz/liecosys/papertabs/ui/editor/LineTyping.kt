// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import xyz.liecosys.papertabs.data.local.NoteLineEntity

private const val FOCUS_TRIES = 10

internal enum class UndoShortcut { Undo, Redo }

internal fun KeyEvent.undoShortcut(): UndoShortcut? = when {
    !isCtrlPressed -> null
    key == Key.Z -> if (isShiftPressed) UndoShortcut.Redo else UndoShortcut.Undo
    key == Key.Y -> UndoShortcut.Redo
    else -> null
}

internal class LineField(text: String) {
    val focus = FocusRequester()
    var value by mutableStateOf(TextFieldValue(text, TextRange(text.length)), neverEqualPolicy())
        private set
    private var drawn: TextFieldValue? = null
    val isSettled get() = drawn === value
    var layout: TextLayoutResult? = null
    private var lastModelText = text
    private val typed = ArrayDeque<String>()

    fun type(next: TextFieldValue) {
        if (next.text != value.text) typed.addLast(next.text)
        value = next
    }

    fun onDrawn(shown: TextFieldValue, modelText: String) {
        drawn = shown
        if (modelText == value.text) typed.clear()
    }

    suspend fun takeFocus(text: String, cursor: Int) {
        place(text, cursor)
        repeat(FOCUS_TRIES) {
            if (runCatching { focus.requestFocus() }.getOrDefault(false)) return
            withFrameNanos { }
        }
    }

    fun place(text: String, cursor: Int) {
        typed.clear()
        value = TextFieldValue(text, TextRange(cursor.coerceIn(0, text.length)))
    }

    fun follow(modelText: String) {
        if (modelText == lastModelText) return
        lastModelText = modelText
        val index = typed.lastIndexOf(modelText)
        if (index >= 0) {
            repeat(index + 1) { typed.removeFirst() }
        } else if (modelText != value.text) {
            place(modelText, modelText.length)
        } else {
            typed.clear()
        }
    }
}

class TypedMark(val key: Long, val text: String, private val rowStart: Int, private val mark: String, val lineType: String) {
    val rest: String get() = text.substring(rowStart + mark.length).substringBefore('\n')
    private var made: List<EditableLine> = emptyList()

    internal fun turn(line: EditableLine, newKey: () -> Long): List<EditableLine> {
        val plain = line.copy(text = text.removeRange(rowStart, rowStart + mark.length))
        return changeRows(plain, rowStart, rowStart, lineType, newKey).lines.also { made = it }
    }

    internal fun bringBack(lines: List<EditableLine>): JoinResult? {
        val at = lines.indexOfFirst { it.clientKey == made.firstOrNull()?.clientKey }
        if (at == -1 || at + made.size > lines.size) return null
        val now = lines.subList(at, at + made.size)
        val isFresh = now.zip(made).all { (a, b) -> a.clientKey == b.clientKey && a.lineType == b.lineType && a.text == b.text }
        val row = now.firstOrNull { it.clientKey == key }
        if (!isFresh || row == null) return null
        val plain = row.copy(text = text, lineType = NoteLineEntity.TYPE_TEXT, isChecked = false)
        return JoinResult(lines.take(at) + plain + lines.drop(at + made.size), key, rowStart + mark.length)
    }
}

private val TYPED_MARKS = mapOf(
    "- " to NoteLineEntity.TYPE_BULLET,
    "* " to NoteLineEntity.TYPE_BULLET,
    "1. " to NoteLineEntity.TYPE_NUMBER,
    "[] " to NoteLineEntity.TYPE_CHECKBOX,
    "[ ] " to NoteLineEntity.TYPE_CHECKBOX
)

internal fun markJustTyped(line: EditableLine, newText: String, caret: Int): TypedMark? {
    if (line.lineType != NoteLineEntity.TYPE_TEXT || caret !in 1..newText.length || newText.length != line.text.length + 1) return null
    val rowStart = newText.lastIndexOf('\n', caret - 1) + 1
    val mark = newText.substring(rowStart, caret)
    val lineType = TYPED_MARKS[mark] ?: return null
    if (newText.removeRange(caret - 1, caret) != line.text) return null
    return TypedMark(line.clientKey, newText, rowStart, mark, lineType)
}

internal interface LineEditor {
    fun line(clientKey: Long): EditableLine?
    fun updateLineText(clientKey: Long, newText: String)
    fun breakListLine(clientKey: Long, newText: String, caret: Int)
    fun pasteMarkedList(clientKey: Long, newText: String, caret: Int): Boolean
    fun isEnterWaiting(clientKey: Long, isSettled: Boolean): Boolean
    fun typeWhileEnterWaits(newText: String, caret: Int, isSettled: Boolean)
    fun backspaceAtLineStart(clientKey: Long, isSettled: Boolean): Boolean
    fun deleteAtLineEnd(clientKey: Long): Boolean
    fun startList(clientKey: Long, typed: TypedMark): Boolean
}

internal fun LineEditor.type(key: Long, field: LineField, next: TextFieldValue): Boolean {
    val line = line(key) ?: return false
    fun placeFromModel() {
        val text = line(key)?.text ?: return
        field.place(text, text.length)
    }
    if (isEnterWaiting(key, field.isSettled)) {
        typeWhileEnterWaits(next.text, next.selection.end, field.isSettled)
        placeFromModel()
        return false
    }
    var typed = next
    if (next.text != line.text && ('\n' in next.text || '\r' in next.text)) {
        val clean = cleanBreaks(next.text, next.selection.end)
        if (line.lineType != NoteLineEntity.TYPE_TEXT) {
            breakListLine(key, clean.text, clean.caret)
            placeFromModel()
            return false
        }
        if (pasteMarkedList(key, clean.text, clean.caret)) {
            placeFromModel()
            return false
        }
        if (clean.text != next.text) typed = TextFieldValue(clean.text, TextRange(clean.caret))
    }
    val before = field.value.text
    val mark = markJustTyped(line, typed.text, typed.selection.end).takeIf { typed.selection.collapsed }
    if (mark != null && startList(key, mark)) {
        field.place(mark.rest, 0)
        return true
    }
    field.type(typed)
    updateLineText(key, typed.text)
    return typed.text != before
}

internal fun LineEditor.onLineKey(line: EditableLine, field: LineField, event: KeyEvent): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val selection = field.value.selection
    return when (event.key) {
        Key.Enter, Key.NumPadEnter ->
            line.lineType != NoteLineEntity.TYPE_TEXT && event.nativeKeyEvent.repeatCount > 0
        Key.Backspace ->
            selection.collapsed && selection.start == 0 && backspaceAtLineStart(line.clientKey, field.isSettled)
        Key.Delete ->
            selection.collapsed && selection.end == field.value.text.length && deleteAtLineEnd(line.clientKey)
        else -> false
    }
}
