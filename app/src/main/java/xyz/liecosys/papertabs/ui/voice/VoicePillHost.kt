// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.voice

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.voice.Playing
import xyz.liecosys.papertabs.data.voice.VoicePlayer
import xyz.liecosys.papertabs.data.voice.VoiceRecorder
import xyz.liecosys.papertabs.ui.components.TopPill
import xyz.liecosys.papertabs.ui.components.VOICE_PILL_TOP
import xyz.liecosys.papertabs.ui.theme.PaperMotion

private val FromTheTop = TransformOrigin(0.5f, 0f)

private class Kept(var playing: Playing? = null)

@Composable
internal fun VoicePillHost(navController: NavHostController, onOpen: (Long) -> Unit) {
    val playing by VoicePlayer.now.collectAsStateWithLifecycle()
    val recording by VoiceRecorder.live.collectAsStateWithLifecycle()
    val entry by navController.currentBackStackEntryAsState()
    val openNote = entry?.arguments?.getLong("noteId")
    val recorded = recording?.takeIf { it.noteId != openNote }
    val played = playing?.takeIf {
        recording == null && !VoiceOnScreen.has(it.blob) && (it.isPlaying || it.positionMs in 1 until it.durationMs)
    }
    val kept = remember { Kept() }
    if (played != null) kept.playing = played
    val repository = (LocalContext.current.applicationContext as PaperTabsApp).repository
    val playedNote = playing?.noteId
    LaunchedEffect(playedNote) {
        if (playedNote != null) repository.observeNote(playedNote).collect { if (it == null || it.deletedAt != null) VoicePlayer.stop() }
    }
    val isShown = recorded != null || played != null
    SideEffect { TopPill.isShown = isShown }
    DisposableEffect(Unit) { onDispose { TopPill.isShown = false } }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(
                WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
            )
            .padding(start = 16.dp, end = 16.dp, top = VOICE_PILL_TOP),
        contentAlignment = Alignment.TopCenter
    ) {
        AnimatedVisibility(
            visible = isShown,
            enter = slideInVertically(PaperMotion.move()) { -it * 2 } + scaleIn(
                PaperMotion.move(),
                0.3f,
                FromTheTop
            ) + fadeIn(PaperMotion.fade()),
            exit = slideOutVertically(PaperMotion.move()) { -it * 2 } + scaleOut(
                PaperMotion.move(),
                0.3f,
                FromTheTop
            ) + fadeOut(PaperMotion.fade())
        ) {
            VoicePill(played ?: kept.playing.takeIf { recorded == null }, recorded, { noteId ->
                VoiceStart.shownBlob = recorded?.blob ?: played?.blob
                if (noteId != openNote) onOpen(noteId)
            })
        }
    }
}
