// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package xyz.liecosys.papertabs

import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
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
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import xyz.liecosys.papertabs.ui.components.PaperButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.PaperSonarHost
import xyz.liecosys.papertabs.ui.components.paperPress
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.runtime.CompositionLocalProvider
import xyz.liecosys.papertabs.ui.components.LocalSharedTransitionScope
import xyz.liecosys.papertabs.ui.components.LocalNavVisibilityScope
import xyz.liecosys.papertabs.ui.components.NoteTransitionKeys
import xyz.liecosys.papertabs.ui.components.sharedContainer
import xyz.liecosys.papertabs.ui.theme.ThemeBootstrap
import xyz.liecosys.papertabs.data.AppStorage
import android.widget.Toast

class MainActivity : FragmentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(ThemeBootstrap.wrap(newBase))
    }

    companion object {
        const val EXTRA_NOTE_ID = "extra_note_id"
        const val EXTRA_CREATE_NEW = "extra_create_new"
        private const val ROUTE_BOARD = "board"
        private const val ROUTE_SETTINGS = "settings"
        private const val ROUTE_TRASH = "trash"
        private const val ROUTE_EDITOR = "editor/{noteId}"
    }

    private var pendingWidgetNoteId by mutableStateOf<Long?>(null)
    private var pendingCreateNew by mutableStateOf(false)
    private var pendingViewUri by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        FontStyleStore.init(this)
        FontStyleStore.syncShortcut(this)
        if (FontStyleStore.flagSecureEnabled.value) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        AppLockSession.syncWithPreference(FontStyleStore.appLockEnabled.value)
        NoteReminderScheduler.ensureNotificationChannel(this)
        xyz.liecosys.papertabs.ui.board.NotePngShareHelper.cleanupTempFiles(this)
        extractWidgetIntent(intent)

        val app = application as PaperTabsApp
        val repository = app.repository

        setContent {
            val fontStyle by FontStyleStore.currentStyle.collectAsStateWithLifecycle()
            val themeMode by FontStyleStore.themeMode.collectAsStateWithLifecycle()
            val appLockEnabled by FontStyleStore.appLockEnabled.collectAsStateWithLifecycle()
            val flagSecureEnabled by FontStyleStore.flagSecureEnabled.collectAsStateWithLifecycle()
            val isAppUnlocked by AppLockSession.isUnlocked.collectAsStateWithLifecycle()
            val vaultState by app.vaultState.collectAsStateWithLifecycle()
            var lockError by remember { mutableStateOf<String?>(null) }
            var showVaultResetConfirm by remember { mutableStateOf(false) }
            val scope = rememberCoroutineScope()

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
PaperSheetProvider(pill = true) {

                val currentVaultState = vaultState
                if (currentVaultState is VaultInitState.KeystoreMismatch ||
                    currentVaultState is VaultInitState.CorruptCanary
                ) {
                    val errorMsg = when (currentVaultState) {
                        is VaultInitState.KeystoreMismatch -> currentVaultState.message
                        is VaultInitState.CorruptCanary -> currentVaultState.message
                        else -> "Unable to initialize local vault."
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(PaperPalette.BoardCanvas)
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(CircleShape)
                                    .background(PaperPalette.DeleteIconBg)
                                    .paperBorder(1.dp, PaperPalette.DeleteIconTint.copy(alpha = 0.4f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                MorphIcon(
                                    icon = PaperIcons.MorphLockClosed,
                                    contentDescription = "Vault Error",
                                    tint = PaperPalette.DeleteIconTint,
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                            Text(
                                text = "Your notes can't be unlocked",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PaperPalette.PrimaryInk
                                ),
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "$errorMsg\n\nThis usually happens if app data was restored after an uninstall without the device Keystore key. You can reset the vault to start fresh.",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 14.sp,
                                    color = PaperPalette.MutedOliveTaupe
                                ),
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(PaperPalette.DeleteIconBg)
                                        .paperBorder(1.dp, PaperPalette.DeleteIconTint.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                                        .paperPress(pressScale = 0.94f) {
                                            showVaultResetConfirm = true
                                        }
                                        .padding(horizontal = 20.dp, vertical = 12.dp)
                                ) {
                                    Text(
                                        text = "Reset & Start Fresh",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = PaperPalette.DeleteIconTint
                                        )
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(PaperPalette.LineBoxFill)
                                        .paperBorder(1.dp, PaperPalette.CardBorder, RoundedCornerShape(16.dp))
                                        .paperPress(pressScale = 0.94f) { finish() }
                                        .padding(horizontal = 20.dp, vertical = 12.dp)
                                ) {
                                    Text(
                                        text = "Close",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = PaperPalette.PrimaryInk
                                        )
                                    )
                                }
                            }
                        }
                    }

                    if (showVaultResetConfirm) {
                        PaperAlertDialog(
                            shape = RoundedCornerShape(24.dp),
                            titleContentColor = PaperPalette.PrimaryInk,
                            textContentColor = PaperPalette.PrimaryInk,
                            onDismissRequest = { showVaultResetConfirm = false },
                            containerColor = PaperPalette.BoardCanvas,
                            title = { Text("Reset vault and erase unreadable data?") },
                            text = {
                                Text("This will delete the unreadable database and create a new encryption vault. If you have a .ptabs backup file, you can restore it afterward.")
                            },
                            confirmButton = {
                                PaperButton(primary = true,
                                    onClick = {
                                        showVaultResetConfirm = false
                                        scope.launch {
                                            app.performFullWipe(this@MainActivity)
                                            Toast.makeText(this@MainActivity, "Vault reset. Open PaperTabs again.", Toast.LENGTH_LONG).show()
                                            finishAffinity()
                                            android.os.Process.killProcess(android.os.Process.myPid())
                                        }
                                    }
                                ) {
                                    Text("Reset Vault", color = PaperPalette.DeleteIconTint)
                                }
                            },
                            dismissButton = {
                                PaperButton(onClick = { showVaultResetConfirm = false }) {
                                    Text("Cancel")
                                }
                            }
                        )
                    }
                    return@PaperSheetProvider
                }

                if (appLockEnabled && !isAppUnlocked) {
                    LaunchedEffect(appLockEnabled, isAppUnlocked) {
                        if (BiometricHelper.canAuthenticate(this@MainActivity)) {
                            BiometricHelper.authenticate(
                                activity = this@MainActivity,
                                title = "Unlock PaperTabs",
                                subtitle = "Verify your identity to open your notes",
                                onSuccess = {
                                    lockError = null
                                    AppLockSession.unlock()
                                },
                                onError = { msg -> lockError = msg }
                            )
                        } else {
                            lockError = "Device screen lock was removed. Set a PIN, pattern, or biometric lock in device Settings to unlock PaperTabs."
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(PaperPalette.BoardCanvas)
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(CircleShape)
                                    .background(PaperPalette.PastelSkyBlue)
                                    .paperBorder(1.dp, PaperPalette.CardBorder, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                MorphIcon(
                                    icon = PaperIcons.MorphLockClosed,
                                    contentDescription = "Locked",
                                    tint = PaperPalette.PrimaryInk,
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = "PaperTabs is Locked",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PaperPalette.PrimaryInk
                                )
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = lockError ?: "Authenticate with biometrics or device PIN",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 14.sp,
                                    color = PaperPalette.MutedOliveTaupe
                                ),
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(PaperPalette.FabBackground)
                                    .paperBorder(1.dp, PaperPalette.FabBorder, RoundedCornerShape(16.dp))
                                    .paperPress(pressScale = 0.94f) {
                                        if (BiometricHelper.canAuthenticate(this@MainActivity)) {
                                            BiometricHelper.authenticate(
                                                activity = this@MainActivity,
                                                title = "Unlock PaperTabs",
                                                subtitle = "Verify your identity to open your notes",
                                                onSuccess = {
                                                    lockError = null
                                                    AppLockSession.unlock()
                                                },
                                                onError = { msg -> lockError = msg }
                                            )
                                        } else {
                                            lockError = "Device screen lock was removed. Set a PIN, pattern, or biometric lock in device Settings to unlock PaperTabs."
                                        }
                                    }
                                    .padding(horizontal = 24.dp, vertical = 12.dp)
                            ) {
                                Text(
                                    text = "Unlock",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = PaperPalette.PrimaryInk
                                    )
                                )
                            }
                        }
                    }
                    return@PaperSheetProvider
                }

                val navController = rememberNavController()
                val snackbarHostState = remember { SnackbarHostState() }

                val boardViewModel: MainBoardViewModel = viewModel(
                    factory = MainBoardViewModel.Factory(repository)
                )

                val firstBootPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) {
                    AppLockSession.suppressNextBackgroundLock = false
                }

                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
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
                            AppLockSession.suppressNextBackgroundLock = true
                            firstBootPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                }

                var pendingImport by remember { mutableStateOf<Pair<String, String>?>(null) }
                val importScope = rememberCoroutineScope()

                LaunchedEffect(pendingWidgetNoteId, pendingCreateNew, pendingViewUri) {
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
        }
    }

    override fun onResume() {
        super.onResume()
        AppLockSession.suppressNextBackgroundLock = false
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !AppLockSession.suppressNextBackgroundLock) {
            xyz.liecosys.papertabs.data.security.LockedNoteVault.seal()
        }
        if (!isChangingConfigurations &&
            !AppLockSession.suppressNextBackgroundLock &&
            FontStyleStore.appLockEnabled.value
        ) {
            AppLockSession.lock()
            runCatching {
                xyz.liecosys.papertabs.data.security.NoteCryptoVault.getInstance(applicationContext).clearMemoryCache()
            }
        }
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
