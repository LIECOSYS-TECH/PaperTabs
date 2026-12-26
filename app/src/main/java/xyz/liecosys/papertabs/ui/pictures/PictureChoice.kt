// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.pictures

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
internal fun ShareDrawing(onDismiss: () -> Unit, onChoose: (SketchFormat) -> Unit) {
    var format by rememberSaveable { mutableStateOf(SketchFormat.Svg) }
    PaperAlertDialog(
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.share_drawing)) },
        text = { DrawingFormats(format, hasTitle = false) { format = it } },
        dismissButton = { PaperButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        confirmButton = { PaperButton(primary = true, onClick = { onChoose(format) }) { Text(stringResource(R.string.share)) } }
    )
}
