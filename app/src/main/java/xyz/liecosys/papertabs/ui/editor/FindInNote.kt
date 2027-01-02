// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.foldForSearch
import xyz.liecosys.papertabs.data.searchWords
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperKeyboard
import xyz.liecosys.papertabs.ui.components.PaperRoundButton
import xyz.liecosys.papertabs.ui.components.SpokenField
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.brandTyping
import xyz.liecosys.papertabs.ui.components.paperBarSurface
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.theme.written

internal data class FindMatch(val key: Long?, val start: Int, val end: Int)

internal fun findMatches(title: String, lines: List<Pair<Long, String>>, query: String): List<FindMatch> {
    val whole = foldForSearch(query.trim()).folded
    if (whole.isEmpty()) return emptyList()
    val texts = (listOf<Pair<Long?, String>>(null to title) + lines).map { (key, text) -> key to foldForSearch(text) }
    fun find(words: List<String>) = texts.flatMap { (key, text) -> text.ranges(words).map { FindMatch(key, it.first, it.last + 1) } }
    find(listOf(whole)).ifEmpty { null }?.let { return it }
    val words = searchWords(query)
    val hasAll = words.size > 1 && words.all { word -> texts.any { (_, text) -> word in text.folded } }
    return if (hasAll) find(words) else emptyList()
}

@Stable
internal class FindState {
    var isOpen by mutableStateOf(false)
        private set
    var query by mutableStateOf("")
        private set
    private var at by mutableIntStateOf(0)
    var matches by mutableStateOf(emptyList<FindMatch>())
    var moves by mutableIntStateOf(0)
        private set
    val current: FindMatch? get() = matches.getOrNull(position)
    val position: Int get() = at.coerceIn(0, (matches.size - 1).coerceAtLeast(0))

    var isFromSearch by mutableStateOf(false)
        private set

    fun open(words: String = "") {
        query = words
        at = 0
        isFromSearch = words.isNotEmpty()
        isOpen = true
        if (isFromSearch) moves++
    }

    fun close() {
        isOpen = false
        matches = emptyList()
    }

    fun search(next: String) {
        query = next
        at = 0
        isFromSearch = false
        moves++
    }

    fun step(by: Int) {
        if (matches.isEmpty()) return
        at = (position + by + matches.size) % matches.size
        moves++
    }
}

@Composable
internal fun FindBar(state: FindState) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (!state.isFromSearch) runCatching { focus.requestFocus() } }
    val label = stringResource(R.string.find_in_note)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PaperTokens.Space2, vertical = PaperTokens.Space1)
            .paperBarSurface(CircleShape)
            .height(PaperTokens.Touch)
            .padding(start = PaperTokens.Space4),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (state.query.isEmpty()) {
                Text(label, style = MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.MutedOliveTaupe), maxLines = 1)
            }
            PaperKeyboard {
                BasicTextField(
                    value = state.query,
                    onValueChange = state::search,
                    visualTransformation = brandTyping(),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.written(),
                    cursorBrush = SolidColor(PaperPalette.PrimaryInk),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { state.step(1) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    decorationBox = { SpokenField(label, it) }
                )
            }
        }
        if (state.query.isNotEmpty()) {
            Text(
                text = if (state.matches.isEmpty()) {
                    stringResource(R.string.no_matches)
                } else {
                    stringResource(R.string.match_position, state.position + 1, state.matches.size)
                },
                style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.MutedOliveTaupe),
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        PaperRoundButton(PaperIcons.MorphArrowUp, stringResource(R.string.previous_match), { state.step(-1) })
        PaperRoundButton(PaperIcons.MorphArrowDown, stringResource(R.string.next_match), { state.step(1) })
        PaperRoundButton(PaperIcons.MorphCloseX, stringResource(R.string.close_find), state::close)
    }
}
