// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.voice

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.repository.NewNote
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.data.repository.QuickCaptureLineInput
import xyz.liecosys.papertabs.data.repository.importNotes
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.voice.CLEAR_BIT_RATE
import xyz.liecosys.papertabs.data.voice.HIGH_BIT_RATE
import xyz.liecosys.papertabs.data.voice.VoiceImport

internal suspend fun noteFromAudio(context: Context, repository: NoteRepository, uris: List<Uri>): Pair<Long?, Int> {
    repository.saves.begin()
    try {
        val rate = if (AppSettings.highQualityVoice.value) HIGH_BIT_RATE else CLEAR_BIT_RATE
        val added = withContext(Dispatchers.Default) {
            uris.mapNotNull { uri -> runCatching { VoiceImport.read(context, repository.pictures, uri, rate) }.getOrNull() }
        }
        if (added.isEmpty()) return null to uris.size
        val lines = added.map { QuickCaptureLineInput("", NoteLineEntity.TYPE_PICTURE, picture = it) } +
            QuickCaptureLineInput("", NoteLineEntity.TYPE_TEXT)
        return repository.importNotes(listOf(NewNote("", lines)), AppSettings.quickFolder.value).single() to uris.size - added.size
    } finally {
        repository.saves.end()
    }
}
