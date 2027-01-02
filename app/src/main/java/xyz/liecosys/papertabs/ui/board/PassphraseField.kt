// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import android.content.ClipboardManager
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.ui.components.CopiedTextCleaner
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.PaperFieldShape
import xyz.liecosys.papertabs.ui.components.PaperIconButton
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperKeyboard
import xyz.liecosys.papertabs.ui.components.SensitiveClipboard
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.paperTextFieldColors
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

internal fun hasOuterSpace(passphrase: String): Boolean = passphrase != passphrase.trim()

@Composable
internal fun PassphraseField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    isShown: Boolean,
    onShownChange: (Boolean) -> Unit,
    enabled: Boolean,
    contentType: ContentType,
    imeAction: ImeAction,
    onAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val short = remember(clipboard) {
        SensitiveClipboard(clipboard, context.getSystemService(ClipboardManager::class.java)) {
            CopiedTextCleaner.schedule(context.applicationContext)
        }
    }
    CompositionLocalProvider(LocalClipboard provides short) { PaperKeyboard {
        OutlinedTextField(
            value = value,
            onValueChange = { text -> onValueChange(text.filterNot { it == '\n' || it == '\r' }) },
            label = { Text(label) },
            visualTransformation = if (isShown) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                PaperIconButton(
                    onClick = { onShownChange(!isShown) },
                    contentDescription =
                        if (isShown) stringResource(R.string.hide_passphrase) else stringResource(R.string.show_passphrase),
                    stateDescription =
                        if (isShown) stringResource(R.string.passphrase_visible) else stringResource(R.string.passphrase_hidden),
                    selected = isShown,
                    size = 36.dp,
                    modifier = Modifier.padding(end = 8.dp)
                ) {
                    MorphIcon(
                        icon = if (isShown) PaperIcons.MorphEyeOpen else PaperIcons.MorphEyeClosed,
                        contentDescription = null,
                        tint = if (isShown) PaperPalette.AccentTint else PaperPalette.MutedOliveTaupe,
                        modifier = Modifier.size(PaperTokens.IconMedium)
                    )
                }
            },
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Password,
                imeAction = imeAction
            ),
            keyboardActions = KeyboardActions(
                onNext = { if (enabled) onAction() },
                onDone = { if (enabled) onAction() }
            ),
            singleLine = !isShown,
            maxLines = if (isShown) 4 else 1,
            enabled = enabled,
            shape = PaperFieldShape,
            colors = paperTextFieldColors(),
            modifier = modifier
                .fillMaxWidth()
                .semantics { this.contentType = contentType }
        )
    } }
}
