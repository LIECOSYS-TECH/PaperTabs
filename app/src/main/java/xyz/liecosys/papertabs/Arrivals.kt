// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs

import android.app.Activity
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import kotlinx.coroutines.flow.map
import xyz.liecosys.papertabs.data.sketch.SketchShare
import xyz.liecosys.papertabs.ui.pictures.fromOthers

private const val WAITING_FILE = "waiting_file"
private const val WAITING_PICTURES = "waiting_pictures"
private const val WAITING_AUDIO = "waiting_audio"

@Stable
internal class Arrivals {
    var noteId by mutableStateOf<Long?>(null)
    var backup by mutableStateOf(false)
    var record by mutableStateOf(false)
    var audio by mutableStateOf<List<Uri>>(emptyList())
    var pictures by mutableStateOf<List<Uri>>(emptyList())
    var file by mutableStateOf<Uri?>(null)
    var keepNoteId by mutableStateOf<Long?>(null)
    var keepTime: Long? = null

    fun save(outState: Bundle) {
        noteId?.let { outState.putLong(MainActivity.EXTRA_NOTE_ID, it) }
        keepNoteId?.let { outState.putLong(MainActivity.EXTRA_KEEP_NOTE_ID, it) }
        file?.let { outState.putString(WAITING_FILE, it.toString()) }
        outState.putStringArray(WAITING_PICTURES, pictures.map { it.toString() }.toTypedArray())
        keepTime?.let { outState.putLong(MainActivity.EXTRA_KEEP_TIME, it) }
        outState.putBoolean(MainActivity.EXTRA_BACK_UP, backup)
        outState.putBoolean(MainActivity.EXTRA_RECORD, record)
        outState.putStringArray(WAITING_AUDIO, audio.map { it.toString() }.toTypedArray())
    }

    fun restore(state: Bundle) {
        noteId = state.getLong(MainActivity.EXTRA_NOTE_ID).takeIf { it > 0L }
        keepNoteId = state.getLong(MainActivity.EXTRA_KEEP_NOTE_ID).takeIf { it > 0L }
        file = state.getString(WAITING_FILE)?.let(Uri::parse)
        pictures = state.getStringArray(WAITING_PICTURES).orEmpty().map(Uri::parse)
        keepTime = state.getLong(MainActivity.EXTRA_KEEP_TIME).takeIf { it > 0L }
        backup = state.getBoolean(MainActivity.EXTRA_BACK_UP)
        record = state.getBoolean(MainActivity.EXTRA_RECORD)
        audio = state.getStringArray(WAITING_AUDIO).orEmpty().map(Uri::parse)
    }

    fun read(activity: Activity, intent: Intent?) {
        if (intent == null) return
        if (intent.action == Intent.ACTION_VIEW) {
            file = intent.data?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }
            intent.data = null
            return
        }
        if (intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SEND_MULTIPLE) {
            val sent: List<Uri?> = if (intent.action == Intent.ACTION_SEND) {
                listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            } else {
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            }
            if (intent.type.orEmpty().startsWith("image/")) pictures = fromOthers(activity, sent)
            if (intent.type.orEmpty().startsWith("audio/")) audio = fromOthers(activity, sent)
            if (intent.type == SketchShare.TYPE) file = fromOthers(activity, sent).firstOrNull()
            intent.removeExtra(Intent.EXTRA_STREAM)
            return
        }
        if (!OwnIntents.isOurs(activity, intent)) return
        if (intent.getBooleanExtra(MainActivity.EXTRA_BACK_UP, false)) {
            backup = true
            intent.removeExtra(MainActivity.EXTRA_BACK_UP)
            return
        }
        val keepId = intent.getLongExtra(MainActivity.EXTRA_KEEP_NOTE_ID, -1L)
        if (keepId > 0L) {
            keepTime = intent.getLongExtra(MainActivity.EXTRA_KEEP_TIME, 0L).takeIf { it > 0L }
            keepNoteId = keepId
            intent.removeExtra(MainActivity.EXTRA_KEEP_NOTE_ID)
            return
        }
        if (intent.getBooleanExtra(MainActivity.EXTRA_RECORD, false)) {
            record = true
            intent.removeExtra(MainActivity.EXTRA_RECORD)
        }
        val sentId = intent.getLongExtra(MainActivity.EXTRA_NOTE_ID, -1L)
        if (sentId > 0L) {
            noteId = sentId
            intent.removeExtra(MainActivity.EXTRA_NOTE_ID)
        }
    }
}
