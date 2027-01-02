// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.TextLimits
import xyz.liecosys.papertabs.data.cleanLine
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperFieldShape
import xyz.liecosys.papertabs.ui.components.PaperKeyboard
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.brandTyping
import xyz.liecosys.papertabs.ui.components.paperTextFieldColors
import xyz.liecosys.papertabs.ui.theme.PaperPalette

internal fun folderCalled(name: String, parentId: Long?, folders: List<FolderEntity>, except: Long? = null): FolderEntity? =
    folders.firstOrNull { it.id != except && it.parentId == parentId && it.name.trim().equals(name.trim(), ignoreCase = true) }

internal fun wholeName(name: String) = TextFieldValue(name, TextRange(0, name.length))

private fun TextFieldValue.asName(): TextFieldValue {
    val clean = cleanLine(text, TextLimits.FOLDER)
    if (clean == text) return this
    val end = (selection.end - (text.length - clean.length)).coerceIn(0, clean.length)
    return TextFieldValue(clean, TextRange(end))
}

@Composable
internal fun FolderNameField(
    value: TextFieldValue,
    onValue: (TextFieldValue) -> Unit,
    taken: FolderEntity?,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    PaperKeyboard {
        OutlinedTextField(
            value = value,
            visualTransformation = brandTyping(),
            onValueChange = { onValue(it.asName()) },
            label = { Text(stringResource(R.string.folder_name)) },
            isError = taken != null,
            supportingText = taken?.let {
                {
                    Text(
                        text = stringResource(R.string.folder_exists, it.name),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
            },
            singleLine = true,
            shape = PaperFieldShape,
            colors = paperTextFieldColors(),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = modifier.focusRequester(focus)
        )
    }
}

@Composable
internal fun FolderNameDialog(
    title: String,
    confirm: String,
    start: String,
    takenBy: (String) -> FolderEntity?,
    onSave: (name: String, onFailed: () -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    var name by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(wholeName(start)) }
    var isSaving by remember { mutableStateOf(false) }
    val taken = takenBy(name.text).takeUnless { isSaving }
    val canSave = name.text.isNotBlank() && taken == null && !isSaving
    val save = {
        if (canSave) {
            isSaving = true
            onSave(name.text.trim()) { isSaving = false }
        }
    }
    PaperAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PaperPalette.BoardCanvas,
        title = { Text(title, color = PaperPalette.PrimaryInk) },
        text = { FolderNameField(name, { name = it }, taken, save, Modifier.fillMaxWidth()) },
        confirmButton = {
            PaperButton(primary = true, enabled = canSave, onClick = save) { Text(confirm) }
        },
        dismissButton = {
            PaperButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}
