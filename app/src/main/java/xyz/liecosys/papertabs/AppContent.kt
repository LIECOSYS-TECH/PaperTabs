// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.repository.ZoneTimes
import xyz.liecosys.papertabs.data.security.VaultInitState
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.reminder.ReminderNotices
import xyz.liecosys.papertabs.ui.board.MainBoardViewModel
import xyz.liecosys.papertabs.ui.components.LocalSharedTransitionScope
import xyz.liecosys.papertabs.ui.components.NewUnderTheFinger
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.UnderTheFinger
import xyz.liecosys.papertabs.ui.components.openNotificationSettings
import xyz.liecosys.papertabs.ui.components.timeText
import xyz.liecosys.papertabs.ui.editor.BurnAbovePages
import xyz.liecosys.papertabs.ui.editor.LocalPageBurn
import xyz.liecosys.papertabs.ui.editor.rememberPageBurn
import xyz.liecosys.papertabs.ui.security.AppLockScreen
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.security.FirstFrameHold
import xyz.liecosys.papertabs.ui.security.PadlockPlace
import xyz.liecosys.papertabs.ui.security.UnlockReveal
import xyz.liecosys.papertabs.ui.security.VaultProblemScreen
import xyz.liecosys.papertabs.ui.start.FirstStart
import xyz.liecosys.papertabs.ui.start.Intro
import xyz.liecosys.papertabs.ui.start.IntroPages
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.voice.VoicePillHost

private val IntoAddButton = TransformOrigin(0.9f, 0.95f)

@Composable
internal fun AppContent(
    activity: MainActivity,
    arrivals: Arrivals,
    firstFrame: FirstFrameHold,
    keptPage: String?,
    onPages: (() -> String?) -> Unit
) {
    val app = activity.application as PaperTabsApp
    val appLockEnabled by AppSettings.appLockEnabled.collectAsStateWithLifecycle()
    val isAppUnlocked by AppLockSession.isUnlocked.collectAsState()
    val vaultState by app.vaultState.collectAsStateWithLifecycle()
    val vaultFailed = vaultState != null && vaultState != VaultInitState.Ready
    val locked = appLockEnabled && !isAppUnlocked && !vaultFailed
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().then(if (locked) Modifier.clearAndSetSemantics { } else Modifier)) {
            PaperSheetProvider(pill = true, isLocked = locked) {
                val currentVaultState = vaultState
                if (currentVaultState == null) {
                    Box(Modifier.fillMaxSize().background(PaperPalette.BoardCanvas))
                    return@PaperSheetProvider
                }
                if (currentVaultState != VaultInitState.Ready) {
                    VaultProblemScreen(activity, currentVaultState, onTryAgain = app::recheckVaultState)
                    LaunchedEffect(Unit) { firstFrame.release() }
                    return@PaperSheetProvider
                }

                Pages(activity, arrivals, firstFrame, keptPage, locked, onPages)
            }
        }
        val padlock = remember { PadlockPlace() }
        UnlockReveal(locked, padlock)
        if (locked) {
            AppLockScreen(activity, padlock)
            LaunchedEffect(Unit) { firstFrame.release() }
        }
    }
}

@Composable
private fun Pages(
    activity: MainActivity,
    arrivals: Arrivals,
    firstFrame: FirstFrameHold,
    keptPage: String?,
    locked: Boolean,
    onPages: (() -> String?) -> Unit
) {
    val app = activity.application as PaperTabsApp
    val repository = app.repository
    val nav = rememberNavController()
    val boardViewModel: MainBoardViewModel = viewModel(factory = MainBoardViewModel.Factory(repository))
    val backup = rememberBackupOpener()
    val pages = remember(nav, boardViewModel) { AppPages(activity, repository, nav, boardViewModel, arrivals, backup) }
    val pageBurn = rememberPageBurn()
    LaunchedEffect(nav) { nav.currentBackStackEntryFlow.collect { UnderTheFinger.changed() } }
    NewUnderTheFinger(locked)
    LaunchedEffect(nav) { onPages { nav.currentBackStackEntry?.let(::pageOf) } }
    LaunchedEffect(boardViewModel) {
        if (keptPage == ROUTE_SETTINGS || keptPage == ROUTE_TRASH) pages.show(keptPage)
        FirstStart.decide(activity.applicationContext, repository)
        boardViewModel.uiState.first { it.isLoaded }
        repeat(2) { withFrameNanos { } }
        firstFrame.release()
    }
    pages.TakesArrivals(locked)
    pages.BackupSheet(locked)
    pages.RemindersCheck(locked)
    Box(Modifier.fillMaxSize().background(PaperPalette.BoardCanvas).notesTouches()) {
        val intro by FirstStart.intro.collectAsStateWithLifecycle()
        NewUnderTheFinger(intro)
        SharedTransitionLayout(if (intro == Intro.Hidden) Modifier else Modifier.clearAndSetSemantics { }) {
            CompositionLocalProvider(LocalSharedTransitionScope provides this, LocalPageBurn provides pageBurn) { pages.PageHost() }
        }
        Box(Modifier.fillMaxSize().padding(start = boardHalfWidth() ?: 0.dp)) { BurnAbovePages(pageBurn) }
        if (!locked) VoicePillHost(nav, pages::openNote)
        AnimatedVisibility(
            visible = intro != Intro.Hidden,
            enter = scaleIn(PaperMotion.open(), 0.1f, IntoAddButton) + fadeIn(PaperMotion.fade()),
            exit = scaleOut(PaperMotion.back(), 0.1f, IntoAddButton) + fadeOut(PaperMotion.back())
        ) {
            val isFirst = remember { FirstStart.intro.value != Intro.Again }
            IntroPages(isFirst, onRestore = backup::openToRestore)
        }
    }
}

@Composable
private fun Modifier.notesTouches(): Modifier {
    val touchCell = LocalDensity.current.density * 40f
    return pointerInput(touchCell) {
        awaitPointerEventScope {
            while (true) {
                val down = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.changedToDown() } ?: continue
                PaperSonarController.noteTouch("cell:${(down.position.x / touchCell).toInt()},${(down.position.y / touchCell).toInt()}")
            }
        }
    }
}

@Composable
private fun AppPages.RemindersCheck(locked: Boolean) {
    val app = activity.application as PaperTabsApp
    val lifecycle = activity.lifecycle
    val asksAboutZone by repository.reminders.asksAboutZone.collectAsStateWithLifecycle()
    if (asksAboutZone && !locked) {
        ZoneQuestion(repository.reminders.zoneTimes) { keepLocalTime ->
            app.appScope.launch {
                if (runCatching { repository.reminders.answerZone(keepLocalTime) }.isFailure) {
                    PaperSonarController.show(activity.getString(R.string.reminder_failed), tone = SonarTone.DESTRUCTIVE)
                }
            }
        }
    }
    LaunchedEffect(locked) {
        if (!locked) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { sayWhatWasMissed() }
    }
}

private suspend fun AppPages.sayWhatWasMissed() {
    val missed = runCatching { withContext(Dispatchers.IO) { repository.reminders.takeMissed() } }.getOrDefault(0)
    if (missed == 0) return
    PaperSonarController.show(
        message = activity.resources.getQuantityString(R.plurals.reminders_missed, missed, missed),
        tone = SonarTone.WARNING,
        icon = PaperIcons.Bell,
        actionLabel = activity.getString(R.string.turn_on),
        onAction = { openNotificationSettings(activity, ReminderNotices.REMINDERS) }
    )
}

@Composable
internal fun ZoneQuestion(times: ZoneTimes?, onAnswer: (Boolean) -> Unit) {
    val context = LocalContext.current
    val local = times?.let { timeText(context, it.local) }
    val original = times?.let { timeText(context, it.original) }
    PaperAlertDialog(
        onDismissRequest = { onAnswer(true) },
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        title = { Text(stringResource(R.string.zone_title)) },
        text = { Text(if (local == null) stringResource(R.string.zone_about) else stringResource(R.string.zone_about_time, local)) },
        confirmButton = {
            PaperButton(primary = true, onClick = { onAnswer(true) }) { Text(if (local == null) stringResource(R.string.zone_keep) else stringResource(R.string.zone_ring, local)) }
        },
        dismissButton = {
            PaperButton(onClick = { onAnswer(false) }) { Text(if (original == null) stringResource(R.string.zone_move) else stringResource(R.string.zone_ring, original)) }
        }
    )
}
