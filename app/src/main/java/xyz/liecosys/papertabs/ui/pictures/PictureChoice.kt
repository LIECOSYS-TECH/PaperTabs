// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.pictures

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.security.PassphraseMeter
import xyz.liecosys.papertabs.data.security.PassphraseTier
import xyz.liecosys.papertabs.data.sketch.Bounds
import xyz.liecosys.papertabs.data.sketch.ExportLook
import xyz.liecosys.papertabs.data.sketch.Paper
import xyz.liecosys.papertabs.data.sketch.Sketch
import xyz.liecosys.papertabs.data.sketch.SketchFormat
import xyz.liecosys.papertabs.data.sketch.SketchPicture
import xyz.liecosys.papertabs.ui.board.PassphraseField
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperChip
import xyz.liecosys.papertabs.ui.components.PaperChips
import xyz.liecosys.papertabs.ui.components.PaperSwitchRow
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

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
        if (hasTitle) {
            Text(stringResource(R.string.drawings_as), style = MaterialTheme.typography.bodyMedium, color = PaperPalette.PrimaryInk)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SketchFormat.entries.forEach { PaperChip(stringResource(nameOf(it)), it == chosen, { onChoose(it) }) }
        }
        Text(stringResource(aboutOf(chosen)), style = MaterialTheme.typography.bodySmall, color = PaperPalette.MutedOliveTaupe)
    }
}

@Composable
internal fun PictureChoice(asksFormat: Boolean, onDismiss: () -> Unit, onChoose: (Boolean, SketchFormat) -> Unit) {
    var format by rememberSaveable { mutableStateOf(SketchFormat.Png) }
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
        confirmButton = {
            PaperButton(primary = true, onClick = { onChoose(true, format) }) { Text(stringResource(R.string.with_pictures)) }
        }
    )
}

@Composable
internal fun ShareDrawing(
    sketch: Sketch, window: Bounds?, isPicked: Boolean, onDismiss: () -> Unit, onShareFile: (String?) -> Unit, onChoose: (
        SketchFormat,
        ExportLook
    ) -> Unit
) {
    var format by rememberSaveable { mutableStateOf<SketchFormat?>(SketchFormat.Png) }
    var hasBackground by rememberSaveable { mutableStateOf(!isPicked) }
    var hasPattern by rememberSaveable { mutableStateOf(false) }
    var isSeen by rememberSaveable { mutableStateOf(false) }
    var isSmall by rememberSaveable { mutableStateOf(false) }
    val look = ExportLook(
        hasBackground,
        hasPattern && hasBackground,
        window.takeIf { isSeen },
        if (isSmall) ExportLook.SMALL else ExportLook.LARGE
    )
    var isLocked by rememberSaveable { mutableStateOf(false) }
    var passphrase by remember { mutableStateOf("") }
    var isShown by remember { mutableStateOf(true) }
    val context = LocalContext.current
    val meter by produceState<PassphraseMeter?>(null) { value = PassphraseMeter.load(context) }
    val chosen = format
    val strength = remember(passphrase, meter) { meter?.measure(passphrase) }
    val share = {
        if (chosen != null) onChoose(chosen, look) else if (!isLocked) onShareFile(null)
        else if (passphrase.isNotEmpty()) onShareFile(passphrase)
    }
    PaperAlertDialog(
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.share_drawing)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PaperChips {
                    SketchFormat.entries.forEach { PaperChip(stringResource(nameOf(it)), it == chosen, { format = it }) }
                    PaperChip(stringResource(R.string.as_papertabs), chosen == null, { format = null })
                }
                Text(
                    stringResource(chosen?.let(::aboutOf) ?: R.string.as_papertabs_about),
                    style = MaterialTheme.typography.bodySmall, color = PaperPalette.MutedOliveTaupe
                )
                if (chosen != null) {
                    SharePreview(sketch, look)
                    if (window != null) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PaperChip(stringResource(R.string.share_whole), !isSeen, { isSeen = false })
                        PaperChip(stringResource(R.string.share_seen), isSeen, { isSeen = true })
                    }
                    if (chosen == SketchFormat.Png) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PaperChip(stringResource(R.string.share_large), !isSmall, { isSmall = false })
                        PaperChip(stringResource(R.string.share_small), isSmall, { isSmall = true })
                    }
                    if (chosen != SketchFormat.Pdf) {
                        PaperSwitchRow(stringResource(R.string.share_no_background), !hasBackground) { hasBackground = !it }
                    }
                    if (hasBackground && sketch.paper != Paper.Plain) {
                        PaperSwitchRow(stringResource(R.string.share_pattern), hasPattern) { hasPattern = it }
                    }
                    val hasTiny = remember(sketch) {
                        sketch.used.let { used ->
                            used != null && sketch.items.any {
                                max(it.bounds.width, it.bounds.height) < max(used.width, used.height) / 1_000
                            }
                        }
                    }
                    if (hasTiny && !isSeen && chosen == SketchFormat.Png) {
                        Text(
                            stringResource(R.string.share_tiny_parts),
                            style = MaterialTheme.typography.bodySmall,
                            color = PaperPalette.MutedOliveTaupe
                        )
                    }
                }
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
                            Text(
                                stringResource(R.string.drawing_weak),
                                style = MaterialTheme.typography.bodySmall,
                                color = PaperPalette.DeleteIconTint
                            )
                        }
                    }
                    if (sketch.items.any { it.rubs.isNotEmpty() }) {
                        Text(
                            stringResource(R.string.drawing_erased_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = PaperPalette.MutedOliveTaupe
                        )
                    }
                }
            }
        },
        dismissButton = { PaperButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        confirmButton = {
            PaperButton(
                primary = true,
                enabled = chosen != null || !isLocked || passphrase.isNotEmpty(),
                onClick = share
            ) { Text(stringResource(R.string.share)) }
        }
    )
}

private const val PREVIEW_SIDE = 480

@Composable
private fun SharePreview(sketch: Sketch, look: ExportLook) {
    val context = LocalContext.current
    val picture by produceState<Bitmap?>(null, sketch, look.hasBackground, look.hasPattern, look.window) {
        value = withContext(Dispatchers.Default) {
            runCatching { SketchPicture.drawn(context, sketch, PREVIEW_SIDE, isDark = false, look = look) }.getOrNull()
        }
    }
    val light = PaperPalette.CanvasWell
    val dark = PaperPalette.ControlBorder.copy(alpha = 0.35f)
    Box(Modifier.fillMaxWidth().height(140.dp), contentAlignment = Alignment.Center) {
        picture?.let { bitmap ->
            Image(
                bitmap.asImageBitmap(), contentDescription = null,
                modifier = Modifier.aspectRatio(
                    bitmap.width.toFloat() / bitmap.height,
                    matchHeightConstraintsFirst = true
                ).clip(RoundedCornerShape(PaperTokens.CornerSmall)).drawBehind {
                    if (look.hasBackground) return@drawBehind
                    val side = 8.dp.toPx()
                    drawRect(light)
                    for (row in 0..(size.height / side).toInt()) for (column in 0..(size.width / side).toInt()) {
                        if ((row + column) % 2 == 0) drawRect(dark, Offset(column * side, row * side), Size(side, side))
                    }
                }
            )
        }
    }
}
