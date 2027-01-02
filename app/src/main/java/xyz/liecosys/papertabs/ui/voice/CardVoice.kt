// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.voice

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.voice.VoicePlayer
import xyz.liecosys.papertabs.data.voice.lengthText
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.theme.PaperPalette

@Composable
internal fun CardVoice(picture: Picture, noteId: Long, modifier: Modifier = Modifier) {
    val info = picture.voice ?: return
    val playable by AppSettings.voiceOnCards.collectAsStateWithLifecycle()
    val playing by VoicePlayer.now.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val style = MaterialTheme.typography.labelSmall.copy(color = PaperPalette.MutedOliveTaupe)
    if (!playable) {
        Text("\u266A " + lengthText(info.durationMs), style = style, modifier = modifier.padding(top = 6.dp))
        return
    }
    val bars = rememberBars(picture)
    val current = playing?.takeIf { it.blob == picture.blob }
    DisposableEffect(picture.blob) {
        VoiceOnScreen.enter(picture.blob)
        onDispose { VoiceOnScreen.leave(picture.blob) }
    }
    Row(
        modifier = modifier
            .padding(top = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(PaperPalette.NoteWell)
            .padding(end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        val isPlaying = current?.isPlaying == true
        PlayButton(isPlaying, stringResource(if (isPlaying) R.string.voice_pause else R.string.voice_play), {
            VoicePlayer.toggle(context, picture, noteId, false)
        }, size = 28.dp)
        VoiceWave(
            bars = bars,
            share = (current?.positionMs ?: 0L).toFloat() / info.durationMs.coerceAtLeast(1L),
            shown = rememberSmoothPlace(picture.blob, current?.positionMs ?: 0L, isPlaying, info.durationMs),
            description = stringResource(R.string.voice_note),
            modifier = Modifier.weight(1f).height(24.dp)
        )
        Text(lengthText(info.durationMs), style = style, maxLines = 1)
    }
}
