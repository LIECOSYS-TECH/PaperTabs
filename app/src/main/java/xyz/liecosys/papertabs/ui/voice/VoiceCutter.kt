// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.voice

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.voice.SHORTEST_CUT_MS
import xyz.liecosys.papertabs.data.voice.VoicePlayer
import xyz.liecosys.papertabs.data.voice.lengthText
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.theme.PaperPalette

private val WaveHeight = 64.dp
private val HandleTouch = 44.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VoiceCutter(
    picture: Picture,
    bars: String,
    noteId: Long,
    isLocked: Boolean,
    onCancel: () -> Unit,
    onCut: (Long, Long, Boolean) -> Unit
) {
    val length = checkNotNull(picture.voice).durationMs.coerceAtLeast(1L)
    val context = LocalContext.current
    var from by rememberSaveable(picture.blob) { mutableLongStateOf(0L) }
    var to by rememberSaveable(picture.blob) { mutableLongStateOf(length) }
    val playing by VoicePlayer.now.collectAsStateWithLifecycle()
    val current = playing?.takeIf { it.blob == picture.blob }
    val isPlaying = current?.isPlaying == true
    LaunchedEffect(current?.positionMs, isPlaying) { if (isPlaying && (current?.positionMs ?: 0L) >= to) VoicePlayer.pause() }
    BackHandler(onBack = onCancel)
    val quiet = MaterialTheme.typography.labelMedium.copy(color = PaperPalette.MutedOliveTaupe)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            BoxWithConstraints(Modifier.fillMaxWidth().height(WaveHeight).padding(horizontal = HandleTouch / 2)) {
                val wide = maxWidth
                VoiceWave(
                    bars = bars,
                    share = (current?.positionMs ?: from).toFloat() / length,
                    description = stringResource(R.string.voice_note),
                    modifier = Modifier.fillMaxSize().padding(vertical = 10.dp)
                )
                Shade(from.toFloat() / length, to.toFloat() / length)
                Handle(R.string.voice_cut_start, from, 0L..to - SHORTEST_CUT_MS, length, wide) { from = it }
                Handle(R.string.voice_cut_end, to, from + SHORTEST_CUT_MS..length, length, wide) { to = it }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(lengthText(from), style = quiet)
                Text(stringResource(R.string.voice_cut_chosen, lengthText(to - from)), style = MaterialTheme.typography.labelLarge)
                Text(lengthText(to), style = quiet)
            }
        }
        val isWhole = from == 0L && to == length
        val hasRest = length - (to - from) >= SHORTEST_CUT_MS
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            PlayButton(isPlaying, stringResource(if (isPlaying) R.string.voice_pause else R.string.voice_play), {
                if (isPlaying) VoicePlayer.pause() else {
                    VoicePlayer.load(context, picture, noteId, isLocked)
                    VoicePlayer.seek(from)
                    VoicePlayer.play()
                }
            })
            PaperButton(onClick = { onCut(from, to, true) }, primary = true, enabled = !isWhole) { Text(stringResource(R.string.voice_cut_keep)) }
            PaperButton(onClick = { onCut(from, to, false) }, enabled = !isWhole && hasRest) { Text(stringResource(R.string.voice_cut_out)) }
            PaperButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
        }
    }
}

@Composable
private fun Shade(from: Float, to: Float) {
    val veil = PaperPalette.AccentTint.copy(alpha = 0.12f)
    Canvas(Modifier.fillMaxSize()) {
        drawRoundRect(veil, Offset(size.width * from, 0f), Size(size.width * (to - from), size.height), CornerRadius(10.dp.toPx()))
    }
}

@Composable
private fun Handle(label: Int, at: Long, room: LongRange, length: Long, wide: Dp, onMove: (Long) -> Unit) {
    val spoken = stringResource(label)
    val ink = PaperPalette.AccentTint
    val widePx = with(LocalDensity.current) { wide.toPx() }.coerceAtLeast(1f)
    val place by rememberUpdatedState(at)
    val allowed by rememberUpdatedState(room)
    fun move(to: Long) = onMove(to.coerceIn(allowed.first, allowed.last.coerceAtLeast(allowed.first)))
    val held = rememberDraggableState { move(place + (it / widePx * length).toLong()) }
    Box(
        Modifier
            .absoluteOffset(x = wide * (at.toFloat() / length) - HandleTouch / 2)
            .width(HandleTouch)
            .height(WaveHeight)
            .draggable(held, Orientation.Horizontal, startDragImmediately = true)
            .semantics {
                contentDescription = spoken
                stateDescription = lengthText(at)
                progressBarRangeInfo = ProgressBarRangeInfo(at.toFloat() / length, 0f..1f)
                setProgress {
                    move((it * length).toLong())
                    true
                }
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val line = 3.dp.toPx()
            drawRoundRect(ink, Offset((size.width - line) / 2f, 0f), Size(line, size.height), CornerRadius(line / 2f))
            drawCircle(ink, 8.dp.toPx(), center)
        }
    }
}
