// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.security

import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import xyz.liecosys.papertabs.ui.components.PaperButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ManageSpaceActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        FontStyleStore.init(this)
        if (FontStyleStore.flagSecureEnabled.value) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        }

        val repository = (application as PaperTabsApp).repository

        setContent {
            val fontStyle by FontStyleStore.currentStyle.collectAsStateWithLifecycle()
            val themeMode by FontStyleStore.themeMode.collectAsStateWithLifecycle()
            val appLockEnabled by FontStyleStore.appLockEnabled.collectAsStateWithLifecycle()

            var noteCount by remember { mutableIntStateOf(0) }
            var hasLocked by remember { mutableStateOf(false) }
            var showConfirmWipe by remember { mutableStateOf(false) }
            var loaded by remember { mutableStateOf(false) }
            var authed by remember { mutableStateOf(false) }
            val needsAuth = appLockEnabled || hasLocked
            val scope = rememberCoroutineScope()

            fun promptUnlock() {
                if (BiometricHelper.canAuthenticate(this@ManageSpaceActivity)) {
                    BiometricHelper.authenticate(
                        activity = this@ManageSpaceActivity,
                        title = "Verify Identity",
                        subtitle = "Unlock storage tools",
                        onSuccess = { authed = true },
                        onError = { msg ->
                            Toast.makeText(this@ManageSpaceActivity, msg, Toast.LENGTH_SHORT).show()
                        }
                    )
                } else {
                    Toast.makeText(
                        this@ManageSpaceActivity,
                        BiometricHelper.unavailableReason(
                            BiometricHelper.getAuthStatus(this@ManageSpaceActivity)
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }

            LaunchedEffect(Unit) {
                withContext(Dispatchers.IO) {
                    noteCount = runCatching { repository.getActiveNoteCountOnce() }.getOrDefault(0)
                    hasLocked = runCatching { repository.hasAnyLockedNotes() }.getOrDefault(false)
                }
                loaded = true
            }

            LaunchedEffect(loaded) {
                if (loaded && needsAuth && !authed) promptUnlock()
            }

            PaperTabsTheme(fontStyle = fontStyle, themeMode = themeMode) {
PaperSheetProvider {
                if (!loaded) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(PaperPalette.BoardCanvas)
                    )
                } else if (needsAuth && !authed) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(PaperPalette.BoardCanvas)
                            .windowInsetsPadding(WindowInsets.safeDrawing)
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = "PaperTabs Storage Protection",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PaperPalette.PrimaryInk
                            )
                        )
                        Text(
                            text = "Locked. Verify your identity to manage storage.",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 14.sp,
                                color = PaperPalette.MutedOliveTaupe
                            )
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(50))
                                .background(PaperPalette.PastelSkyBlue)
                                .paperPress(pressScale = 0.96f) { promptUnlock() }
                                .padding(16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Unlock",
                                fontWeight = FontWeight.SemiBold,
                                color = PaperPalette.PrimaryInk
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(50))
                                .background(PaperPalette.LineBoxFill)
                                .paperPress(pressScale = 0.96f) { finish() }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Close",
                                fontWeight = FontWeight.Medium,
                                color = PaperPalette.PrimaryInk
                            )
                        }
                    }
                } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(PaperPalette.BoardCanvas)
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(PaperPalette.PastelSkyBlue),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = PaperIcons.BackupShield,
                                contentDescription = null,
                                tint = PaperPalette.PrimaryInk,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "PaperTabs Storage Protection",
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PaperPalette.PrimaryInk
                                )
                            )
                            Text(
                                text = "$noteCount active local note${if (noteCount == 1) "" else "s"}",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = PaperPalette.MutedOliveTaupe
                                )
                            )
                        }
                    }

                    Text(
                        text = "Your notes and post-quantum vault keys are protected against accidental data clearing. Clearing cache is always safe.",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 14.sp,
                            color = PaperPalette.MutedOliveTaupe
                        )
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(50))
                            .background(PaperPalette.PastelMintGreen)
                            .paperBorder(1.dp, PaperPalette.CardBorder, RoundedCornerShape(18.dp))
                            .paperPress(pressScale = 0.96f) {
                                cacheDir.deleteRecursively()
                                Toast.makeText(this@ManageSpaceActivity, "Cache cleared", Toast.LENGTH_SHORT).show()
                            }
                            .padding(16.dp)
                    ) {
                        Column {
                            Text(
                                text = "Clear Temporary Cache",
                                fontWeight = FontWeight.SemiBold,
                                color = PaperPalette.PrimaryInk
                            )
                            Text(
                                text = "Keeps all notes, reminders, and encryption keys intact",
                                fontSize = 12.sp,
                                color = PaperPalette.MutedOliveTaupe
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(50))
                            .background(PaperPalette.DeleteIconBg)
                            .paperBorder(1.dp, PaperPalette.DeleteIconTint.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
                            .paperPress(pressScale = 0.96f) {
                                if (appLockEnabled || hasLocked) {
                                    if (BiometricHelper.canAuthenticate(this@ManageSpaceActivity)) {
                                        BiometricHelper.authenticate(
                                            activity = this@ManageSpaceActivity,
                                            title = "Verify Identity",
                                            subtitle = "Locked notes require authentication before erasing data",
                                            onSuccess = { showConfirmWipe = true },
                                            onError = { msg ->
                                                Toast.makeText(this@ManageSpaceActivity, msg, Toast.LENGTH_SHORT).show()
                                            }
                                        )
                                    } else {
                                        Toast.makeText(
                                            this@ManageSpaceActivity,
                                            BiometricHelper.unavailableReason(
                                                BiometricHelper.getAuthStatus(this@ManageSpaceActivity)
                                            ),
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                } else {
                                    showConfirmWipe = true
                                }
                            }
                            .padding(16.dp)
                    ) {
                        Column {
                            Text(
                                text = "Erase All Notes & Vault Data",
                                fontWeight = FontWeight.SemiBold,
                                color = PaperPalette.DeleteIconTint
                            )
                            Text(
                                text = if (appLockEnabled || hasLocked) {
                                    "Protected by Biometric / Device PIN verification"
                                } else {
                                    "Permanently removes all notes and local database"
                                },
                                fontSize = 12.sp,
                                color = PaperPalette.MutedOliveTaupe
                            )
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(50))
                            .background(PaperPalette.LineBoxFill)
                            .paperPress(pressScale = 0.96f) { finish() }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Close",
                            fontWeight = FontWeight.Medium,
                            color = PaperPalette.PrimaryInk
                        )
                    }
                }
                }

                if (showConfirmWipe) {
                    PaperAlertDialog(
                        shape = RoundedCornerShape(24.dp),
                        titleContentColor = PaperPalette.PrimaryInk,
                        textContentColor = PaperPalette.PrimaryInk,
                        onDismissRequest = { showConfirmWipe = false },
                        title = { Text("Erase all PaperTabs data?") },
                        text = { Text("This permanently deletes every note, locked note, and local encryption key. This cannot be undone.") },
                        confirmButton = {
                            PaperButton(primary = true,
                                onClick = {
                                    showConfirmWipe = false
                                    scope.launch {
                                        (application as PaperTabsApp).performFullWipe(this@ManageSpaceActivity)
                                        Toast.makeText(this@ManageSpaceActivity, "All app data erased", Toast.LENGTH_SHORT).show()
                                        finishAffinity()
                                        android.os.Process.killProcess(android.os.Process.myPid())
                                    }
                                }
                            ) {
                                Text("Erase Everything", color = PaperPalette.DeleteIconTint)
                            }
                        },
                        dismissButton = {
                            PaperButton(onClick = { showConfirmWipe = false }) {
                                Text("Cancel")
                            }
                        }
                    )
                }
            }
}
        }
    }
}
