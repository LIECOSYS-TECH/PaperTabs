// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.security

import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.DamagedNotes
import xyz.liecosys.papertabs.data.security.VaultInitState
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

@Composable
fun VaultProblemScreen(activity: ComponentActivity, state: VaultInitState, onTryAgain: () -> Unit) {
    val isDamaged = state == VaultInitState.NotesDamaged
    val busyOnly = state is VaultInitState.TransientError
    var askErase by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PaperPalette.BoardCanvas)
            .safeDrawingPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .widthIn(max = 420.dp)
                .verticalScroll(rememberScrollState())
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
                    contentDescription = null,
                    tint = PaperPalette.DeleteIconTint,
                    modifier = Modifier.size(PaperTokens.IconLarge)
                )
            }
            Text(
                text = stringResource(
                    if (busyOnly) R.string.vault_busy_title else if (isDamaged) R.string.notes_damaged_title
                    else R.string.vault_failed_title
                ),
                style = MaterialTheme.typography.titleLarge.copy(color = PaperPalette.PrimaryInk),
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(
                    if (busyOnly) R.string.vault_busy_body else if (isDamaged) R.string.notes_damaged_body else R.string.vault_failed_body
                ),
                style = MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.MutedOliveTaupe),
                textAlign = TextAlign.Center
            )
            PaperButton(
                onClick = { if (isDamaged) restartApp(activity) else onTryAgain() },
                primary = true,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.try_again))
            }
            if (isDamaged) DamagedNotesButtons(activity)
            PaperButton(onClick = { quitApp(activity) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.close_papertabs))
            }
            if (!busyOnly) {
                PaperButton(destructive = true, onClick = { askErase = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.erase_everything))
                }
            }
        }
    }

    if (askErase) EraseEverythingDialog(activity, onBackUp = null, onDismiss = { askErase = false })
}

@Composable
private fun DamagedNotesButtons(activity: ComponentActivity) {
    val context = LocalContext.current
    val app = context.applicationContext as PaperTabsApp
    val resources = LocalResources.current
    val say = { text: Int, tone: SonarTone -> PaperSonarController.show(resources.getString(text), tone = tone) }
    var isWorking by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        app.appScope.launch(Dispatchers.IO) {
            val worked = runCatching { DamagedNotes.save(app, uri) }.isSuccess
            if (worked) say(R.string.notes_damaged_saved, SonarTone.SUCCESS) else say(R.string.notes_damaged_not_saved, SonarTone.WARNING)
        }
    }
    PaperButton(onClick = {
        if (runCatching { AppLockSession.beginBriefExit(); picker.launch("PaperTabs-damaged-notes.zip") }.isFailure) {
            say(R.string.notes_damaged_not_saved, SonarTone.WARNING)
        }
    }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.notes_damaged_save))
    }
    PaperButton(enabled = !isWorking, onClick = {
        isWorking = true
        app.appScope.launch(Dispatchers.Main) {
            val worked = withContext(Dispatchers.IO) { runCatching { DamagedNotes.setAside(app, app.database) }.isSuccess }
            if (worked) restartApp(activity) else say(R.string.notes_damaged_not_moved, SonarTone.WARNING)
            isWorking = false
        }
    }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.notes_damaged_restore))
    }
}
