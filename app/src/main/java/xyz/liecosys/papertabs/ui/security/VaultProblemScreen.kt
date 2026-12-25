// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.security

import xyz.liecosys.papertabs.ui.theme.PaperTokens
import androidx.activity.ComponentActivity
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import xyz.liecosys.papertabs.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.security.VaultInitState
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperFieldShape
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperKeyboard
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.components.paperTextFieldColors
import xyz.liecosys.papertabs.ui.theme.PaperPalette

@Composable
fun VaultProblemScreen(activity: ComponentActivity, state: VaultInitState, onTryAgain: () -> Unit) {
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
                text = stringResource(if (busyOnly) R.string.vault_busy_title else R.string.vault_failed_title),
                style = MaterialTheme.typography.titleLarge.copy(color = PaperPalette.PrimaryInk),
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(if (busyOnly) R.string.vault_busy_body else R.string.vault_failed_body),
                style = MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.MutedOliveTaupe),
                textAlign = TextAlign.Center
            )
            PaperButton(onClick = onTryAgain, primary = true, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.try_again))
            }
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

    if (askErase) EraseByWordDialog(activity, onDismiss = { askErase = false })
}

@Composable
private fun EraseByWordDialog(activity: ComponentActivity, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val word = stringResource(R.string.erase_word)
    val prompt = stringResource(R.string.erase_type_word, word)
    val summary = rememberEraseSummary()
    var typed by remember { mutableStateOf("") }
    var erasing by remember { mutableStateOf(false) }

    PaperAlertDialog(
        onDismissRequest = { if (!erasing) onDismiss() },
        containerColor = PaperPalette.BoardCanvas,
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        title = { Text(stringResource(R.string.erase_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(summary)
                Text(prompt)
                PaperKeyboard {
                    OutlinedTextField(
                        value = typed,
                        onValueChange = { typed = it },
                        singleLine = true,
                        enabled = !erasing,
                        shape = PaperFieldShape,
                        colors = paperTextFieldColors(),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = prompt }
                    )
                }
            }
        },
        confirmButton = {
            PaperButton(
                destructive = true,
                modifier = Modifier.ignoreCoveredTouches(),
                enabled = !erasing && typed.trim() == word,
                onClick = {
                    erasing = true
                    scope.launch { eraseEverythingAndQuit(activity) }
                }
            ) {
                Text(stringResource(R.string.erase_everything))
            }
        },
        dismissButton = {
            PaperButton(onClick = onDismiss, enabled = !erasing) { Text(stringResource(R.string.cancel)) }
        }
    )
}
