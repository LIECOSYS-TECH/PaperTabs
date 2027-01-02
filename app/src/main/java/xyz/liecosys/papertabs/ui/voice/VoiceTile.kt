// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.voice

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.abs
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.voice.SHORTEST_CUT_MS
import xyz.liecosys.papertabs.data.voice.VoicePlayer
import xyz.liecosys.papertabs.data.voice.VoiceRecorder
import xyz.liecosys.papertabs.ui.components.MorphIconData
import xyz.liecosys.papertabs.ui.components.PaperChip
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperRoundButton
import xyz.liecosys.papertabs.ui.components.PaperTapSurface
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette

private const val MARK_NEAR_MS = 1_500L

internal object VoiceOnScreen {
    private val shown = mutableStateMapOf<String, Int>()

    fun has(blob: String) = blob in shown

    fun enter(blob: String) {
        shown[blob] = (shown[blob] ?: 0) + 1
    }

    fun leave(blob: String) {
        val left = (shown[blob] ?: 1) - 1
        if (left <= 0) shown.remove(blob) else shown[blob] = left
    }
}

internal fun speedText(speed: Float): String = (if (speed % 1f == 0f) speed.toInt().toString() else speed.toString()) + "\u00D7"

internal fun withMark(picture: Picture, at: Long): Picture {
    val info = checkNotNull(picture.voice)
    val near = info.marks.filter { abs(it - at) <= MARK_NEAR_MS }
    val marks = if (near.isEmpty()) (info.marks + at).sorted().take(100) else info.marks - near.toSet()
    return picture.copy(voice = info.copy(marks = marks))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VoiceTile(
    picture: Picture,
    noteId: Long,
    isLocked: Boolean,
    onChange: ((Picture) -> Unit)?,
    onRecordMore: (() -> Unit)?,
    onCut: ((Long, Long, Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val info = checkNotNull(picture.voice)
    val context = LocalContext.current
    val bars = rememberBars(picture)
    val playing by VoicePlayer.now.collectAsStateWithLifecycle()
    val recording by VoiceRecorder.live.collectAsStateWithLifecycle()
    val jump by AppSettings.voiceJumpSeconds.collectAsStateWithLifecycle()
    val current = playing?.takeIf { it.blob == picture.blob }
    val length = info.durationMs.coerceAtLeast(1L)
    val position = current?.positionMs ?: remember(picture.blob, playing == null) { VoicePlayer.place(context, picture.blob) }
    val isPlaying = current?.isPlaying == true
    val isGrowing = recording?.continues == picture.blob
    DisposableEffect(picture.blob) {
        VoiceOnScreen.enter(picture.blob)
        onDispose { VoiceOnScreen.leave(picture.blob) }
    }
    var isCutting by rememberSaveable(picture.blob) { mutableStateOf(false) }
    if (isGrowing) isCutting = false
    AnimatedContent(
        targetState = isCutting,
        modifier = modifier,
        transitionSpec = {
            fadeIn(PaperMotion.fade()) togetherWith fadeOut(PaperMotion.fade()) using SizeTransform(clip = false) { _, _ -> PaperMotion.move() }
        },
        label = "voiceCut"
    ) { cuts ->
        if (cuts) {
            VoiceCutter(
                picture = picture,
                bars = bars,
                noteId = noteId,
                isLocked = isLocked,
                onCancel = { isCutting = false },
                onCut = { from, to, keepsInside -> onCut?.invoke(from, to, keepsInside) }
            )
            return@AnimatedContent
        }
        Column {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                PlayButton(isPlaying, stringResource(if (isPlaying) R.string.voice_pause else R.string.voice_play), {
                    if (!isGrowing) VoicePlayer.toggle(context, picture, noteId, isLocked)
                })
                VoiceWave(
                    bars = bars,
                    share = position.toFloat() / length,
                    shown = rememberSmoothPlace(picture.blob, position, isPlaying, length),
                    description = stringResource(R.string.voice_note),
                    marks = info.marks.map { it.toFloat() / length },
                    modifier = Modifier.weight(1f).height(36.dp),
                    onSeek = { share ->
                        if (!isGrowing) {
                            VoicePlayer.load(context, picture, noteId, isLocked)
                            val to = (share * length).toLong()
                            VoicePlayer.seek(info.marks.firstOrNull { abs(it - to) <= length / 50 } ?: to)
                        }
                    }
                )
                VoiceTime(
                    if (current != null && position > 0L) position else info.durationMs,
                    MaterialTheme.typography.labelMedium.copy(color = PaperPalette.MutedOliveTaupe),
                    longestMs = info.durationMs
                )
            }
            AnimatedVisibility(
                visible = current != null && !isGrowing,
                enter = expandVertically(PaperMotion.move()) + fadeIn(PaperMotion.fade()),
                exit = shrinkVertically(PaperMotion.move()) + fadeOut(PaperMotion.fade())
            ) {
                val shown = current ?: playing
                if (shown != null) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        maxItemsInEachRow = 5,
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        Tool(PaperIcons.MorphBackSome, stringResource(R.string.voice_back, jump)) { VoicePlayer.jump(-jump * 1000L) }
                        SpeedTool(shown.speed)
                        Tool(PaperIcons.MorphLoop, stringResource(R.string.voice_loop), shown.isLooping, VoicePlayer::switchLoop)
                        Tool(
                            PaperIcons.MorphSilence,
                            stringResource(R.string.voice_skip_silence),
                            shown.skipsSilence,
                            VoicePlayer::switchSkipping
                        )
                        Tool(PaperIcons.MorphForwardSome, stringResource(R.string.voice_forward, jump)) { VoicePlayer.jump(jump * 1000L) }
                        if (onChange != null) {
                            Tool(
                                PaperIcons.MorphBookmark,
                                stringResource(R.string.voice_mark),
                                info.marks.any { abs(it - shown.positionMs) <= MARK_NEAR_MS }
                            ) {
                                onChange(withMark(picture.copy(voice = info.copy(bars = bars)), shown.positionMs))
                            }
                        }
                        Tool(PaperIcons.MorphLouder, stringResource(R.string.voice_louder), shown.isLouder, VoicePlayer::switchLouder)
                        if (shown.sleepMinutes == 0) {
                            Tool(PaperIcons.MorphMoon, stringResource(R.string.voice_sleep), onClick = VoicePlayer::nextSleep)
                        } else {
                            PaperChip(
                                stringResource(R.string.voice_minutes, shown.sleepMinutes),
                                true,
                                VoicePlayer::nextSleep,
                                spoken = stringResource(R.string.voice_sleep)
                            )
                        }
                        if (onRecordMore != null) Tool(PaperIcons.MorphMic, stringResource(R.string.voice_record_more), onClick = onRecordMore)
                        if (onCut != null && length > 2 * SHORTEST_CUT_MS) Tool(PaperIcons.MorphCut, stringResource(R.string.voice_cut)) { isCutting = true }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeedTool(speed: Float) {
    val isOn = speed != 1f
    val spoken = stringResource(R.string.voice_speed, speedText(speed))
    PaperTapSurface(
        onClick = VoicePlayer::nextSpeed,
        modifier = Modifier.height(40.dp).widthIn(min = 40.dp).semantics { contentDescription = spoken },
        shape = RoundedCornerShape(50),
        color = if (isOn) PaperPalette.PrimaryInk else PaperPalette.NoteWell
    ) {
        Text(
            speedText(speed),
            style = MaterialTheme.typography.labelMedium.copy(color = if (isOn) PaperPalette.SurfaceCard else PaperPalette.PrimaryInk),
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 4.dp).clearAndSetSemantics {}
        )
    }
}

@Composable
private fun Tool(icon: MorphIconData, label: String, isOn: Boolean? = null, onClick: () -> Unit) {
    PaperRoundButton(
        icon = icon,
        label = label,
        onClick = onClick,
        modifier = if (isOn == null) Modifier else Modifier.semantics { selected = isOn },
        tint = if (isOn == true) PaperPalette.SurfaceCard else PaperPalette.PrimaryInk,
        well = if (isOn == true) PaperPalette.PrimaryInk else PaperPalette.NoteWell
    )
}
