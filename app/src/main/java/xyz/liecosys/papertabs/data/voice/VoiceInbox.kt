// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.voice

import android.content.Context
import android.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.repository.addVoice
import xyz.liecosys.papertabs.data.repository.forgetPictures
import xyz.liecosys.papertabs.data.repository.hasPicture
import xyz.liecosys.papertabs.data.repository.wasBurned
import xyz.liecosys.papertabs.data.security.DecryptResult
import xyz.liecosys.papertabs.data.security.NoteCryptoVault
import xyz.liecosys.papertabs.data.security.VaultInitState
import xyz.liecosys.papertabs.ui.components.PaperSonarController

internal interface VoiceHolder {
    fun take(written: String, replaces: String?): Boolean
    fun has(blob: String): Boolean
}

internal object VoiceInbox {
    private const val PREFS = "papertabs_voice_waiting"
    private const val LOCKED = "L"
    private val turn = Mutex()
    private val holders = CopyOnWriteArrayList<Pair<Long, VoiceHolder>>()

    fun hold(noteId: Long, holder: VoiceHolder): () -> Unit {
        val entry = noteId to holder
        holders += entry
        return { holders -= entry }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun blobs(context: Context): Set<String> = prefs(context).all.keys.toSet()

    private class Waiting(val noteId: Long, val replaces: String?, val wasLocked: Boolean, val sealed: String)

    private fun waiting(value: Any?): Waiting? {
        val (head, sealed) = (value as? String)?.split('|', limit = 2)?.takeIf { it.size == 2 } ?: return null
        val parts = head.split(',')
        return Waiting(parts[0].toLongOrNull() ?: return null, parts.getOrNull(1)?.ifEmpty { null }, parts.getOrNull(2) == LOCKED, sealed)
    }

    fun isWaitingFor(context: Context, noteId: Long): Boolean = noteId in notes(context)

    fun notes(context: Context): Set<Long> = prefs(context).all.values.mapNotNullTo(HashSet()) { waiting(it)?.noteId }

    fun isHeld(noteId: Long, except: VoiceHolder): Boolean = holders.any { it.first == noteId && it.second !== except }

    fun dropFor(context: Context, noteId: Long): List<String> {
        val gone = prefs(context).all.filterValues { waiting(it)?.noteId == noteId }.keys.toList()
        if (gone.isNotEmpty()) prefs(context).edit().apply { gone.forEach(::remove) }.commit()
        return gone
    }

    fun keep(context: Context, noteId: Long, written: String, replaces: String? = null) {
        val picture = Picture.read(written) ?: return
        val sealed = NoteCryptoVault.getInstance(context).encrypt(written, "voice:${picture.blob}")
        val repository = (context.applicationContext as PaperTabsApp).repository
        val isLocked = runCatching { runBlocking { repository.lockOf(noteId) } }.getOrNull()
            ?: (waiting(prefs(context).all[picture.blob])?.wasLocked == true)
        prefs(context).edit().putString(picture.blob, "$noteId,${replaces.orEmpty()},${if (isLocked) LOCKED else ""}|$sealed").commit()
    }

    fun drop(context: Context, blob: String) {
        prefs(context).edit().remove(blob).commit()
    }

    fun deliver(app: PaperTabsApp, saysWaiting: Boolean = false) {
        app.repository.saves.begin()
        app.appScope.launch {
            try {
                deliverNow(app, saysWaiting)
            } catch (problem: CancellationException) {
                throw problem
            } catch (problem: Exception) {
                if (saysWaiting) PaperSonarController.show(app.getString(R.string.voice_waits_for_unlock), key = "voice-waits")
            } finally {
                app.repository.saves.end()
            }
        }
    }

    suspend fun deliverNow(app: PaperTabsApp, saysWaiting: Boolean = false) {
        if (app.awaitVault() != VaultInitState.Ready) return
        turn.withLock {
            val vault = NoteCryptoVault.getInstance(app)
            prefs(app).all.entries.sortedBy { app.repository.pictures.file(it.key).lastModified() }.forEach { (blob, value) ->
                if (blob == VoiceRecorder.live.value?.blob) return@forEach
                val waiting = waiting(value) ?: return@forEach
                val noteId = waiting.noteId
                if (app.repository.wasBurned(noteId)) return@forEach throwAway(app, blob)
                val replaces = waiting.replaces
                val written = (vault.decryptChecked(waiting.sealed, "voice:$blob") as? DecryptResult.Success)?.text ?: return@forEach
                val picture = recovered(app, written) ?: return@forEach drop(app, blob)
                val whole = picture.write()
                val holder = holders.lastOrNull { it.first == noteId }?.second
                val isTaken = if (holder != null) {
                    withContext(Dispatchers.Main) { holder.take(whole, replaces) }
                } else {
                    runCatching { app.repository.addVoice(noteId, whole, replaces, waiting.wasLocked) }.getOrDefault(false)
                }
                if (isTaken && holder != null) {
                    app.appScope.launch { runCatching { dropWhenSaved(app, blob, holder) } }
                } else if (isTaken) {
                    throwAway(app, blob)
                } else if (saysWaiting) PaperSonarController.show(app.getString(
                    if (picture.voice == null) R.string.picture_waits_for_unlock else R.string.voice_waits_for_unlock
                ), key = "voice-waits")
            }
        }
    }

    private suspend fun throwAway(app: PaperTabsApp, blob: String) {
        drop(app, blob)
        app.repository.forgetPictures(listOf(blob))
    }

    private suspend fun dropWhenSaved(app: PaperTabsApp, blob: String, holder: VoiceHolder) {
        repeat(150) {
            if (app.repository.hasPicture(blob)) return drop(app, blob)
            val isRemoved = holders.any { it.second === holder } && !withContext(Dispatchers.Main) { holder.has(blob) }
            if (isRemoved) return drop(app, blob)
            delay(200)
        }
    }

    private fun recovered(app: PaperTabsApp, written: String): Picture? {
        val picture = Picture.read(written) ?: return null
        val info = picture.voice ?: return picture.takeIf { app.repository.pictures.file(it.blob).exists() }
        val key = Base64.decode(picture.key, Base64.NO_WRAP)
        val file = VoiceFile(app.repository.pictures, picture.blob, key)
        val frames = runCatching { file.frameCount() }.getOrDefault(0L)
        key.fill(0)
        if (frames == 0L) return null
        return picture.copy(bytes = file.length(), voice = info.copy(durationMs = millisOf(frames)))
    }
}
