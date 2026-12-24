// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.data.security.BackupCryptoManager
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SonarTone
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class MainBoardUiState(
    val notes: List<NoteWithLines> = emptyList(),
    val trashedNotes: List<NoteWithLines> = emptyList(),
    val folders: List<FolderEntity> = emptyList(),
    val isLoaded: Boolean = false
)

class MainBoardViewModel(
    private val repository: NoteRepository
) : ViewModel() {

    private data class Patch(
        val pinned: Boolean? = null,
        val color: String? = null,
        val hidden: Boolean = false,
        val hiddenInTrash: Boolean = false,
        val moveFolder: Boolean = false,
        val folderId: Long? = null
    )

    private val patches = MutableStateFlow<Map<Long, Patch>>(emptyMap())
    private val localDragOrder = MutableStateFlow<List<NoteWithLines>?>(null)

    private fun patch(ids: Collection<Long>, change: (Patch) -> Patch): Map<Long, Patch> {
        val before = patches.value
        patches.value = before + ids.associateWith { change(before[it] ?: Patch()) }
        return before
    }

    private fun optimistic(
        ids: Collection<Long>,
        change: (Patch) -> Patch,
        work: suspend () -> Unit
    ) {
        patch(ids, change)
        viewModelScope.launch {
            try {
                work()
                kotlinx.coroutines.delay(300)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                PaperSonarController.show("Couldn't save that change", tone = SonarTone.DESTRUCTIVE, key = "board-save-failed")
            } finally {
                patches.value = patches.value - ids.toSet()
            }
        }
    }
    private var lastTrashedNoteId: Long? = null

    init {
        viewModelScope.launch {
            repository.purgeExpiredTrash(FontStyleStore.trashRetentionDays.value.toLong())
            repository.cleanupExpiredDestructNotes()
        }
    }

    private val boardContent: Flow<MainBoardUiState> = combine(
        repository.observeAllNotes(),
        repository.observeTrashedNotes(),
        repository.observeAllFolders(),
        localDragOrder,
        patches
    ) { dbNotes, trashed, folders, dragOverride, pending ->
        val base = dragOverride ?: dbNotes
        MainBoardUiState(
            notes = if (pending.isEmpty()) base else base.mapNotNull { n ->
                val p = pending[n.note.id] ?: return@mapNotNull n
                if (p.hidden) null else n.copy(
                    note = n.note.copy(
                        isPinned = p.pinned ?: n.note.isPinned,
                        colorHex = p.color ?: n.note.colorHex,
                        folderId = if (p.moveFolder) p.folderId else n.note.folderId
                    )
                )
            },
            trashedNotes = if (pending.isEmpty()) trashed else trashed.filterNot { pending[it.note.id]?.hiddenInTrash == true },
            folders = folders,
            isLoaded = true
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<MainBoardUiState> = AppLockSession.isUnlocked.flatMapLatest { unlocked ->
        if (unlocked) boardContent else emptyFlow()
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MainBoardUiState()
    )

    fun createNewNote(folderId: Long? = null, onCreated: (Long) -> Unit) {
        viewModelScope.launch {
            val newId = repository.createNewNote()
            if (folderId != null) {
                repository.setNoteFolder(newId, folderId)
            }
            onCreated(newId)
        }
    }

    fun createFolder(name: String, parentId: Long? = null, onCreated: (Long) -> Unit = {}) {
        viewModelScope.launch {
            val id = repository.createFolder(name, parentId)
            onCreated(id)
        }
    }

    fun renameFolder(folderId: Long, newName: String) {
        viewModelScope.launch {
            repository.renameFolder(folderId, newName)
        }
    }

    fun deleteFolderMoveToRoot(folderId: Long) {
        viewModelScope.launch { repository.deleteFolderMoveToRoot(folderId) }
    }

    fun deleteFolderMoveToParent(folderId: Long) {
        viewModelScope.launch { repository.deleteFolderMoveToParent(folderId) }
    }

    fun deleteFolderAndTrashNotes(folderId: Long) {
        viewModelScope.launch { repository.deleteFolderAndTrashNotes(folderId) }
    }

    fun setNoteFolder(noteId: Long, folderId: Long?) {
        optimistic(listOf(noteId), { it.copy(moveFolder = true, folderId = folderId) }) {
            repository.setNoteFolder(noteId, folderId)
        }
    }

    fun bulkSetNoteFolder(noteIds: Set<Long>, folderId: Long?) {
        if (noteIds.isEmpty()) return
        optimistic(noteIds, { it.copy(moveFolder = true, folderId = folderId) }) {
            repository.bulkSetNoteFolder(noteIds.toList(), folderId)
        }
    }

    fun moveNoteInDrag(fromId: Long, toId: Long) {
        if (fromId == toId) return
        val current = (localDragOrder.value ?: uiState.value.notes).toMutableList()
        val fromIndex = current.indexOfFirst { it.note.id == fromId }
        val toIndex = current.indexOfFirst { it.note.id == toId }
        if (fromIndex == -1 || toIndex == -1) return
        val moved = current.removeAt(fromIndex)
        current.add(toIndex, moved)
        localDragOrder.value = current
    }

    fun commitDragOrder() {
        val reordered = localDragOrder.value ?: return
        viewModelScope.launch {
            repository.updateBoardOrder(reordered.map { it.note.id })
            localDragOrder.value = null
        }
    }

    fun cancelDragOrder() {
        localDragOrder.value = null
    }

    fun bulkSetPinned(noteIds: Set<Long>, isPinned: Boolean) {
        if (noteIds.isEmpty()) return
        optimistic(noteIds, { it.copy(pinned = isPinned) }) {
            repository.bulkSetPinned(noteIds.toList(), isPinned)
        }
    }

    fun bulkUpdateColor(noteIds: Set<Long>, colorHex: String) {
        if (noteIds.isEmpty()) return
        optimistic(noteIds, { it.copy(color = colorHex) }) {
            repository.bulkUpdateColor(noteIds.toList(), colorHex)
        }
    }

    fun bulkMoveToTrash(noteIds: Set<Long>) {
        if (noteIds.isEmpty()) return
        optimistic(noteIds, { it.copy(hidden = true) }) {
            repository.bulkMoveToTrash(noteIds.toList())
        }
    }

    fun bulkRestoreFromTrash(noteIds: List<Long>) {
        if (noteIds.isEmpty()) return
        optimistic(noteIds, { it.copy(hiddenInTrash = true) }) {
            noteIds.forEach { repository.restoreFromTrash(it) }
        }
    }

    fun recordDeletedNote(snapshot: NoteWithLines) {
        lastTrashedNoteId = snapshot.note.id
    }

    fun undoDelete() {
        val noteId = lastTrashedNoteId ?: return
        lastTrashedNoteId = null
        viewModelScope.launch {
            repository.restoreFromTrash(noteId)
        }
    }

    fun restoreFromTrash(noteId: Long) {
        optimistic(listOf(noteId), { it.copy(hiddenInTrash = true) }) {
            repository.restoreFromTrash(noteId)
        }
    }

    fun permanentlyDelete(noteId: Long) {
        optimistic(listOf(noteId), { it.copy(hiddenInTrash = true) }) {
            repository.permanentlyDelete(noteId)
        }
    }

    fun emptyTrash() {
        optimistic(uiState.value.trashedNotes.map { it.note.id }, { it.copy(hiddenInTrash = true) }) {
            repository.emptyTrash()
        }
    }

    fun duplicateNote(noteId: Long, onDuplicated: (Long?) -> Unit = {}) {
        PaperSonarController.show("Duplicating…", tone = SonarTone.LOADING, key = "duplicate-note")
        viewModelScope.launch {
            val newId = runCatching { repository.duplicateNote(noteId) }.getOrElse {
                if (it is CancellationException) throw it
                null
            }
            PaperSonarController.show(
                if (newId != null) "Note duplicated" else "Couldn't duplicate that note",
                tone = if (newId != null) SonarTone.SUCCESS else SonarTone.DESTRUCTIVE,
                key = "duplicate-note"
            )
            onDuplicated(newId)
        }
    }

    suspend fun importPlainOrMarkdownText(
        fileName: String,
        content: String,
        folderId: Long? = null
    ): Long = withContext(Dispatchers.Default) {
        val sanitized = sanitizeImportedText(content)
        val rawLines = sanitized.split('\n').take(MAX_IMPORT_LINES)
        var title = ""
        val bodyLines = mutableListOf<NoteLineEntity>()

        rawLines.forEachIndexed { idx, raw ->
            val trimmed = raw.trimStart()
            if (idx == 0 && trimmed.startsWith("# ")) {
                title = trimmed.removePrefix("# ").trim().take(MAX_IMPORT_TITLE_CHARS)
                return@forEachIndexed
            }
            when {
                trimmed.startsWith("- [x] ", ignoreCase = true) || trimmed.startsWith("* [x] ", ignoreCase = true) -> {
                    bodyLines.add(
                        NoteLineEntity(
                            noteId = 0L,
                            text = trimmed.drop(6),
                            isChecklist = true,
                            isChecked = true,
                            lineOrder = bodyLines.size,
                            lineType = NoteLineEntity.TYPE_CHECKBOX
                        )
                    )
                }
                trimmed.startsWith("- [ ] ") || trimmed.startsWith("* [ ] ") -> {
                    bodyLines.add(
                        NoteLineEntity(
                            noteId = 0L,
                            text = trimmed.drop(6),
                            isChecklist = true,
                            isChecked = false,
                            lineOrder = bodyLines.size,
                            lineType = NoteLineEntity.TYPE_CHECKBOX
                        )
                    )
                }
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                    bodyLines.add(
                        NoteLineEntity(
                            noteId = 0L,
                            text = trimmed.drop(2),
                            isChecklist = false,
                            isChecked = false,
                            lineOrder = bodyLines.size,
                            lineType = NoteLineEntity.TYPE_BULLET
                        )
                    )
                }
                NUMBERED_PREFIX_REGEX.containsMatchIn(trimmed) -> {
                    val itemText = trimmed.replaceFirst(NUMBERED_PREFIX_REGEX, "")
                    bodyLines.add(
                        NoteLineEntity(
                            noteId = 0L,
                            text = itemText,
                            isChecklist = false,
                            isChecked = false,
                            lineOrder = bodyLines.size,
                            lineType = NoteLineEntity.TYPE_NUMBER
                        )
                    )
                }
                else -> {
                    bodyLines.add(
                        NoteLineEntity(
                            noteId = 0L,
                            text = raw,
                            isChecklist = false,
                            isChecked = false,
                            lineOrder = bodyLines.size,
                            lineType = NoteLineEntity.TYPE_TEXT
                        )
                    )
                }
            }
        }

        if (title.isBlank()) {
            title = sanitizeImportedText(fileName)
                .substringAfterLast('/')
                .substringAfterLast('\\')
                .substringBeforeLast('.')
                .replace('_', ' ')
                .replace('-', ' ')
                .trim()
                .take(MAX_IMPORT_TITLE_CHARS)
        }

        val newId = repository.createNewNote()
        if (folderId != null) {
            repository.setNoteFolder(newId, folderId)
        }
        val finalLines = if (bodyLines.isEmpty()) {
            listOf(NoteLineEntity(noteId = newId, text = "", lineOrder = 0))
        } else {
            bodyLines.mapIndexed { i, l -> l.copy(noteId = newId, lineOrder = i) }
        }
        repository.saveNote(
            noteId = newId,
            title = title,
            colorHex = FontStyleStore.defaultNoteColor.value,
            lines = finalLines
        )
        newId
    }

    suspend fun exportAllMarkdownZip(): ByteArray = withContext(Dispatchers.Default) {
        val notes = repository.getAllNotesOnce()
        val folders = repository.getAllFoldersOnce().associateBy { it.id }

        fun folderPathFor(folderId: Long?): String {
            if (folderId == null) return ""
            val f = folders[folderId] ?: return ""
            val safeName = f.name.replace(Regex("[^a-zA-Z0-9._ -]"), "_").trim().ifBlank { "Folder" }
            val parent = f.parentId?.let { folders[it] }
            return if (parent != null) {
                val safeParent = parent.name.replace(Regex("[^a-zA-Z0-9._ -]"), "_").trim().ifBlank { "Folder" }
                "$safeParent/$safeName/"
            } else {
                "$safeName/"
            }
        }

        val baos = ByteArrayOutputStream()
        val usedNames = mutableSetOf<String>()
        ZipOutputStream(baos).use { zos ->
            notes.forEachIndexed { index, item ->
                if (item.hasDecryptError) return@forEachIndexed
                val prefix = folderPathFor(item.note.folderId)
                val baseTitle = item.note.title.trim()
                    .replace(Regex("[^a-zA-Z0-9._ -]"), "_")
                    .trim()
                    .ifBlank { "PaperTab_${index + 1}" }
                    .take(48)
                var entryName = "$prefix$baseTitle.md"
                var suffix = 2
                while (!usedNames.add(entryName)) {
                    entryName = "$prefix${baseTitle}_$suffix.md"
                    suffix++
                }

                val md = buildString {
                    if (item.note.title.isNotBlank()) {
                        append("# ").append(item.note.title.trim()).append("\n\n")
                    }
                    var num = 0
                    item.sortedLines().forEach { line ->
                        when (line.lineType) {
                            NoteLineEntity.TYPE_CHECKBOX -> {
                                num = 0
                                val mark = if (line.isChecked) "x" else " "
                                append("- [").append(mark).append("] ").append(line.text).append('\n')
                            }
                            NoteLineEntity.TYPE_BULLET -> {
                                num = 0
                                append("- ").append(line.text).append('\n')
                            }
                            NoteLineEntity.TYPE_NUMBER -> {
                                num++
                                append(num).append(". ").append(line.text).append('\n')
                            }
                            else -> {
                                num = 0
                                append(line.text).append('\n')
                            }
                        }
                    }
                }
                zos.putNextEntry(ZipEntry(entryName))
                zos.write(md.toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
            }
        }
        baos.toByteArray()
    }

    suspend fun exportEncryptedBackup(passphrase: String): ByteArray {
        val notes = repository.getAllNotesOnce()
        check(notes.none { it.hasDecryptError }) {
            if (notes.any { it.isSealed }) "Locked notes are closed. Verify with your fingerprint or PIN and export again."
            else "Some notes can't be read, so the backup would be incomplete."
        }
        val folders = repository.getAllFoldersOnce()
        val settings = FontStyleStore.exportSettingsDto()
        return withContext(Dispatchers.Default) {
            BackupCryptoManager.encryptBackup(notes, passphrase, folders, settings)
        }
    }

    suspend fun importEncryptedBackup(
        blob: ByteArray,
        passphrase: String,
        skipLocked: Boolean = false
    ): NoteRepository.ImportResult {
        val payload = withContext(Dispatchers.Default) {
            BackupCryptoManager.decryptTypedPassphrase(blob, passphrase)
        }
        return repository.importBackupPayload(payload, skipLocked)
    }

    private fun sanitizeImportedText(input: String): String {
        val sb = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            val code = ch.code
            when {
                ch == '\r' -> {
                    if (i + 1 < input.length && input[i + 1] == '\n') i++
                    sb.append('\n')
                }
                ch == '\n' || ch == '\t' -> sb.append(ch)
                code in 0x00..0x1F || code == 0x7F -> Unit
                code in 0x202A..0x202E || code in 0x2066..0x2069 -> Unit
                else -> sb.append(ch)
            }
            i++
        }
        return sb.toString()
    }

    companion object {
        private const val MAX_IMPORT_LINES = 5000
        private const val MAX_IMPORT_TITLE_CHARS = 500
        private val NUMBERED_PREFIX_REGEX = Regex("^\\d{1,6}\\.\\s+")
    }

    class Factory(private val repository: NoteRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainBoardViewModel(repository) as T
        }
    }
}
