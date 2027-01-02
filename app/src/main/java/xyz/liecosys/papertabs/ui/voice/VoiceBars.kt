// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.voice

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlin.math.abs
import kotlin.math.roundToInt
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.voice.Playing
import xyz.liecosys.papertabs.data.voice.Recording
import xyz.liecosys.papertabs.data.voice.VoicePlayer
import xyz.liecosys.papertabs.data.voice.VoiceRecorder
import xyz.liecosys.papertabs.data.voice.VoiceWaves
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperRoundButton
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.leaveAppOnce
import xyz.liecosys.papertabs.ui.components.openAppSettings
import xyz.liecosys.papertabs.ui.components.paperBarSurface
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.PaperPalette

private const val NOBODY_ANSWERS_WITHIN_MS = 1_000L

private fun mayAskAgain(context: Context): Boolean =
    (context as? Activity)?.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) ?: true

internal class MicrophoneAsked {
    private var couldAsk = false
    private var at = 0L

    fun start(couldAsk: Boolean) {
        this.couldAsk = couldAsk
        at = SystemClock.elapsedRealtime()
    }

    fun isFinal(canAsk: Boolean): Boolean =
        !canAsk && (couldAsk || SystemClock.elapsedRealtime() - at < NOBODY_ANSWERS_WITHIN_MS)
}

@Composable
internal fun rememberMicrophone(): (() -> Unit) -> Unit {
    val context = LocalContext.current
    val waiting = remember { arrayOfNulls<() -> Unit>(1) }
    val denied = stringResource(R.string.voice_no_microphone)
    val openSettings = stringResource(R.string.open_settings)
    val asked = remember { MicrophoneAsked() }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val then = waiting[0]
        waiting[0] = null
        val isFinal = !granted && asked.isFinal(mayAskAgain(context))
        when {
            granted -> then?.invoke()
            isFinal -> PaperSonarController.show(
                denied,
                tone = SonarTone.DESTRUCTIVE,
                actionLabel = openSettings,
                onAction = {
                    openAppSettings(context)
                }
            )
            else -> PaperSonarController.show(denied, tone = SonarTone.DESTRUCTIVE)
        }
    }
    return remember(ask) {
        { then ->
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                then()
            } else {
                waiting[0] = then
                leaveAppOnce {
                    asked.start(mayAskAgain(context))
                    AppLockSession.beginBriefExit()
                    ask.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }
    }
}

@Composable
internal fun RecorderBar(
    recording: Recording,
    onDiscard: () -> Unit,
    modifier: Modifier = Modifier,
    canUndo: Boolean = false,
    onUndo: () -> Unit = {}
) {
    Row(
        modifier = modifier
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .paperBarSurface(RoundedCornerShape(28.dp))
            .height(56.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        PaperRoundButton(PaperIcons.MorphTrashIdle, stringResource(R.string.voice_discard), onDiscard)
        PaperRoundButton(PaperIcons.MorphUndoArrow, stringResource(R.string.undo), onUndo, enabled = canUndo)
        PlayButton(
            isPlaying = !recording.isPaused,
            description = stringResource(if (recording.isPaused) R.string.voice_resume else R.string.voice_pause),
            onClick = { if (recording.isPaused) VoiceRecorder.resume() else VoiceRecorder.pause() }
        )
        LiveWave(recording.levels, recording.elapsedMs, Modifier.weight(1f).height(28.dp))
        VoiceTime(recording.elapsedMs, MaterialTheme.typography.labelLarge.copy(color = PaperPalette.PrimaryInk))
        PaperRoundButton(
            PaperIcons.MorphCheck,
            stringResource(R.string.voice_stop),
            VoiceRecorder::stop,
            tint = PaperPalette.SurfaceCard,
            well = PaperPalette.PrimaryInk
        )
    }
}

@Composable
internal fun VoicePill(playing: Playing?, recording: Recording?, onOpen: (Long) -> Unit, modifier: Modifier = Modifier) {
    val open by rememberUpdatedState(onOpen)
    val away = remember(playing?.blob, recording?.blob) { mutableFloatStateOf(0f) }
    var moved by away
    var raised by remember(playing?.blob, recording?.blob) { mutableFloatStateOf(0f) }
    val noteId = recording?.noteId ?: playing?.noteId ?: return
    Row(
        modifier = modifier
            .offset { IntOffset(moved.roundToInt(), raised.roundToInt()) }
            .graphicsLayer {
                alpha = (1f - maxOf(abs(moved) / size.width.coerceAtLeast(1f), -raised / (size.height * 2f).coerceAtLeast(1f))).coerceIn(0f, 1f)
            }
            .widthIn(max = 320.dp)
            .pointerInput(recording == null) {
                if (recording != null) return@pointerInput
                detectHorizontalDragGestures(
                    onDragEnd = { if (abs(moved) > size.width / 3f) VoicePlayer.stop() else moved = 0f },
                    onDragCancel = { moved = 0f }
                ) { change, by ->
                    moved += by
                    change.consume()
                }
            }
            .pointerInput(recording == null) {
                if (recording != null) return@pointerInput
                detectVerticalDragGestures(
                    onDragEnd = { if (-raised > size.height / 3f) VoicePlayer.stop() else raised = 0f },
                    onDragCancel = { raised = 0f }
                ) { change, by ->
                    raised = (raised + by).coerceAtMost(0f)
                    change.consume()
                }
            }
            .paperPress(onClickLabel = stringResource(R.string.voice_open_note)) { open(noteId) }
            .paperBarSurface(RoundedCornerShape(28.dp))
            .height(56.dp)
            .padding(start = 4.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (recording != null) {
            PaperRoundButton(
                PaperIcons.MorphCheck,
                stringResource(R.string.voice_stop),
                VoiceRecorder::stop,
                outer = Modifier.padding(start = 4.dp)
            )
            PlayButton(
                isPlaying = !recording.isPaused,
                description = stringResource(if (recording.isPaused) R.string.voice_resume else R.string.voice_pause),
                onClick = { if (recording.isPaused) VoiceRecorder.resume() else VoiceRecorder.pause() }
            )
            LiveWave(recording.levels, recording.elapsedMs, Modifier.weight(1f).height(24.dp))
            VoiceTime(recording.elapsedMs, MaterialTheme.typography.labelLarge.copy(color = PaperPalette.PrimaryInk))
        } else if (playing != null) {
            PlayButton(
                playing.isPlaying,
                stringResource(if (playing.isPlaying) R.string.voice_pause else R.string.voice_play),
                VoicePlayer::toggle
            )
            VoiceWave(
                bars = VoiceWaves.barsOf(playing.blob, playing.bars),
                share = playing.positionMs.toFloat() / playing.durationMs.coerceAtLeast(1L),
                shown = rememberSmoothPlace(playing.blob, playing.positionMs, playing.isPlaying, playing.durationMs),
                description = stringResource(R.string.voice_note),
                modifier = Modifier.weight(1f).height(32.dp),
                seeksOnTap = false,
                onSeek = { VoicePlayer.seek((it * playing.durationMs).toLong().coerceIn(1L, (playing.durationMs - 1L).coerceAtLeast(1L))) }
            )
            VoiceTime(
                playing.positionMs,
                MaterialTheme.typography.labelLarge.copy(color = PaperPalette.PrimaryInk),
                longestMs = playing.durationMs
            )
        }
    }
}
