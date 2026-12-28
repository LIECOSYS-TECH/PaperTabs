// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import xyz.liecosys.papertabs.data.isEmptyDocument
import kotlinx.coroutines.NonCancellable
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.PictureStore
import xyz.liecosys.papertabs.data.sketch.SketchFile
import xyz.liecosys.papertabs.data.voice.VoiceFile
import xyz.liecosys.papertabs.data.security.BackupBlob
import xyz.liecosys.papertabs.ui.components.PlainProblem
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.InputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.deleteDocumentIfEmpty
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.data.security.BackupCryptoManager
import xyz.liecosys.papertabs.data.security.BackupPayload
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.security.BackupRecord
import xyz.liecosys.papertabs.ui.theme.FontStyleStore

internal class BackupPreview(
    val notes: Int,
    val folders: Int,
    val missing: Int,
    val hasSettings: Boolean,
    val exportedAt: Long?
)

internal sealed interface BackupStage {
    data object Idle : BackupStage
    class Working(val label: Int) : BackupStage
    data object Ready : BackupStage
    class Opened(val preview: BackupPreview) : BackupStage
    class Restoring(val done: Int, val total: Int) : BackupStage
    class Failed(val problem: Throwable) : BackupStage
    data object Kept : BackupStage
    data object Done : BackupStage
}

internal class BackupTransfer(private val repository: NoteRepository, private val scope: CoroutineScope) {
    private val _stage = MutableStateFlow<BackupStage>(BackupStage.Idle)
    val stage: StateFlow<BackupStage> = _stage.asStateFlow()

    private class Sealed(val head: ByteArray, val blobs: List<BackupBlob>)

    private var ready: Sealed? = null
    private var opened: BackupPayload? = null
    private val dropOpened: () -> Boolean = {
        if (_stage.value is BackupStage.Opened || _stage.value == BackupStage.Kept) reset()
        false
    }

    init {
        AppLockSession.addNoteHolder(dropOpened)
    }

    fun close() {
        AppLockSession.removeNoteHolder(dropOpened)
        reset()
    }

    fun reset() {
        ready = null
        opened = null
        _stage.value = BackupStage.Idle
    }

    fun settle() {
        _stage.value = if (opened == null) BackupStage.Idle else BackupStage.Kept
    }

    private suspend fun attempt(work: suspend () -> Unit): Throwable? = try {
        work()
        null
    } catch (e: CancellationException) {
        throw e
    } catch (_: OutOfMemoryError) {
        PlainProblem(repository.text(R.string.backup_too_big))
    } catch (e: Exception) {
        e
    }

    suspend fun pictureBytes(): Long = withContext(Dispatchers.IO) {
        repository.pictureBlobs().sumOf { repository.pictures.file(it).length() }
    }

    fun prepare(passphrase: String, withPictures: Boolean = true) {
        _stage.value = BackupStage.Working(R.string.backup_encrypting)
        scope.launch {
            val problem = attempt { ready = encrypted(passphrase, withPictures) }
            _stage.value = if (problem == null) BackupStage.Ready else BackupStage.Failed(problem)
        }
    }

    private suspend fun encrypted(passphrase: String, withPictures: Boolean): Sealed {
        val notes = repository.getAllNotesOnce()
        if (notes.any { it.hasLostText }) {
            throw PlainProblem(repository.text(if (notes.any { it.isSealed }) R.string.backup_locked_closed else R.string.backup_unreadable))
        }
        val folders = repository.getAllFoldersOnce()
        val settings = FontStyleStore.exportSettingsDto()
        val blobs = if (withPictures) withContext(Dispatchers.IO) { blobsOf(notes) } else emptyList()
        return withContext(Dispatchers.Default) {
            Sealed(BackupCryptoManager.encryptBackup(notes, passphrase, folders, settings, blobs), blobs)
        }
    }

    private fun blobsOf(notes: List<NoteWithLines>): List<BackupBlob> {
        val pictures = notes.flatMap { it.lines }.mapNotNull { line -> line.picture?.let(Picture::read) }.distinctBy { it.blob }
        if (pictures.sumOf { repository.pictures.file(it.blob).length() } > BackupCryptoManager.LARGEST_PICTURES) {
            throw PlainProblem(repository.text(R.string.backup_pictures_too_big))
        }
        return pictures.map { picture ->
            val plain = if (picture.isVoice) null else repository.pictures.read(picture)
            val isReadable = if (picture.isVoice) VoiceFile.isFine(repository.pictures.file(picture.blob)) else plain != null
            val isNewSketch = picture.isSketch && plain != null && SketchFile.isNew(plain)
            plain?.fill(0)
            if (!isReadable) throw PlainProblem(repository.text(R.string.backup_picture_unreadable))
            val file = repository.pictures.file(picture.blob)
            BackupBlob(picture.blob, file.length(), PictureStore.hex(file.inputStream().use(::sha256)), isNewSketch)
        }
    }

    fun save(context: Context, uri: Uri) {
        val sealed = ready
        ready = null
        if (sealed == null) {
            scope.launch(Dispatchers.IO) { deleteDocumentIfEmpty(context, uri) }
            _stage.value = BackupStage.Failed(PlainProblem(repository.text(R.string.backup_not_saved)))
            tell(R.string.backup_not_saved, SonarTone.WARNING)
            return
        }
        _stage.value = BackupStage.Working(R.string.backup_saving)
        BackupWork.start(context, uri) {
            val isNewFile = withContext(Dispatchers.IO) { isEmptyDocument(context, uri) }
            val problem = attempt { withContext(Dispatchers.IO) { writeAndCompare(context, uri, sealed) } }
            if (problem == null) {
                BackupRecord.save(context)
                _stage.value = BackupStage.Done
                tell(R.string.backup_saved, SonarTone.SUCCESS)
            } else {
                if (isNewFile) withContext(Dispatchers.IO) {
                    runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
                }
                val said = if (isNewFile) R.string.backup_not_saved else R.string.backup_file_damaged
                _stage.value = BackupStage.Failed(PlainProblem(repository.text(said), problem))
                tell(said, SonarTone.WARNING)
            }
        }
    }

    private fun writeAndCompare(context: Context, uri: Uri, sealed: Sealed) {
        val resolver = context.contentResolver
        val digest = MessageDigest.getInstance("SHA-256")
        resolver.openOutputStream(uri, "wt")?.use { out ->
            out.write(sealed.head)
            digest.update(sealed.head)
            sealed.blobs.forEach { blob ->
                repository.pictures.file(blob.blob).inputStream().use { PictureStore.copy(it, out, blob.size, digest) }
            }
        } ?: error("no stream")
        val written = resolver.openInputStream(uri)?.use(::sha256) ?: error("no stream")
        check(written.contentEquals(digest.digest())) { "the file differs" }
    }

    fun open(context: Context, uri: Uri, passphrase: String) {
        _stage.value = BackupStage.Working(R.string.backup_opening)
        BackupWork.start(context, uri) {
            var preview: BackupPreview? = null
            val problem = attempt {
                val payload = read(context, uri, passphrase)
                opened = payload
                preview = BackupPreview(
                    notes = payload.notes.size,
                    folders = payload.folders.size,
                    missing = repository.countMissing(payload),
                    hasSettings = payload.settings != null,
                    exportedAt = payload.exportedAt
                )
            }
            _stage.value = preview?.let { BackupStage.Opened(it) } ?: BackupStage.Failed(checkNotNull(problem))
        }
    }

    private suspend fun read(context: Context, uri: Uri, passphrase: String): BackupPayload {
        val head = withContext(Dispatchers.IO) {
            val input = context.contentResolver.openInputStream(uri) ?: error(repository.text(R.string.file_unreadable))
            input.use { checkNotNull(BackupCryptoManager.readHead(it)) { repository.text(R.string.backup_too_big) } }
        }
        return withContext(Dispatchers.Default) { BackupCryptoManager.decryptTypedPassphrase(head, passphrase) }
    }

    private suspend fun bringPictures(context: Context, uri: Uri, payload: BackupPayload) = withContext(Dispatchers.IO) {
        if (payload.pictures.isEmpty()) return@withContext
        val input = context.contentResolver.openInputStream(uri) ?: error(repository.text(R.string.file_unreadable))
        input.buffered().use { from ->
            checkNotNull(BackupCryptoManager.readHead(from))
            payload.pictures.forEach { repository.pictures.put(it.blob, from, it.size, it.sha256) }
        }
    }

    fun restore(context: Context, uri: Uri, passphrase: String, choice: RestoreChoice) {
        val total = opened?.notes?.size ?: 0
        _stage.value = BackupStage.Restoring(0, total)
        BackupWork.start(context, uri) {
            val problem = attempt {
                val payload = opened ?: read(context, uri, passphrase).also { opened = it }
                val result = try {
                    bringPictures(context, uri, payload)
                    repository.importBackupPayload(payload, choice) { done, all ->
                        _stage.value = BackupStage.Restoring(done, all)
                    }
                } finally {
                    withContext(NonCancellable) { repository.forgetPictures(payload.pictures.map { it.blob }) }
                }
                opened = null
                PaperSonarController.show(
                    message = restoreMessage(context.resources, result),
                    tone = if (result.lockedLeftOut > 0) SonarTone.WARNING else SonarTone.SUCCESS,
                    morphIcon = PaperIcons.MorphBackup
                )
            }
            _stage.value = if (problem == null) BackupStage.Done else BackupStage.Failed(problem)
        }
    }

    private fun tell(message: Int, tone: SonarTone) =
        PaperSonarController.show(message = repository.text(message), tone = tone, morphIcon = PaperIcons.MorphBackup)
}

private fun sha256(input: InputStream): ByteArray {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(64 * 1024)
    DigestInputStream(input, digest).use { while (it.read(buffer) != -1) Unit }
    return digest.digest()
}

internal fun isBackupFile(context: Context, uri: Uri): Boolean = runCatching {
    context.contentResolver.openInputStream(uri)?.use { BackupCryptoManager.startsLikeBackup(it.readNBytes(BackupCryptoManager.HEADER_BYTES)) }
}.getOrNull() == true
