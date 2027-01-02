// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.sketch.SketchPicture
import xyz.liecosys.papertabs.data.sketch.SketchView
import xyz.liecosys.papertabs.data.sketch.Spot
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperKeyboard
import xyz.liecosys.papertabs.ui.components.PaperMenuRow
import xyz.liecosys.papertabs.ui.components.PaperMenuSheet
import xyz.liecosys.papertabs.ui.components.PaperRoundButton
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.PaperTapSurface
import xyz.liecosys.papertabs.ui.components.SpokenField
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.brandTyping
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

private val SpotWidth = 56.dp
private val SpotHeight = 72.dp
private const val MOST_NAME = 40
private const val PREPARED_SPOTS = 3

@Composable
internal fun SpotSheet(isOpen: Boolean, onClose: () -> Unit, session: SketchSession, onFull: () -> Unit) {
    var naming by remember { mutableStateOf<Spot?>(null) }
    val resources = LocalResources.current
    LaunchedEffect(isOpen, session.sketch.spots) {
        session.lookedAt = if (isOpen) session.sketch.spots.sortedBy { !it.isLast }.take(PREPARED_SPOTS)
            .map { SketchView(it.x, it.y, it.scale) } else emptyList()
    }
    PaperMenuSheet(isOpen, onClose) {
        Text(
            stringResource(R.string.saved_spots),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
        if (!session.isViewOnly) {
            PaperMenuRow(stringResource(R.string.keep_spot), PaperIcons.MorphPlus, onClick = { if (!session.keepSpot()) onFull() })
        }
        session.sketch.spots.sortedBy { !it.isLast }.forEach { spot ->
            val name = if (spot.isLast) stringResource(R.string.last_spot) else spot.name.ifEmpty {
                stringResource(R.string.spot_name, spot.number)
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                PaperTapSurface(
                    onClick = {
                        onClose()
                        session.fly(spot)
                    },
                    shape = RoundedCornerShape(PaperTokens.CornerSmall),
                    outer = Modifier.weight(1f),
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        SpotPicture(session, spot)
                        Text(name, modifier = Modifier.padding(start = 12.dp), maxLines = 2)
                    }
                }
                if (!session.isViewOnly && !spot.isLast) {
                    PaperRoundButton(PaperIcons.MorphEdit, stringResource(R.string.change_name_of, name), { naming = spot })
                    PaperRoundButton(PaperIcons.MorphTrashIdle, stringResource(R.string.delete_spot, spot.number), {
                        val back = session.forgetSpot(spot)
                        PaperSonarController.show(
                            resources.getString(R.string.spot_deleted),
                            actionLabel = resources.getString(R.string.undo),
                            onAction = back,
                            key = "spot"
                        )
                    }, tint = PaperPalette.DeleteIconTint)
                }
            }
        }
    }
    naming?.let { spot ->
        var name by remember(spot) { mutableStateOf(TextFieldValue(spot.name, TextRange(spot.name.length))) }
        val focus = remember { FocusRequester() }
        val label = stringResource(R.string.name_spot)
        LaunchedEffect(spot) { runCatching { focus.requestFocus() } }
        PaperAlertDialog(
            titleContentColor = PaperPalette.PrimaryInk,
            textContentColor = PaperPalette.PrimaryInk,
            onDismissRequest = { naming = null },
            title = { Text(label) },
            text = {
                PaperKeyboard {
                    BasicTextField(
                        value = name,
                        onValueChange = { if (it.text.length <= MOST_NAME) name = it },
                        singleLine = true,
                        visualTransformation = brandTyping(),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = PaperPalette.PrimaryInk),
                        cursorBrush = SolidColor(PaperPalette.PrimaryInk),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus)
                            .border(
                                1.dp,
                                PaperPalette.ControlBorder,
                                RoundedCornerShape(PaperTokens.CornerMedium)
                            ).padding(horizontal = 14.dp, vertical = 14.dp),
                        decorationBox = { SpokenField(label, it) }
                    )
                }
            },
            dismissButton = { PaperButton(onClick = { naming = null }) { Text(stringResource(R.string.cancel)) } },
            confirmButton = {
                PaperButton(primary = true, onClick = {
                    session.nameSpot(spot, name.text)
                    naming = null
                }) { Text(stringResource(R.string.save)) }
            }
        )
    }
}

@Composable
private fun SpotPicture(session: SketchSession, spot: Spot) {
    val context = LocalContext.current
    val isDark = PaperPalette.isDarkMode
    val density = LocalDensity.current
    val sketch = session.sketch
    val picture by produceState<Bitmap?>(null, spot, sketch, isDark) {
        val width = with(density) { SpotWidth.roundToPx() }
        val height = with(density) { SpotHeight.roundToPx() }
        val view = SketchView(
            spot.x,
            spot.y,
            spot.scale * minOf(width / session.width.coerceAtLeast(1.0), height / session.height.coerceAtLeast(1.0))
        )
        value = withContext(Dispatchers.Default) { SketchPicture.drawn(context, sketch, view, width, height, isDark) }
    }
    Box(Modifier.size(SpotWidth, SpotHeight).clip(RoundedCornerShape(PaperTokens.CornerSmall)).background(PaperPalette.CanvasWell)
        .border(1.dp, PaperPalette.SheetEdge, RoundedCornerShape(PaperTokens.CornerSmall))) {
            picture?.let { Image(it.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize()) }
        }
}
