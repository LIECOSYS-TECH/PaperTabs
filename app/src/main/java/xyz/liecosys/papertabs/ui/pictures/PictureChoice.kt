// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.pictures

import xyz.liecosys.papertabs.ui.board.PassphraseField
import xyz.liecosys.papertabs.data.security.PassphraseTier
import xyz.liecosys.papertabs.data.security.PassphraseMeter
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.autofill.ContentType
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.sketch.SketchFormat
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperChip
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.theme.PaperPalette

private fun nameOf(format: SketchFormat) = when (format) {
    SketchFormat.Svg -> R.string.as_svg
    SketchFormat.Pdf -> R.string.as_pdf
    SketchFormat.Png -> R.string.as_png
}

private fun aboutOf(format: SketchFormat) = when (format) {
    SketchFormat.Svg -> R.string.as_svg_about
    SketchFormat.Pdf -> R.string.as_pdf_about
    SketchFormat.Png -> R.string.as_png_about
}

@Composable
internal fun DrawingFormats(chosen: SketchFormat, hasTitle: Boolean = true, onChoose: (SketchFormat) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (hasTitle) Text(stringResource(R.string.drawings_as), style = MaterialTheme.typography.bodyMedium, color = PaperPalette.PrimaryInk)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SketchFormat.entries.forEach { PaperChip(stringResource(nameOf(it)), it == chosen, { onChoose(it) }) }
        }
        Text(stringResource(aboutOf(chosen)), style = MaterialTheme.typography.bodySmall, color = PaperPalette.MutedOliveTaupe)
    }
}

@Composable
internal fun PictureChoice(asksFormat: Boolean, onDismiss: () -> Unit, onChoose: (Boolean, SketchFormat) -> Unit) {
    var format by rememberSaveable { mutableStateOf(SketchFormat.Svg) }
    PaperAlertDialog(
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.include_pictures_question)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.include_pictures_about))
                if (asksFormat) DrawingFormats(format) { format = it }
            }
        },
        dismissButton = { PaperButton(onClick = { onChoose(false, format) }) { Text(stringResource(R.string.text_only)) } },
        confirmButton = { PaperButton(primary = true, onClick = { onChoose(true, format) }) { Text(stringResource(R.string.with_pictures)) } }
    )
}

@Composable
internal fun ShareDrawing(onDismiss: () -> Unit, onShareFile: (String?) -> Unit, onChoose: (SketchFormat) -> Unit) {
    var format by rememberSaveable { mutableStateOf<SketchFormat?>(null) }
    var isLocked by rememberSaveable { mutableStateOf(false) }
    var passphrase by remember { mutableStateOf("") }
    var isShown by remember { mutableStateOf(true) }
    val context = LocalContext.current
    val meter by produceState<PassphraseMeter?>(null) { value = PassphraseMeter.load(context) }
    val chosen = format
    val strength = remember(passphrase, meter) { meter?.measure(passphrase) }
    val share = {
        if (chosen != null) onChoose(chosen) else if (!isLocked) onShareFile(null) else if (passphrase.isNotEmpty()) onShareFile(passphrase)
    }
    PaperAlertDialog(
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.share_drawing)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PaperChip(stringResource(R.string.as_papertabs), chosen == null, { format = null })
                    SketchFormat.entries.forEach { PaperChip(stringResource(nameOf(it)), it == chosen, { format = it }) }
                }
                Text(
                    stringResource(chosen?.let(::aboutOf) ?: R.string.as_papertabs_about),
                    style = MaterialTheme.typography.bodySmall, color = PaperPalette.MutedOliveTaupe
                )
                if (chosen == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PaperChip(stringResource(R.string.drawing_open), !isLocked, { isLocked = false })
                        PaperChip(stringResource(R.string.drawing_with_passphrase), isLocked, { isLocked = true })
                    }
                    Text(
                        stringResource(if (isLocked) R.string.drawing_with_passphrase_about else R.string.drawing_open_about),
                        style = MaterialTheme.typography.bodySmall, color = PaperPalette.MutedOliveTaupe
                    )
                    if (isLocked) {
                        PassphraseField(
                            value = passphrase,
                            onValueChange = { passphrase = it },
                            label = stringResource(R.string.drawing_passphrase),
                            isShown = isShown,
                            onShownChange = { isShown = it },
                            enabled = true,
                            contentType = ContentType.NewPassword,
                            imeAction = ImeAction.Done,
                            onAction = share
                        )
                        if (strength?.tier == PassphraseTier.WEAK) {
                            Text(stringResource(R.string.drawing_weak), style = MaterialTheme.typography.bodySmall, color = PaperPalette.DeleteIconTint)
                        }
                    }
                    Text(stringResource(R.string.drawing_erased_note), style = MaterialTheme.typography.bodySmall, color = PaperPalette.MutedOliveTaupe)
                }
            }
        },
        dismissButton = { PaperButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        confirmButton = {
            PaperButton(primary = true, enabled = chosen != null || !isLocked || passphrase.isNotEmpty(), onClick = share) { Text(stringResource(R.string.share)) }
        }
    )
}
