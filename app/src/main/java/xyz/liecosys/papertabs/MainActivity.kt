// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package xyz.liecosys.papertabs

import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.ui.editor.NoteClosed
import android.app.NotificationManager
import android.view.MotionEvent
import xyz.liecosys.papertabs.ui.security.OverlayGuard
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import xyz.liecosys.papertabs.ui.components.PaperButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.semantics.clearAndSetSemantics
import xyz.liecosys.papertabs.ui.components.PaperSheetRegistry
import xyz.liecosys.papertabs.ui.security.AppLockScreen
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import xyz.liecosys.papertabs.data.security.VaultInitState
import xyz.liecosys.papertabs.reminder.NoteReminderScheduler
import xyz.liecosys.papertabs.ui.board.MainBoardScreen
import xyz.liecosys.papertabs.ui.board.MainBoardViewModel
import xyz.liecosys.papertabs.ui.board.decodeSafePlainText
import xyz.liecosys.papertabs.ui.board.resolveBoardImportName
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.editor.NoteEditorScreen
import xyz.liecosys.papertabs.ui.editor.NoteEditorViewModel
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.security.BiometricHelper
import xyz.liecosys.papertabs.ui.settings.SettingsScreen
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.trash.TrashScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import xyz.liecosys.papertabs.ui.board.BackupRestoreDialog
import xyz.liecosys.papertabs.ui.board.NotePngShareHelper
import xyz.liecosys.papertabs.ui.security.FirstFrameHold
import xyz.liecosys.papertabs.ui.security.VaultProblemScreen
import kotlinx.coroutines.withContext
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.runtime.CompositionLocalProvider
import xyz.liecosys.papertabs.ui.components.LocalSharedTransitionScope
import xyz.liecosys.papertabs.ui.components.LocalNavVisibilityScope
import xyz.liecosys.papertabs.ui.components.NoteTransitionKeys
import xyz.liecosys.papertabs.ui.components.sharedContainer
import xyz.liecosys.papertabs.data.AppStorage

class MainActivity : FragmentActivity() {

    companion object {
        const val EXTRA_NOTE_ID = "extra_note_id"
        const val EXTRA_CREATE_NEW = "extra_create_new"
        const val EXTRA_BACK_UP = "extra_back_up"
        const val EXTRA_KEEP_NOTE_ID = "extra_keep_note_id"
        private const val ROUTE_BOARD = "board"
        private const val ROUTE_SETTINGS = "settings"
        private const val ROUTE_TRASH = "trash"
        private const val ROUTE_EDITOR = "editor/{noteId}"
    }

    private var pendingWidgetNoteId by mutableStateOf<Long?>(null)
    private var pendingBackup by mutableStateOf(false)
    private var pendingKeepNoteId by mutableStateOf<Long?>(null)
    private var pendingCreateNew by mutableStateOf(false)
    private var pendingViewUri by mutableStateOf<Uri?>(null)
    private var isVeiled = false
    private var isCovered by mutableStateOf(false)
    private val contentView: View get() = findViewById(android.R.id.content)
    private val cover: () -> Unit = { coverContent() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        OverlayGuard.hideOverlays(window)
        FontStyleStore.init(this)
        if (FontStyleStore.flagSecureEnabled.value) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        setRecentsScreenshotEnabled(!FontStyleStore.appLockEnabled.value)
        AppLockSession.addCover(cover)
        AppLockSession.syncWithPreference(FontStyleStore.appLockEnabled.value)
        NoteReminderScheduler.ensureNotificationChannel(this)
        lifecycleScope.launch(Dispatchers.IO) {
            FontStyleStore.syncShortcutIfIconChanged(applicationContext)
            NotePngShareHelper.cleanupTempFiles(applicationContext)
        }
        extractWidgetIntent(intent)

        val app = application as PaperTabsApp
        val repository = app.repository
        val firstFrame = FirstFrameHold(contentView)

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
PaperSheetProvider(pill = true) {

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
                val snackbarHostState = remember { SnackbarHostState() }

                val boardViewModel: MainBoardViewModel = viewModel(
                    factory = MainBoardViewModel.Factory(repository)
                )

                var showBackup by remember { mutableStateOf(false) }
                LaunchedEffect(boardViewModel) {
                    boardViewModel.uiState.first { it.isLoaded }
                    repeat(2) { withFrameNanos { } }
                    firstFrame.release()
                }
                LaunchedEffect(pendingBackup, locked) {
                    if (pendingBackup && !locked) {
                        pendingBackup = false
                        showBackup = true
                    }
                }
                if (showBackup) {
                    BackupRestoreDialog(
                        viewModel = boardViewModel,
                        onDismiss = { showBackup = false },
                        onStatusMessage = { message ->
                            PaperSonarController.show(
                                message = message,
                                tone = SonarTone.SUCCESS,
                                icon = PaperIcons.BackupShield
                            )
                        }
                    )
                }

                val firstBootPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) {
                    AppLockSession.endBriefExit()
                }

                LaunchedEffect(locked) {
                    if (locked) return@LaunchedEffect
                    val prefs = getSharedPreferences(AppStorage.PREFS_NAME, Context.MODE_PRIVATE)
                    val alreadyAsked = prefs.getBoolean("asked_notification_permission_on_boot", false)
                    val granted = ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!alreadyAsked && !granted) {
                        prefs.edit()
                            .putBoolean("asked_notification_permission_on_boot", true)
                            .apply()
                        AppLockSession.beginBriefExit()
                        firstBootPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }

                val keepScope = rememberCoroutineScope()
                LaunchedEffect(pendingKeepNoteId, locked) {
                    val keepId = pendingKeepNoteId ?: return@LaunchedEffect
                    if (locked) return@LaunchedEffect
                    pendingKeepNoteId = null
                    BiometricHelper.authenticate(
                        activity = this@MainActivity,
                        title = getString(R.string.keep_note_title),
                        subtitle = getString(R.string.keep_note_reason),
                        onSuccess = {
                            keepScope.launch {
                                if (runCatching { repository.setDestruct(keepId, null, null) }.isFailure) {
                                    PaperSonarController.show(
                                        getString(R.string.destruct_failed),
                                        tone = SonarTone.DESTRUCTIVE
                                    )
                                    return@launch
                                }
                                getSystemService(NotificationManager::class.java)
                                    .cancel(NoteReminderScheduler.destructWarnNotificationIdFor(keepId))
                                PaperSonarController.show(getString(R.string.note_kept), tone = SonarTone.SUCCESS)
                            }
                        }
                    )
                }

                var pendingImport by remember { mutableStateOf<Pair<String, String>?>(null) }
                val importScope = rememberCoroutineScope()

                LaunchedEffect(pendingWidgetNoteId, pendingCreateNew, pendingViewUri, locked) {
                    if (locked) return@LaunchedEffect
                    val viewUri = pendingViewUri
                    if (viewUri != null) {
                        pendingViewUri = null
                        val importResult = withContext(Dispatchers.IO) {
                            runCatching {
                                val name = resolveBoardImportName(this@MainActivity, viewUri)
                                val allowed = name.endsWith(".txt", ignoreCase = true) ||
                                    name.endsWith(".md", ignoreCase = true)
                                if (!allowed) {
                                    return@runCatching Result.failure<Pair<String, String>>(
                                        IllegalArgumentException("Only .txt and .md files are supported")
                                    )
                                }
                                val bytes = contentResolver.openInputStream(viewUri)?.use { input ->
                                    input.readNBytes(512 * 1024 + 1)
                                } ?: return@runCatching Result.failure<Pair<String, String>>(
                                    IllegalStateException("Unable to read file")
                                )
                                if (bytes.size > 512 * 1024) {
                                    return@runCatching Result.failure<Pair<String, String>>(
                                        IllegalArgumentException("File is too large (max 512 KB)")
                                    )
                                }
                                val text = decodeSafePlainText(bytes)
                                    ?: return@runCatching Result.failure<Pair<String, String>>(
                                        IllegalArgumentException("Skipped unsupported or non-text file")
                                    )
                                Result.success(name to text)
                            }.getOrElse { Result.failure(it) }
                        }
                        importResult.onSuccess { pending ->
                            pendingImport = pending
                        }.onFailure { err ->
                            PaperSonarController.show(
                                message = err.message ?: "Unable to open file",
                                tone = SonarTone.DESTRUCTIVE,
                                morphIcon = PaperIcons.MorphCloseX
                            )
                        }
                        return@LaunchedEffect
                    }
                    if (pendingCreateNew) {
                        pendingCreateNew = false
                        pendingWidgetNoteId = null
                        boardViewModel.createNewNote { newId ->
                            navController.navigate("editor/$newId") {
                                launchSingleTop = true
                            }
                        }
                        return@LaunchedEffect
                    }
                    val targetNoteId = pendingWidgetNoteId ?: return@LaunchedEffect
                    pendingWidgetNoteId = null
                    if (targetNoteId > 0L) {
                        val isLocked = repository.isNoteLocked(targetNoteId)
                        if (isLocked) {
                            if (BiometricHelper.canAuthenticate(this@MainActivity)) {
                                BiometricHelper.authenticate(
                                    activity = this@MainActivity,
                                    title = "Locked Note",
                                    subtitle = "Verify your identity to open this note",
                                    requireLockedKey = true,
                                    onSuccess = {
                                        navController.navigate("editor/$targetNoteId") {
                                            launchSingleTop = true
                                        }
                                    },
                                    onError = { msg ->
                                        PaperSonarController.show(
                                            message = msg,
                                            tone = SonarTone.WARNING,
                                            morphIcon = PaperIcons.MorphLockClosed
                                        )
                                    }
                                )
                            } else {
                                PaperSonarController.show(
                                    message = "Set a device screen lock to open locked notes",
                                    tone = SonarTone.WARNING,
                                    morphIcon = PaperIcons.MorphLockClosed
                                )
                            }
                        } else {
                            navController.navigate("editor/$targetNoteId") {
                                launchSingleTop = true
                            }
                        }
                    }
                }

                pendingImport?.let { (importName, importText) ->
                    PaperAlertDialog(
                        onDismissRequest = { pendingImport = null },
                        containerColor = PaperPalette.SurfaceCard,
                        shape = RoundedCornerShape(24.dp),
                        title = { Text("Import this file?", color = PaperPalette.PrimaryInk) },
                        text = {
                            Text(
                                "\"$importName\" will be added as a new note.",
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
                                            withContext(Dispatchers.IO) {
                                                boardViewModel.importPlainOrMarkdownText(importName, importText)
                                            }
                                        }.onSuccess { newId ->
                                            PaperSonarController.show(
                                                message = "Imported note",
                                                tone = SonarTone.SUCCESS,
                                                morphIcon = PaperIcons.MorphCheck
                                            )
                                            navController.navigate("editor/$newId") {
                                                launchSingleTop = true
                                            }
                                        }.onFailure { err ->
                                            PaperSonarController.show(
                                                message = err.message ?: "Unable to import file",
                                                tone = SonarTone.DESTRUCTIVE,
                                                morphIcon = PaperIcons.MorphCloseX
                                            )
                                        }
                                    }
                                }
                            ) { Text("Import") }
                        },
                        dismissButton = {
                            PaperButton(onClick = { pendingImport = null }) { Text("Cancel") }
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
                    SharedTransitionLayout {
                        CompositionLocalProvider(LocalSharedTransitionScope provides this) {
    NavHost(
                            navController = navController,
                            startDestination = ROUTE_BOARD,
                            enterTransition = {
                                fadeIn(animationSpec = tween(200)) +
                                    slideInHorizontally(animationSpec = tween(200)) { it / 14 }
                            },
                            exitTransition = {
                                fadeOut(animationSpec = tween(160))
                            },
                            popEnterTransition = {
                                fadeIn(animationSpec = tween(160), initialAlpha = 0.96f)
                            },
                            popExitTransition = {
                                fadeOut(animationSpec = tween(180)) +
                                    slideOutHorizontally(animationSpec = tween(180)) { it / 10 }
                            }
                        ) {
                            composable(ROUTE_BOARD) {
                                CompositionLocalProvider(LocalNavVisibilityScope provides this) {
    MainBoardScreen(
                                    viewModel = boardViewModel,
                                    snackbarHostState = snackbarHostState,
                                    onOpenNote = { noteId ->
                                        navController.navigate("editor/$noteId")
                                    },
                                    onOpenSettings = {
                                        navController.navigate(ROUTE_SETTINGS)
                                    }
                                )
    }
                            }
    
                            composable(
                                ROUTE_SETTINGS,
                                enterTransition = { fadeIn(tween(200)) },
                                exitTransition = { fadeOut(tween(200)) },
                                popEnterTransition = { fadeIn(tween(200)) },
                                popExitTransition = { fadeOut(tween(260, delayMillis = 120)) }
                            ) {
                                CompositionLocalProvider(LocalNavVisibilityScope provides this) {
                                    Box(Modifier.fillMaxSize().sharedContainer("settings", 0.dp)) {
                                        SettingsScreen(
                                            viewModel = boardViewModel,
                                            onNavigateBack = { navController.popBackStack() },
                                            onOpenTrash = { navController.navigate(ROUTE_TRASH) }
                                        )
                                    }
                                }
                            }

                            composable(
                                ROUTE_TRASH,
                                enterTransition = { fadeIn(tween(200)) },
                                exitTransition = { fadeOut(tween(200)) },
                                popEnterTransition = { fadeIn(tween(200)) },
                                popExitTransition = { fadeOut(tween(260, delayMillis = 120)) }
                            ) {
                                CompositionLocalProvider(LocalNavVisibilityScope provides this) {
                                    Box(Modifier.fillMaxSize().sharedContainer("trash", 0.dp)) {
                                        TrashScreen(
                                            viewModel = boardViewModel,
                                            onNavigateBack = { navController.popBackStack() }
                                        )
                                    }
                                }
                            }

                            composable(
                                route = ROUTE_EDITOR,
                                arguments = listOf(
                                    navArgument("noteId") { type = NavType.LongType }
                                ),
                                enterTransition = { fadeIn(animationSpec = tween(200)) },
                                exitTransition = { fadeOut(animationSpec = tween(160)) },
                                popEnterTransition = { fadeIn(animationSpec = tween(120)) },
                                popExitTransition = { fadeOut(animationSpec = tween(420, delayMillis = 120)) }
                            ) { backStackEntry ->
                                val noteId = backStackEntry.arguments?.getLong("noteId") ?: return@composable
                                val editorViewModel: NoteEditorViewModel = viewModel(
                                    key = "editor_$noteId",
                                    factory = NoteEditorViewModel.Factory(noteId, repository)
                                )
    
                                val sharedKey = remember(noteId) { NoteTransitionKeys.consume(noteId) }
    CompositionLocalProvider(LocalNavVisibilityScope provides this) {
    Box(modifier = Modifier.fillMaxSize().sharedContainer(sharedKey, 0.dp)) {
    NoteEditorScreen(
                                    viewModel = editorViewModel,
                                    onNavigateBack = {
                                        navController.popBackStack()
                                    },
                                    onBackUp = { showBackup = true },
                                    onDuplicated = { copyId ->
                                        PaperSonarController.show(
                                            message = "Note duplicated",
                                            tone = SonarTone.SUCCESS,
                                            icon = PaperIcons.Duplicate
                                        )
                                        navController.navigate("editor/$copyId") {
                                            popUpTo("editor/$noteId") { inclusive = true }
                                        }
                                    },
                                    onDeleted = { deletedSnapshot ->
                                        if (deletedSnapshot != null) {
                                            boardViewModel.recordDeletedNote(deletedSnapshot)
                                            PaperSonarController.show(
                                                message = "Moved to Recently Deleted",
                                                tone = SonarTone.DESTRUCTIVE,
                                                morphIcon = PaperIcons.MorphTrashOpen,
                                                actionLabel = "Undo",
                                                onAction = {
                                                    boardViewModel.undoDelete()
                                                    PaperSonarController.show(
                                                        message = "Note restored",
                                                        tone = SonarTone.SUCCESS,
                                                        icon = PaperIcons.RestoreArrow
                                                    )
                                                },
                                                durationMs = 4000L
                                            )
                                        }
                                        navController.popBackStack()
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

                }
            }
}
if (locked) {
    AppLockScreen(this@MainActivity)
    LaunchedEffect(Unit) { firstFrame.release() }
}
}
}
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        OverlayGuard.watch(event)
        return super.dispatchTouchEvent(event)
    }

    override fun onStart() {
        super.onStart()
        (application as PaperTabsApp).removeExpiredNotes()
        AppLockSession.onForeground()
    }

    override fun onDestroy() {
        AppLockSession.removeCover(cover)
        super.onDestroy()
    }

    private fun coverContent() {
        contentView.visibility = View.INVISIBLE
        isCovered = true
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
        if (!isChangingConfigurations) AppLockSession.onBackground()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractWidgetIntent(intent)
    }

    private fun extractWidgetIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            val data = intent.data
            if (data != null) {
                pendingViewUri = data
                intent.data = null
                return
            }
        }
        if (intent?.getBooleanExtra(EXTRA_BACK_UP, false) ?: false) {
            pendingBackup = true
            intent.removeExtra(EXTRA_BACK_UP)
            return
        }
        val keepId = intent?.getLongExtra(EXTRA_KEEP_NOTE_ID, -1L) ?: -1L
        if (keepId > 0L) {
            pendingKeepNoteId = keepId
            intent?.removeExtra(EXTRA_KEEP_NOTE_ID)
            return
        }
        if (intent?.getBooleanExtra(EXTRA_CREATE_NEW, false) ?: false) {
            pendingCreateNew = true
            intent.removeExtra(EXTRA_CREATE_NEW)
            return
        }
        val noteId = intent?.getLongExtra(EXTRA_NOTE_ID, -1L) ?: -1L
        if (noteId > 0L) {
            pendingWidgetNoteId = noteId
            intent?.removeExtra(EXTRA_NOTE_ID)
        }
    }
}
