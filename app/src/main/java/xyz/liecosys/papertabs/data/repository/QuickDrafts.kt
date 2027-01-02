// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.repository

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import xyz.liecosys.papertabs.data.local.NoteDao
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.QuickCaptureDraftEntity
import xyz.liecosys.papertabs.data.security.DecryptResult
import xyz.liecosys.papertabs.data.security.NoteCryptoVault

data class QuickDraft(
    val title: String,
    val colorHex: String,
    val listMode: String,
    val lines: List<QuickCaptureLineInput>
) {
    val isBlank: Boolean
        get() = title.isBlank() && lines.all { it.text.isBlank() }
}

class StoredDraft(val id: Int, val draft: QuickDraft)

class QuickDrafts(private val noteDao: NoteDao, private val appContext: Context) {
    private val lock = Mutex()
    private val vault: NoteCryptoVault by lazy { NoteCryptoVault.getInstance(appContext) }

    private fun aad(id: Int) = "draft:$id:text"

    suspend fun exists(exceptId: Int?): Boolean = withContext(Dispatchers.IO) { noteDao.hasDraft(exceptId ?: 0) }

    suspend fun latest(exceptId: Int?): StoredDraft? = withContext(Dispatchers.Default) {
        lock.withLock {
            val row = noteDao.getLatestDraft(exceptId ?: 0) ?: return@withLock null
            val text = vault.decryptChecked(row.text, aad(row.id)) as? DecryptResult.Success ?: return@withLock null
            StoredDraft(row.id, read(text.text, row.colorHex))
        }
    }

    suspend fun save(id: Int?, draft: QuickDraft): Int = withContext(Dispatchers.Default) {
        lock.withLock {
            val rowId = id ?: noteDao.getNextDraftId()
            noteDao.saveDraft(
                QuickCaptureDraftEntity(
                    id = rowId,
                    text = vault.encrypt(write(draft), aad(rowId)),
                    colorHex = draft.colorHex,
                    savedAt = System.currentTimeMillis()
                )
            )
            rowId
        }
    }

    suspend fun delete(id: Int) = withContext(Dispatchers.IO) {
        lock.withLock { noteDao.deleteDraft(id) }
    }

    private fun write(draft: QuickDraft): String = JSONObject()
        .put("title", draft.title)
        .put("mode", draft.listMode)
        .put(
            "lines",
            JSONArray().apply {
                draft.lines.forEach { line ->
                    put(JSONObject().put("text", line.text).put("type", line.lineType).put("done", line.isChecked).put("in", line.isIndented))
                }
            }
        )
        .toString()

    private fun read(json: String, colorHex: String): QuickDraft {
        val root = JSONObject(json)
        val lines = root.getJSONArray("lines")
        return QuickDraft(
            title = root.getString("title"),
            colorHex = colorHex,
            listMode = root.optString("mode", NoteLineEntity.TYPE_TEXT),
            lines = List(lines.length()) { index ->
                val line = lines.getJSONObject(index)
                QuickCaptureLineInput(
                    text = line.getString("text"),
                    lineType = line.getString("type"),
                    isChecked = line.getBoolean("done"),
                    isIndented = line.optBoolean("in")
                )
            }
        )
    }
}
