// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package xyz.liecosys.papertabs

import kotlinx.coroutines.async
import xyz.liecosys.papertabs.ui.sketch.isDrawingFile
import xyz.liecosys.papertabs.ui.sketch.ReceivedDrawing
import xyz.liecosys.papertabs.data.sketch.SketchShare
import xyz.liecosys.papertabs.ui.voice.noteFromAudio
import xyz.liecosys.papertabs.ui.voice.VoiceStart
import xyz.liecosys.papertabs.ui.voice.VoicePillHost
import xyz.liecosys.papertabs.data.repository.NewNote
import xyz.liecosys.papertabs.data.voice.VoiceRecorder
import xyz.liecosys.papertabs.data.voice.VoicePlayer
import androidx.core.content.IntentCompat
import xyz.liecosys.papertabs.ui.pictures.SharedPicturesQuestion
import xyz.liecosys.papertabs.ui.pictures.fromOthers
import xyz.liecosys.papertabs.ui.pictures.noteFromPictures
import xyz.liecosys.papertabs.ui.components.NewUnderTheFinger
import xyz.liecosys.papertabs.ui.components.UnderTheFinger
import xyz.liecosys.papertabs.ui.editor.rememberPageBurn
import xyz.liecosys.papertabs.ui.editor.BurnAbovePages
import xyz.liecosys.papertabs.ui.editor.LocalPageBurn
import xyz.liecosys.papertabs.ui.start.IconSwap
import kotlinx.coroutines.delay
import xyz.liecosys.papertabs.ui.start.SplashName
import xyz.liecosys.papertabs.ui.components.PaperFolds
import kotlinx.coroutines.Job
import xyz.liecosys.papertabs.ui.components.swipeSpec
import xyz.liecosys.papertabs.ui.security.UnlockReveal
import xyz.liecosys.papertabs.ui.security.PadlockPlace
import xyz.liecosys.papertabs.ui.components.PageOriginSaver
import xyz.liecosys.papertabs.ui.components.PageOrigin
import xyz.liecosys.papertabs.ui.components.LocalIsCurrentPage
import androidx.compose.runtime.snapshotFlow
import androidx.compose.animation.EnterExitState
import xyz.liecosys.papertabs.ui.start.splashThemeOf
import xyz.liecosys.papertabs.ui.start.foldSplash
import xyz.liecosys.papertabs.ui.start.SplashGoes
import android.annotation.SuppressLint
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.ui.graphics.TransformOrigin
import xyz.liecosys.papertabs.ui.start.FirstStart
import xyz.liecosys.papertabs.ui.start.Intro
import xyz.liecosys.papertabs.ui.start.IntroPages
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import xyz.liecosys.papertabs.ui.components.KeyShortcuts
import android.view.View
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.unveilIn
import androidx.compose.animation.veilOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import xyz.liecosys.papertabs.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.data.security.VaultInitState
import xyz.liecosys.papertabs.reminder.ReminderNotices
import xyz.liecosys.papertabs.ui.board.BackupRestoreDialog
import xyz.liecosys.papertabs.ui.board.MainBoardScreen
import xyz.liecosys.papertabs.ui.board.MainBoardViewModel
import xyz.liecosys.papertabs.ui.board.NotePngShareHelper
import xyz.liecosys.papertabs.ui.board.addButtonSource
import xyz.liecosys.papertabs.ui.board.cardSource
import xyz.liecosys.papertabs.ui.board.isBackupFile
import xyz.liecosys.papertabs.ui.board.resolveBoardImportName
import xyz.liecosys.papertabs.ui.components.LocalNavVisibilityScope
import xyz.liecosys.papertabs.ui.components.LocalSharedTransitionScope
import xyz.liecosys.papertabs.ui.components.NoteTransitionKeys
import xyz.liecosys.papertabs.ui.components.PageSource
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.components.PaperSheetRegistry
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SharedPage
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.openNotificationSettings
import xyz.liecosys.papertabs.ui.editor.NoteClosed
import xyz.liecosys.papertabs.ui.editor.NoteEditorScreen
import xyz.liecosys.papertabs.ui.editor.NoteEditorViewModel
import xyz.liecosys.papertabs.ui.security.AppLockScreen
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.security.BiometricHelper
import xyz.liecosys.papertabs.ui.security.FirstFrameHold
import xyz.liecosys.papertabs.ui.security.OverlayGuard
import xyz.liecosys.papertabs.ui.security.VaultProblemScreen
import xyz.liecosys.papertabs.ui.settings.SettingsScreen
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.trash.TrashScreen
import xyz.liecosys.papertabs.widget.WidgetPreviews

private val BehindPage = Color.Black.copy(alpha = 0.2f)

private val IntoAddButton = TransformOrigin(0.9f, 0.95f)

class MainActivity : FragmentActivity() {

    companion object {
        const val EXTRA_NOTE_ID = "extra_note_id"
        const val EXTRA_BACK_UP = "extra_back_up"
        const val EXTRA_RECORD = "extra_record_voice"
        const val EXTRA_KEEP_NOTE_ID = "extra_keep_note_id"
        const val EXTRA_KEEP_TIME = "extra_keep_time"
        private const val SHARED_FOR_MS = 10 * 60 * 1000L
        private const val WAITING_FILE = "waiting_file"
        private const val WAITING_PICTURES = "waiting_pictures"
        private const val WAITING_AUDIO = "waiting_audio"
        private const val ROUTE_BOARD = "board"
        private const val ROUTE_SETTINGS = "settings"
        private const val ROUTE_TRASH = "trash"
        private const val ROUTE_EDITOR = "editor/{noteId}"
    }

    private var pendingWidgetNoteId by mutableStateOf<Long?>(null)
    private var pendingBackup by mutableStateOf(false)
    private var pendingRecord by mutableStateOf(false)
    private var pendingAudio by mutableStateOf<List<Uri>>(emptyList())
    private var pendingKeepNoteId by mutableStateOf<Long?>(null)
    private var pendingKeepTime: Long? = null
    private var pendingViewUri by mutableStateOf<Uri?>(null)
    private var pendingPictures by mutableStateOf<List<Uri>>(emptyList())
    private var readingAhead: Job? = null
    private var isVeiled = false
    private var pageNow: () -> String? = { null }
    private var isCovered by mutableStateOf(false)
    private val contentView: View get() = findViewById(android.R.id.content)
    private val cover: () -> Unit = { coverContent() }

    override fun onCreate(savedInstanceState: Bundle?) {
        val isPlainStart = savedInstanceState == null && intent?.action == Intent.ACTION_MAIN && !OwnIntents.isOurs(this, intent)
        val keptState = if (isPlainStart) IconSwap.takeState() else null
        val keptPage = IconSwap.takePage(this).takeIf { isPlainStart && keptState == null }
        super.onCreate(savedInstanceState ?: keptState)
        enableEdgeToEdge()
        OverlayGuard.hideOverlays(window)
        FontStyleStore.init(this)
        window.setBackgroundDrawableResource(
            if (PaperPalette.isDarkThemeActive(this)) R.color.paper_canvas_dark else R.color.paper_canvas_light
        )
        foldSplash {
            when {
                FontStyleStore.appLockEnabled.value && !AppLockSession.isUnlocked.value -> SplashGoes.ToPadlock
                FirstStart.intro.value != Intro.Hidden -> SplashGoes.Nowhere
                else -> SplashGoes.ToName
            }
        }
        if (FontStyleStore.flagSecureEnabled.value) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        setRecentsScreenshotEnabled(!FontStyleStore.appLockEnabled.value)
        AppLockSession.addCover(cover)
        AppLockSession.syncWithPreference(FontStyleStore.appLockEnabled.value)
        ReminderNotices.ensureChannels(this)
        lifecycleScope.launch(Dispatchers.IO) {
            FontStyleStore.syncShortcutIfIconChanged(applicationContext)
            NotePngShareHelper.cleanupTempFiles(applicationContext)
            runCatching { WidgetPreviews.publish(applicationContext) }
        }
        val state = savedInstanceState ?: keptState
        if (state == null) extractWidgetIntent(intent) else restoreWaiting(state)
        keptPage?.substringAfter("editor/", "")?.toLongOrNull()?.let { pendingWidgetNoteId = it }

        val app = application as PaperTabsApp
        val repository = app.repository
        val firstFrame = FirstFrameHold(contentView)
        if (AppLockSession.isUnlocked.value) {
            readingAhead = lifecycleScope.launch(Dispatchers.Default) {
                if (app.awaitVault() == VaultInitState.Ready) runCatching { repository.readBoardAhead() }
            }
        }

        setContent {
            val fontStyle by FontStyleStore.currentStyle.collectAsStateWithLifecycle()
            val themeMode by FontStyleStore.themeMode.collectAsStateWithLifecycle()
            val appLockEnabled by FontStyleStore.appLockEnabled.collectAsStateWithLifecycle()
            val flagSecureEnabled by FontStyleStore.flagSecureEnabled.collectAsStateWithLifecycle()
            val isAppUnlocked by AppLockSession.isUnlocked.collectAsState()
            val vaultState by app.vaultState.collectAsStateWithLifecycle()

            val isLockedNoteOpen by AppLockSession.isLockedNoteOpen.collectAsState()
            LaunchedEffect(appLockEnabled, isLockedNoteOpen) {
                setRecentsScreenshotEnabled(!AppLockSession.hidesFromRecents)
            }

            val iconColor by FontStyleStore.iconColor.collectAsStateWithLifecycle()
            LaunchedEffect(iconColor, themeMode) { splashScreen.setSplashScreenTheme(splashThemeOf(iconColor, themeMode)) }

            LaunchedEffect(flagSecureEnabled) {
                if (flagSecureEnabled) {
                    window.setFlags(
                        WindowManager.LayoutParams.FLAG_SECURE,
                        WindowManager.LayoutParams.FLAG_SECURE
                    )
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            PaperTabsTheme(fontStyle = fontStyle, themeMode = themeMode) {
val vaultFailed = vaultState != null && vaultState != VaultInitState.Ready
val locked = appLockEnabled && !isAppUnlocked && !vaultFailed
if (isCovered) {
    LaunchedEffect(Unit) {
        repeat(3) { withFrameNanos { } }
        if (!isVeiled) contentView.visibility = View.VISIBLE
        isCovered = false
    }
}
Box(Modifier.fillMaxSize()) {
Box(Modifier.fillMaxSize().then(if (locked) Modifier.clearAndSetSemantics { } else Modifier)) {
PaperSheetProvider(pill = true, isLocked = locked) {

                val currentVaultState = vaultState
                if (currentVaultState == null) {
                    Box(Modifier.fillMaxSize().background(PaperPalette.BoardCanvas))
                    return@PaperSheetProvider
                }
                if (currentVaultState != VaultInitState.Ready) {
                    VaultProblemScreen(this@MainActivity, currentVaultState, onTryAgain = app::recheckVaultState)
                    LaunchedEffect(Unit) { firstFrame.release() }
                    return@PaperSheetProvider
                }

                val navController = rememberNavController()
                val pageBurn = rememberPageBurn()
                LaunchedEffect(navController) { navController.currentBackStackEntryFlow.collect { UnderTheFinger.changed() } }
                NewUnderTheFinger(locked)
                LaunchedEffect(navController) { pageNow = { navController.currentBackStackEntry?.let(::pageOf) } }
                fun leave(entry: NavBackStackEntry) {
                    if (navController.currentBackStackEntry?.id == entry.id) navController.popBackStack()
                }
                fun go(entry: NavBackStackEntry, route: String) {
                    if (navController.currentBackStackEntry?.id == entry.id) navController.navigate(route) { launchSingleTop = true }
                }

                val boardViewModel: MainBoardViewModel = viewModel(
                    factory = MainBoardViewModel.Factory(repository)
                )

                var showBackup by rememberSaveable { mutableStateOf(false) }
                var onlyRestore by rememberSaveable { mutableStateOf(false) }
                var restoreFrom by rememberSaveable { mutableStateOf<Uri?>(null) }
                val openNote: (Long) -> Unit = { pendingWidgetNoteId = it }
                val openFolder: (Long) -> Unit = { folderId ->
                    boardViewModel.folderToOpen.value = folderId
                    navController.popBackStack(ROUTE_BOARD, inclusive = false)
                }
                LaunchedEffect(boardViewModel) {
                    if (keptPage == ROUTE_SETTINGS || keptPage == ROUTE_TRASH) navController.navigate(keptPage) { launchSingleTop = true }
                    FirstStart.decide(applicationContext, repository)
                    boardViewModel.uiState.first { it.isLoaded }
                    repeat(2) { withFrameNanos { } }
                    firstFrame.release()
                }
                LaunchedEffect(pendingAudio, locked) {
                    val uris = pendingAudio
                    if (uris.isEmpty() || locked || app.awaitVault() != VaultInitState.Ready) return@LaunchedEffect
                    pendingAudio = emptyList()
                    app.appScope.launch(Dispatchers.Main) {
                        val (newId, failed) = noteFromAudio(applicationContext, repository, uris)
                        if (failed > 0) PaperSonarController.show(message = getString(R.string.voice_add_failed), tone = SonarTone.DESTRUCTIVE)
                        newId?.let { pendingWidgetNoteId = it }
                    }
                }
                LaunchedEffect(pendingRecord, locked) {
                    if (!pendingRecord || locked || app.awaitVault() != VaultInitState.Ready) return@LaunchedEffect
                    val target = VoiceRecorder.live.value?.noteId ?: pendingWidgetNoteId
                        ?: repository.importNotes(listOf(NewNote("", emptyList())), null).single()
                    if (VoiceRecorder.live.value == null) VoiceStart.noteId = target
                    pendingWidgetNoteId = target
                    pendingRecord = false
                }
                LaunchedEffect(pendingBackup, locked) {
                    if (pendingBackup && !locked) {
                        pendingBackup = false
                        showBackup = true
                    }
                }
                if (showBackup) key(restoreFrom) {
                    BackupRestoreDialog(
                        viewModel = boardViewModel,
                        onDismiss = {
                            showBackup = false
                            onlyRestore = false
                            restoreFrom = null
                        },
                        onOpenNote = openNote,
                        onOpenFolder = openFolder,
                        startWith = restoreFrom,
                        onlyRestore = onlyRestore || restoreFrom != null
                    )
                }

                val keepScope = rememberCoroutineScope()
                LaunchedEffect(pendingKeepNoteId, locked) {
                    val keepId = pendingKeepNoteId ?: return@LaunchedEffect
                    if (locked) return@LaunchedEffect
                    val keepTime = pendingKeepTime
                    pendingKeepNoteId = null
                    BiometricHelper.authenticate(
                        activity = this@MainActivity,
                        title = getString(R.string.keep_note_title),
                        subtitle = getString(R.string.keep_note_reason),
                        onSuccess = {
                            keepScope.launch {
                                val kept = runCatching { repository.keepNote(keepId, keepTime) }.getOrNull()
                                if (kept != null) ReminderNotices.cancelDestruct(this@MainActivity, keepId)
                                PaperSonarController.show(
                                    message = getString(
                                        when (kept) {
                                            true -> R.string.note_kept
                                            false -> R.string.note_timer_changed
                                            null -> R.string.destruct_failed
                                        }
                                    ),
                                    tone = when (kept) {
                                        true -> SonarTone.SUCCESS
                                        false -> SonarTone.WARNING
                                        null -> SonarTone.DESTRUCTIVE
                                    }
                                )
                            }
                        }
                    )
                }

                val asksAboutZone by repository.reminders.asksAboutZone.collectAsStateWithLifecycle()
                if (asksAboutZone && !locked) {
                    ZoneQuestion { keepLocalTime ->
                        app.appScope.launch {
                            if (runCatching { repository.reminders.answerZone(keepLocalTime) }.isFailure) {
                                PaperSonarController.show(getString(R.string.reminder_failed), tone = SonarTone.DESTRUCTIVE)
                            }
                        }
                    }
                }
                LaunchedEffect(locked) {
                    if (!locked) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { sayWhatWasMissed(repository) }
                }

                var drawingFrom by rememberSaveable { mutableStateOf<Uri?>(null) }
                drawingFrom?.takeUnless { locked }?.let { from ->
                    key(from) {
                        ReceivedDrawing(from, repository, onDismiss = { drawingFrom = null }) { newId ->
                            drawingFrom = null
                            navController.navigate("editor/$newId") { launchSingleTop = true }
                        }
                    }
                }
                var pendingImport by remember { mutableStateOf<Pair<String, Uri>?>(null) }
                val importScope = rememberCoroutineScope()

                LaunchedEffect(pendingWidgetNoteId, pendingViewUri, locked) {
                    if (locked) return@LaunchedEffect
                    val viewUri = pendingViewUri
                    if (viewUri != null) {
                        if (withContext(Dispatchers.IO) { isBackupFile(this@MainActivity, viewUri) }) {
                            restoreFrom = viewUri
                            showBackup = true
                            pendingViewUri = null
                            return@LaunchedEffect
                        }
                        if (withContext(Dispatchers.IO) { isDrawingFile(this@MainActivity, viewUri) }) {
                            drawingFrom = viewUri
                            pendingViewUri = null
                            return@LaunchedEffect
                        }
                        val name = withContext(Dispatchers.IO) { resolveBoardImportName(this@MainActivity, viewUri) }
                        val isText = name.endsWith(".txt", ignoreCase = true) || name.endsWith(".md", ignoreCase = true) ||
                            contentResolver.getType(viewUri).orEmpty().startsWith("text/")
                        if (isText) {
                            pendingImport = name to viewUri
                        } else {
                            PaperSonarController.show(
                                message = getString(R.string.not_our_file),
                                tone = SonarTone.DESTRUCTIVE,
                                morphIcon = PaperIcons.MorphCloseX
                            )
                        }
                        pendingViewUri = null
                        return@LaunchedEffect
                    }
                    val targetNoteId = pendingWidgetNoteId ?: return@LaunchedEffect
                    val isLocked = targetNoteId > 0L && repository.isNoteLocked(targetNoteId)
                    pendingWidgetNoteId = null
                    if (targetNoteId > 0L) {
                        if (isLocked) {
                            BiometricHelper.authenticate(
                                activity = this@MainActivity,
                                title = getString(R.string.locked_note),
                                subtitle = getString(R.string.verify_open_note),
                                requireLockedKey = true,
                                onSuccess = {
                                    navController.navigate("editor/$targetNoteId") {
                                        launchSingleTop = true
                                    }
                                }
                            )
                        } else {
                            navController.navigate("editor/$targetNoteId") {
                                launchSingleTop = true
                            }
                        }
                    }
                }

                if (!locked && pendingPictures.isNotEmpty()) {
                    SharedPicturesQuestion(pendingPictures.size, onDismiss = { pendingPictures = emptyList() }) { isFull ->
                        val uris = pendingPictures
                        pendingPictures = emptyList()
                        importScope.launch {
                            val (newId, failed) = app.appScope.async { noteFromPictures(applicationContext, repository, uris, isFull) }.await()
                            if (failed > 0) {
                                PaperSonarController.show(message = getString(R.string.picture_add_failed), tone = SonarTone.DESTRUCTIVE)
                            }
                            newId?.let { navController.navigate("editor/$it") { launchSingleTop = true } }
                        }
                    }
                }

                pendingImport?.let { (importName, importUri) ->
                    PaperAlertDialog(
                        onDismissRequest = { pendingImport = null },
                        containerColor = PaperPalette.SurfaceCard,
                        title = { Text(stringResource(R.string.import_question), color = PaperPalette.PrimaryInk) },
                        text = {
                            Text(
                                stringResource(R.string.import_question_about, importName),
                                color = PaperPalette.MutedOliveTaupe
                            )
                        },
                        confirmButton = {
                            PaperButton(
                                primary = true,
                                onClick = {
                                    pendingImport = null
                                    importScope.launch {
                                        runCatching {
                                            boardViewModel.importFiles(boardViewModel.fileImport(this@MainActivity), listOf(importUri), null)
                                        }.onSuccess { report ->
                                            val problem = report.problems.firstOrNull()
                                            PaperSonarController.show(
                                                message = problem?.reason ?: getString(R.string.imported_note),
                                                tone = if (problem == null) SonarTone.SUCCESS else SonarTone.WARNING,
                                                morphIcon = if (problem == null) PaperIcons.MorphCheck else PaperIcons.MorphCloseX
                                            )
                                            report.noteIds.firstOrNull()?.let { newId ->
                                                navController.navigate("editor/$newId") { launchSingleTop = true }
                                            }
                                        }.onFailure {
                                            PaperSonarController.show(
                                                message = getString(R.string.import_failed),
                                                tone = SonarTone.DESTRUCTIVE,
                                                morphIcon = PaperIcons.MorphCloseX
                                            )
                                        }
                                    }
                                }
                            ) { Text(getString(R.string.import_file)) }
                        },
                        dismissButton = {
                            PaperButton(onClick = { pendingImport = null }) { Text(getString(R.string.cancel)) }
                        }
                    )
                }



                val touchCell = androidx.compose.ui.platform.LocalDensity.current.density * 40f
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(PaperPalette.BoardCanvas)
                        .pointerInput(touchCell) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val down = event.changes.firstOrNull { it.changedToDown() }
                                    if (down != null) {
                                        PaperSonarController.noteTouch(
                                            "cell:${(down.position.x / touchCell).toInt()},${(down.position.y / touchCell).toInt()}"
                                        )
                                    }
                                }
                            }
                        }
                ) {
                    val intro by FirstStart.intro.collectAsStateWithLifecycle()
                    NewUnderTheFinger(intro)
                    SharedTransitionLayout(if (intro == Intro.Hidden) Modifier else Modifier.clearAndSetSemantics { }) {
                        CompositionLocalProvider(LocalSharedTransitionScope provides this, LocalPageBurn provides pageBurn) {
    NavHost(
                            navController = navController,
                            startDestination = ROUTE_BOARD,
                            enterTransition = { EnterTransition.None },
                            exitTransition = { veilOut(targetColor = BehindPage) },
                            popEnterTransition = { unveilIn(initialColor = BehindPage) },
                            popExitTransition = { ExitTransition.None },
                            predictivePopEnterTransition = { unveilIn(swipeSpec(), initialColor = BehindPage) },
                            predictivePopExitTransition = { ExitTransition.None }
                        ) {
                            composable(ROUTE_BOARD) { boardEntry ->
                                CompositionLocalProvider(LocalNavVisibilityScope provides this, LocalIsCurrentPage provides { navController.currentBackStackEntry?.id == boardEntry.id }) {
    MainBoardScreen(
                                    viewModel = boardViewModel,
                                    onOpenNote = { noteId ->
                                        go(boardEntry, "editor/$noteId")
                                    },
                                    onOpenSettings = {
                                        go(boardEntry, ROUTE_SETTINGS)
                                    },
                                    onBackUp = { showBackup = true },
                                    onOpenTrash = { go(boardEntry, ROUTE_TRASH) },
                                    onOpenDrawing = { pendingViewUri = it }
                                )
    }
                            }
    
                            composable(ROUTE_SETTINGS) { settingsEntry ->
                                CompositionLocalProvider(LocalNavVisibilityScope provides this, LocalIsCurrentPage provides { navController.currentBackStackEntry?.id == settingsEntry.id }) {
                                    SharedPage("settings", PaperPalette.BoardCanvas, PageSource(PaperPalette.AddButtonFill, 20.dp)) {
                                        SettingsScreen(
                                            viewModel = boardViewModel,
                                            onNavigateBack = { leave(settingsEntry) },
                                            onOpenTrash = { go(settingsEntry, ROUTE_TRASH) },
                                            onOpenNote = openNote,
                                            onOpenFolder = openFolder
                                        )
                                    }
                                }
                            }

                            composable(ROUTE_TRASH) { trashEntry ->
                                CompositionLocalProvider(LocalNavVisibilityScope provides this, LocalIsCurrentPage provides { navController.currentBackStackEntry?.id == trashEntry.id }) {
                                    SharedPage("trash", PaperPalette.BoardCanvas, PageSource(PaperPalette.CanvasWell, PaperTokens.CornerSmall)) {
                                        TrashScreen(
                                            viewModel = boardViewModel,
                                            onNavigateBack = { leave(trashEntry) },
                                            onOpenNote = openNote
                                        )
                                    }
                                }
                            }

                            composable(
                                route = ROUTE_EDITOR,
                                arguments = listOf(
                                    navArgument("noteId") { type = NavType.LongType }
                                )
                            ) { backStackEntry ->
                                val noteId = backStackEntry.arguments?.getLong("noteId") ?: return@composable
                                val editorViewModel: NoteEditorViewModel = viewModel(
                                    key = "editor_$noteId",
                                    factory = NoteEditorViewModel.Factory(noteId, repository) {
                                        boardViewModel.uiState.value.notes.firstOrNull { it.note.id == noteId }
                                    }
                                )
    
                                var origin by rememberSaveable(noteId, stateSaver = PageOriginSaver) { mutableStateOf(NoteTransitionKeys.take(noteId)) }
                                val isStaying = transition.targetState != EnterExitState.PostExit
                                LaunchedEffect(isStaying) {
                                    if (isStaying) {
                                        boardViewModel.noteIsOpen()
                                        return@LaunchedEffect
                                    }
                                    editorViewModel.keep()
                                    boardViewModel.noteWasLeft(noteId, editorViewModel.lastEdit())
                                }
                                LaunchedEffect(noteId) {
                                    snapshotFlow { transition.currentState == EnterExitState.Visible && transition.targetState == EnterExitState.Visible }.first { it }
                                    editorViewModel.uiState.first { !it.isBlank }
                                    origin = PageOrigin(NoteTransitionKeys.cardKey(noteId))
                                }
    CompositionLocalProvider(LocalNavVisibilityScope provides this, LocalIsCurrentPage provides { navController.currentBackStackEntry?.id == backStackEntry.id }) {
    val pageColor by remember(editorViewModel) { editorViewModel.uiState.map { it.colorHex }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(remember(editorViewModel) { editorViewModel.uiState.value.colorHex })
    val source = when (origin.key) {
        NoteTransitionKeys.ADD_BUTTON -> addButtonSource()
        NoteTransitionKeys.cardKey(noteId) -> cardSource(noteId, pageColor)
        else -> PageSource(PaperPalette.NoteWell, PaperTokens.Touch / 2)
    }
    var isTrashed by remember { mutableStateOf(false) }
    SharedPage(origin.key, PaperPalette.colorFromHex(pageColor), source, origin.from, { PaperFolds.message.takeIf { isTrashed } }) {
    NoteEditorScreen(
                                    viewModel = editorViewModel,
                                    onNavigateBack = {
                                        boardViewModel.noteWasLeft(noteId, editorViewModel.lastEdit())
                                        leave(backStackEntry)
                                    },
                                    onBackUp = { showBackup = true },
                                    onDuplicated = { copy ->
                                        val copyId = copy.noteId
                                        PaperSonarController.show(
                                            message = getString(
                                                when {
                                                    copy.hasTimer && copy.leftReminder -> R.string.copied_with_timer_only
                                                    copy.hasTimer -> R.string.copied_with_timer
                                                    copy.leftReminder -> R.string.copied_without_reminder
                                                    else -> R.string.note_duplicated
                                                }
                                            ),
                                            tone = SonarTone.SUCCESS,
                                            icon = PaperIcons.Duplicate
                                        )
                                        boardViewModel.showWhenReady(copyId)
                                        NoteTransitionKeys.opensFrom(copyId, NoteTransitionKeys.copyKey(noteId))
                                        navController.navigate("editor/$copyId") {
                                            popUpTo("editor/$noteId") { inclusive = true }
                                        }
                                    },
                                    onDeleted = { left ->
                                        if (VoicePlayer.now.value?.noteId == noteId) VoicePlayer.stop()
                                        isTrashed = true
                                        boardViewModel.trashFromEditor(left)
                                        leave(backStackEntry)
                                    },
                                    onClosed = { reason ->
                                        when (reason) {
                                            NoteClosed.SelfDestructed -> PaperSonarController.show(
                                                message = getString(R.string.note_self_destructed),
                                                tone = SonarTone.DESTRUCTIVE
                                            )
                                            NoteClosed.InTrash -> PaperSonarController.show(
                                                message = getString(R.string.note_in_trash),
                                                actionLabel = getString(R.string.open_trash),
                                                onAction = {
                                                    navController.navigate(ROUTE_TRASH) { launchSingleTop = true }
                                                }
                                            )
                                        }
                                        PaperSheetRegistry.closeForLock()
                                        navController.popBackStack("editor/$noteId", inclusive = true)
                                    }
                                )
    }
    }
                            }
                        }
                        }
                    }
                    BurnAbovePages(pageBurn)
                    if (!locked) VoicePillHost(navController, openNote)
                    AnimatedVisibility(
                        visible = intro != Intro.Hidden,
                        enter = scaleIn(PaperMotion.open(), 0.1f, IntoAddButton) + fadeIn(PaperMotion.fade()),
                        exit = scaleOut(PaperMotion.back(), 0.1f, IntoAddButton) + fadeOut(PaperMotion.back())
                    ) {
                        val isFirst = remember { FirstStart.intro.value != Intro.Again }
                        IntroPages(isFirst, onRestore = {
                            onlyRestore = true
                            showBackup = true
                        })
                    }

                }
            }
}
val padlock = remember { PadlockPlace() }
UnlockReveal(locked, padlock)
if (locked) {
    AppLockScreen(this@MainActivity, padlock)
    LaunchedEffect(Unit) { firstFrame.release() }
}
}
}
        }
    }

    private suspend fun sayWhatWasMissed(repository: NoteRepository) {
        val missed = runCatching { withContext(Dispatchers.IO) { repository.reminders.takeMissed() } }.getOrDefault(0)
        if (missed == 0) return
        PaperSonarController.show(
            message = resources.getQuantityString(R.plurals.reminders_missed, missed, missed),
            tone = SonarTone.WARNING,
            icon = PaperIcons.Bell,
            actionLabel = getString(R.string.turn_on),
            onAction = { openNotificationSettings(this, ReminderNotices.REMINDERS) }
        )
    }

    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val isOpen = !FontStyleStore.appLockEnabled.value || AppLockSession.isUnlocked.value
        if (isOpen && KeyShortcuts.press(event)) return true
        if (super.dispatchKeyEvent(event)) return true
        if (event.keyCode != KeyEvent.KEYCODE_ESCAPE || event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) return false
        onBackPressedDispatcher.onBackPressed()
        return true
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        OverlayGuard.watch(event)
        if (event.actionMasked == MotionEvent.ACTION_DOWN) SplashName.touched()
        return super.dispatchTouchEvent(event)
    }

    override fun onStart() {
        super.onStart()
        (application as PaperTabsApp).removeExpiredNotes()
        removeSharedPictures()
        IconSwap.isBack()
        AppLockSession.onForeground()
    }

    override fun onDestroy() {
        AppLockSession.removeCover(cover)
        super.onDestroy()
    }

    private fun removeSharedPictures() {
        lifecycleScope.launch(Dispatchers.IO) {
            NotePngShareHelper.cleanupTempFiles(applicationContext, SHARED_FOR_MS)
            delay(SHARED_FOR_MS)
            NotePngShareHelper.cleanupTempFiles(applicationContext, SHARED_FOR_MS)
        }
    }

    private fun coverContent() {
        contentView.visibility = View.INVISIBLE
        isCovered = true
        removeSharedPictures()
        PaperSheetRegistry.closeForLock()
    }

    override fun onPause() {
        super.onPause()
        if (AppLockSession.hidesFromRecents) {
            isVeiled = true
            contentView.visibility = View.INVISIBLE
        }
    }

    override fun onResume() {
        super.onResume()
        if (isVeiled) {
            isVeiled = false
            if (!isCovered) contentView.visibility = View.VISIBLE
        }
        AppLockSession.endBriefExit()
    }

    override fun onStop() {
        super.onStop()
        readingAhead?.cancel()
        if (isChangingConfigurations) return
        IconSwap.left(this, pageNow())
        VoicePlayer.forgetIfLocked()
        AppLockSession.onBackground()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingWidgetNoteId?.let { outState.putLong(EXTRA_NOTE_ID, it) }
        pendingKeepNoteId?.let { outState.putLong(EXTRA_KEEP_NOTE_ID, it) }
        pendingViewUri?.let { outState.putString(WAITING_FILE, it.toString()) }
        outState.putStringArray(WAITING_PICTURES, pendingPictures.map { it.toString() }.toTypedArray())
        pendingKeepTime?.let { outState.putLong(EXTRA_KEEP_TIME, it) }
        outState.putBoolean(EXTRA_BACK_UP, pendingBackup)
        outState.putBoolean(EXTRA_RECORD, pendingRecord)
        outState.putStringArray(WAITING_AUDIO, pendingAudio.map { it.toString() }.toTypedArray())
        if (!isChangingConfigurations) IconSwap.keep(this, outState)
    }

    private fun restoreWaiting(state: Bundle) {
        pendingWidgetNoteId = state.getLong(EXTRA_NOTE_ID).takeIf { it > 0L }
        pendingKeepNoteId = state.getLong(EXTRA_KEEP_NOTE_ID).takeIf { it > 0L }
        pendingViewUri = state.getString(WAITING_FILE)?.let(Uri::parse)
        pendingPictures = state.getStringArray(WAITING_PICTURES).orEmpty().map(Uri::parse)
        pendingKeepTime = state.getLong(EXTRA_KEEP_TIME).takeIf { it > 0L }
        pendingBackup = state.getBoolean(EXTRA_BACK_UP)
        pendingRecord = state.getBoolean(EXTRA_RECORD)
        pendingAudio = state.getStringArray(WAITING_AUDIO).orEmpty().map(Uri::parse)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractWidgetIntent(intent)
    }

    private fun pageOf(entry: NavBackStackEntry): String? = when (val route = entry.destination.route) {
        ROUTE_SETTINGS, ROUTE_TRASH -> route
        ROUTE_BOARD, null -> null
        else -> entry.arguments?.getLong("noteId")?.takeIf { it > 0L }?.let { "editor/$it" }
    }

    private fun extractWidgetIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action == Intent.ACTION_VIEW) {
            pendingViewUri = intent.data?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }
            intent.data = null
            return
        }
        if (intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SEND_MULTIPLE) {
            val sent = if (intent.action == Intent.ACTION_SEND) {
                listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            } else {
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            }
            if (intent.type.orEmpty().startsWith("image/")) pendingPictures = fromOthers(sent)
            if (intent.type.orEmpty().startsWith("audio/")) pendingAudio = fromOthers(sent)
            if (intent.type == SketchShare.TYPE) pendingViewUri = fromOthers(sent).firstOrNull()
            intent.removeExtra(Intent.EXTRA_STREAM)
            return
        }
        if (!OwnIntents.isOurs(this, intent)) return
        if (intent.getBooleanExtra(EXTRA_BACK_UP, false)) {
            pendingBackup = true
            intent.removeExtra(EXTRA_BACK_UP)
            return
        }
        val keepId = intent.getLongExtra(EXTRA_KEEP_NOTE_ID, -1L)
        if (keepId > 0L) {
            pendingKeepTime = intent.getLongExtra(EXTRA_KEEP_TIME, 0L).takeIf { it > 0L }
            pendingKeepNoteId = keepId
            intent.removeExtra(EXTRA_KEEP_NOTE_ID)
            return
        }
        if (intent.getBooleanExtra(EXTRA_RECORD, false)) {
            pendingRecord = true
            intent.removeExtra(EXTRA_RECORD)
        }
        val noteId = intent.getLongExtra(EXTRA_NOTE_ID, -1L)
        if (noteId > 0L) {
            pendingWidgetNoteId = noteId
            intent.removeExtra(EXTRA_NOTE_ID)
        }
    }
}

@Composable
private fun ZoneQuestion(onAnswer: (Boolean) -> Unit) {
    PaperAlertDialog(
        onDismissRequest = { onAnswer(true) },
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        title = { Text(stringResource(R.string.zone_title)) },
        text = { Text(stringResource(R.string.zone_about)) },
        confirmButton = {
            PaperButton(primary = true, onClick = { onAnswer(true) }) { Text(stringResource(R.string.zone_keep)) }
        },
        dismissButton = {
            PaperButton(onClick = { onAnswer(false) }) { Text(stringResource(R.string.zone_move)) }
        }
    )
}
