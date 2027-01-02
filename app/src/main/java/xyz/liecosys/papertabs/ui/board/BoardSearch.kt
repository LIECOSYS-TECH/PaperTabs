// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import xyz.liecosys.papertabs.data.foldForSearch
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.searchWords

private const val SEARCH_PAUSE_MS = 150L
private const val SHORTEST_KIND = 3

class SearchHits(val query: String, val noteIds: Set<Long>, val isStillLoading: Boolean) {
    companion object {
        val None = SearchHits("", emptySet(), false)
    }
}

internal fun NoteWithLines.isFoundBy(words: List<String>, hideLockedTitles: Boolean, voiceWord: String = ""): Boolean {
    var missing = words
    fun look(text: String): Boolean {
        val folded = foldForSearch(text).folded
        missing = missing.filterNot { it in folded }
        return missing.isEmpty()
    }
    return (!(hideLockedTitles && note.isLocked) && look(note.title)) || (!note.isLocked && (lines.any { look(it.text) } || (voiceWord.begins(missing) && lines.any { it.isVoice })))
}

internal fun String.begins(words: List<String>): Boolean {
    val typed = words.joinToString(" ")
    return typed.length >= SHORTEST_KIND && foldForSearch(this).folded.startsWith(typed)
}

internal val NoteLineEntity.isVoice: Boolean get() = picture?.let(Picture::read)?.isVoice == true

private suspend fun search(query: String, notes: List<NoteWithLines>, hideLockedTitles: Boolean, voiceWord: String): SearchHits {
    val words = searchWords(query)
    if (words.isEmpty()) return SearchHits(query, emptySet(), false)
    val ids = HashSet<Long>()
    notes.forEach { item ->
        currentCoroutineContext().ensureActive()
        if (item.isFoundBy(words, hideLockedTitles, voiceWord)) ids.add(item.note.id)
    }
    return SearchHits(query, ids, notes.any { it.isPreview })
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
internal fun searchHits(
    typed: Flow<String>,
    notes: Flow<List<NoteWithLines>>,
    hideLockedTitles: Flow<Boolean>,
    voiceWord: String = ""
): Flow<SearchHits> {
    val query = typed.map { it.trim() }.distinctUntilChanged().debounce { if (it.isEmpty()) 0L else SEARCH_PAUSE_MS }
    return combine(
        query,
        notes.distinctUntilChanged { old, new -> old === new },
        hideLockedTitles,
        ::Triple
    ).mapLatest { (words, all, hides) ->
        if (words.isEmpty()) SearchHits.None else search(words, all, hides, voiceWord)
    }.flowOn(Dispatchers.Default)
}

data class NoteCounts(val byFolder: Map<Long, Int> = emptyMap(), val unfiled: Int = 0, val withTime: Int = 0) {
    companion object {
        fun of(notes: List<NoteWithLines>, folders: List<FolderEntity>): NoteCounts {
            val parents = folders.associate { it.id to it.parentId }
            val byFolder = HashMap<Long, Int>()
            var unfiled = 0
            var withTime = 0
            notes.forEach { item ->
                val folder = item.note.folderId
                if (folder == null) {
                    unfiled++
                } else {
                    byFolder.merge(folder, 1, Int::plus)
                    parents[folder]?.let { byFolder.merge(it, 1, Int::plus) }
                }
                if (item.note.reminderAt != null || item.note.destructAt != null) withTime++
            }
            return NoteCounts(byFolder, unfiled, withTime)
        }
    }
}
