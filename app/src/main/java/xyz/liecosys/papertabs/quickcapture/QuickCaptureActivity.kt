// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.quickcapture

import xyz.liecosys.papertabs.ui.components.PaperKeyboard
import xyz.liecosys.papertabs.ui.security.OverlayGuard
import xyz.liecosys.papertabs.ui.components.PaperSheet
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.PaperCheckbox
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.TapeStrip
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import kotlinx.coroutines.launch
import androidx.compose.ui.semantics.Role
import xyz.liecosys.papertabs.ui.components.paperSelected
import androidx.activity.compose.BackHandler
import androidx.compose.material3.AlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.board.stripUnsafeTextChars

private data class QuickCaptureLine(
    val key: Long,
    val text: String = "",
    val lineType: String = NoteLineEntity.TYPE_TEXT,
    val isChecked: Boolean = false
)

class QuickCaptureActivity : ComponentActivity() {

    private var intentRevision by mutableIntStateOf(0)
    private var incomingSubject by mutableStateOf("")
    private var incomingBody by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        OverlayGuard.hideOverlays(window)
        FontStyleStore.init(this)
        if (FontStyleStore.flagSecureEnabled.value) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        extractSharedExtras(intent)

        val repository = (application as PaperTabsApp).repository

        setContent {
            val fontStyle by FontStyleStore.currentStyle.collectAsStateWithLifecycle()
            val themeMode by FontStyleStore.themeMode.collectAsStateWithLifecycle()
            val flagSecure by FontStyleStore.flagSecureEnabled.collectAsStateWithLifecycle()

            LaunchedEffect(flagSecure) {
                if (flagSecure) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            PaperTabsTheme(fontStyle = fontStyle, themeMode = themeMode) {
PaperSheetProvider {
                var title by rememberSaveable { mutableStateOf(incomingSubject) }
                var colorHex by rememberSaveable { mutableStateOf(FontStyleStore.defaultNoteColor.value) }
                var listMode by rememberSaveable { mutableStateOf(NoteLineEntity.TYPE_TEXT) }
                var handledRevision by rememberSaveable { mutableIntStateOf(intentRevision) }
                var isSaving by remember { mutableStateOf(false) }
                var errorMessage by remember { mutableStateOf<String?>(null) }
                var appeared by remember { mutableStateOf(false) }
                var nextKey by remember { mutableLongStateOf(2L) }
                var pendingFocusKey by remember { mutableStateOf<Long?>(1L) }

                val lines = remember {
                    mutableStateListOf<QuickCaptureLine>().apply {
                        val initial = if (incomingBody.isNotEmpty()) {
                            incomingBody.replace("\r\n", "\n").split('\n').mapIndexed { idx, s ->
                                QuickCaptureLine(key = (idx + 1).toLong(), text = s, lineType = NoteLineEntity.TYPE_TEXT)
                            }
                        } else {
                            listOf(QuickCaptureLine(key = 1L, text = "", lineType = NoteLineEntity.TYPE_TEXT))
                        }
                        addAll(initial)
                        nextKey = (initial.size + 1).toLong()
                    }
                }
                val textFieldValues = remember { mutableStateMapOf<Long, TextFieldValue>() }
                val focusRequesters = remember { mutableMapOf<Long, FocusRequester>() }

                val scope = rememberCoroutineScope()
                val view = LocalView.current
                val bodyScrollState = rememberScrollState()
                var showDiscardConfirm by remember { mutableStateOf(false) }
                val hasContent = title.isNotBlank() || lines.any { it.text.isNotBlank() }
                val requestClose = {
                    if (!isSaving) {
                        if (hasContent) showDiscardConfirm = true else finishAndRemoveTask()
                    }
                }
                BackHandler(enabled = !isSaving, onBack = requestClose)

                LaunchedEffect(intentRevision) {
                    if (intentRevision != handledRevision) {
                        title = incomingSubject
                        lines.clear()
                        textFieldValues.clear()
                        val initial = if (incomingBody.isNotEmpty()) {
                            incomingBody.replace("\r\n", "\n").split('\n').map { s ->
                                val k = nextKey++
                                QuickCaptureLine(key = k, text = s, lineType = listMode)
                            }
                        } else {
                            val k = nextKey++
                            listOf(QuickCaptureLine(key = k, text = "", lineType = listMode))
                        }
                        lines.addAll(initial)
                        pendingFocusKey = initial.firstOrNull()?.key
                        errorMessage = null
                        isSaving = false
                        handledRevision = intentRevision
                    }
                }

                LaunchedEffect(Unit) {
                    appeared = true
                }

                LaunchedEffect(pendingFocusKey, lines.size) {
                    val key = pendingFocusKey ?: return@LaunchedEffect
                    val requester = focusRequesters[key]
                    if (requester != null) {
                        val line = lines.firstOrNull { it.key == key }
                        if (line != null) {
                            textFieldValues[key] = TextFieldValue(
                                text = line.text,
                                selection = TextRange(line.text.length)
                            )
                        }
                        runCatching { requester.requestFocus() }
                        pendingFocusKey = null
                    }
                }

                val cardScale by animateFloatAsState(
                    targetValue = if (appeared) 1f else 0.90f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    ),
                    label = "quick_capture_scale"
                )

                val cardColor by animateColorAsState(
                    targetValue = PaperPalette.colorFromHex(colorHex),
                    animationSpec = tween(durationMillis = 220),
                    label = "quick_capture_color"
                )
                val isListActive = listMode != NoteLineEntity.TYPE_TEXT
                val modeBg by animateColorAsState(
                    targetValue = if (isListActive) PaperPalette.ChecklistActiveBg else PaperPalette.LineBoxFill,
                    animationSpec = tween(durationMillis = 180),
                    label = "quick_capture_mode_bg"
                )

                val handleSplitLine: (Long, String) -> Unit = { lineKey, rawText ->
                    val idx = lines.indexOfFirst { it.key == lineKey }
                    if (idx != -1) {
                        val current = lines[idx]
                        val normalized = rawText.replace("\r\n", "\n")
                        if (current.text.isEmpty() && normalized.all { it == '\n' }) {
                            lines[idx] = current.copy(lineType = NoteLineEntity.TYPE_TEXT, text = "", isChecked = false)
                            textFieldValues[lineKey] = TextFieldValue("", TextRange(0))
                        } else {
                            val parts = normalized.split('\n')
                            val firstPart = parts.firstOrNull().orEmpty()
                            val rawExtra = parts.drop(1)
                            val extraParts = if (rawExtra.size > 1 && rawExtra.all { it.isEmpty() }) listOf("") else rawExtra
                            lines[idx] = current.copy(text = firstPart)
                            textFieldValues[lineKey] = TextFieldValue(firstPart, TextRange(firstPart.length))
                            var lastKey = lineKey
                            extraParts.forEachIndexed { offset, partText ->
                                val k = nextKey++
                                lastKey = k
                                lines.add(
                                    idx + 1 + offset,
                                    QuickCaptureLine(
                                        key = k,
                                        text = partText,
                                        lineType = current.lineType,
                                        isChecked = false
                                    )
                                )
                            }
                            pendingFocusKey = lastKey
                        }
                    }
                }

                if (showDiscardConfirm) {
                    PaperAlertDialog(
                        onDismissRequest = { showDiscardConfirm = false },
                        containerColor = PaperPalette.SurfaceCard,
                        shape = RoundedCornerShape(24.dp),
                        title = { Text("Discard this note?", color = PaperPalette.PrimaryInk) },
                        text = { Text("What you typed will be lost.", color = PaperPalette.MutedOliveTaupe) },
                        confirmButton = {
                            PaperButton(
                                primary = true,
                                contentColor = PaperPalette.DeleteIconTint,
                                onClick = { finishAndRemoveTask() }
                            ) { Text("Discard") }
                        },
                        dismissButton = {
                            PaperButton(onClick = { showDiscardConfirm = false }) { Text("Keep editing") }
                        }
                    )
                }

                PaperSheet(onDismissRequest = requestClose, containerColor = cardColor) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 18.dp, top = 2.dp, bottom = 18.dp)
                    ) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Quick PaperTab",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = PaperPalette.MutedOliveTaupe
                                    )
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    PaperPalette.PastelSwatches.forEach { swatch ->
                                        val selected = swatch.hex.equals(colorHex, ignoreCase = true)
                                        val swatchScale by animateFloatAsState(
                                            targetValue = if (selected) 1.15f else 1f,
                                            animationSpec = spring(
                                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                                stiffness = Spring.StiffnessMedium
                                            ),
                                            label = "qcSwatchScale"
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(30.dp)
                                                .paperSelected(selected, swatch.name)
                                                .paperPress(enabled = !isSaving, pressScale = 0.84f, role = Role.RadioButton) {
                                                    colorHex = swatch.hex
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(21.dp)
                                                    .graphicsLayer {
                                                        scaleX = swatchScale
                                                        scaleY = swatchScale
                                                    }
                                                    .clip(CircleShape)
                                                    .background(swatch.color)
                                                    .paperBorder(
                                                        width = if (selected) 2.dp else 1.dp,
                                                        color = if (selected) PaperPalette.PrimaryInk else PaperPalette.SwatchBorder,
                                                        shape = CircleShape
                                                    )
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            Box(modifier = Modifier.fillMaxWidth()) {
                                if (title.isEmpty()) {
                                    Text(
                                        text = "Title (optional)",
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontSize = 18.sp,
                                            color = PaperPalette.TitlePlaceholderInk
                                        )
                                    )
                                }
                                PaperKeyboard {
                                    BasicTextField(
                                        value = title,
                                        onValueChange = {
                                            title = it.replace("\n", "")
                                            errorMessage = null
                                        },
                                        enabled = !isSaving,
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(
                                            capitalization = KeyboardCapitalization.Sentences,
                                            imeAction = ImeAction.Next
                                        ),
                                        keyboardActions = KeyboardActions(
                                            onNext = {
                                                lines.firstOrNull()?.let { first ->
                                                    pendingFocusKey = first.key
                                                }
                                            }
                                        ),
                                        textStyle = MaterialTheme.typography.titleMedium.copy(
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = PaperPalette.PrimaryInk
                                        ),
                                        cursorBrush = SolidColor(PaperPalette.PrimaryInk),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 130.dp, max = 210.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(PaperPalette.LineBoxFill)
                                    .verticalScroll(bodyScrollState)
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                var numberCounter = 0
                                lines.forEachIndexed { idx, line ->
                                    if (line.lineType == NoteLineEntity.TYPE_NUMBER) {
                                        numberCounter += 1
                                    } else {
                                        numberCounter = 0
                                    }
                                    val currentNumber = numberCounter
                                    val requester = remember(line.key) {
                                        focusRequesters.getOrPut(line.key) { FocusRequester() }
                                    }
                                    val curTfv = textFieldValues[line.key]
                                    val displayTfv = if (curTfv != null && curTfv.text == line.text) {
                                        curTfv
                                    } else {
                                        TextFieldValue(
                                            text = line.text,
                                            selection = TextRange(line.text.length)
                                        ).also { textFieldValues[line.key] = it }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        when (line.lineType) {
                                            NoteLineEntity.TYPE_CHECKBOX -> {
                                                PaperCheckbox(
                                                    checked = line.isChecked,
                                                    onCheckedChange = {
                                                        val pos = lines.indexOfFirst { it.key == line.key }
                                                        if (pos != -1) {
                                                            lines[pos] = lines[pos].copy(isChecked = !lines[pos].isChecked)
                                                        }
                                                    },
                                                    boxSize = 17.dp
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                            }
                                            NoteLineEntity.TYPE_BULLET -> {
                                                Text(
                                                    text = "•",
                                                    style = MaterialTheme.typography.bodyMedium.copy(
                                                        fontSize = 16.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = PaperPalette.PrimaryInk
                                                    )
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                            }
                                            NoteLineEntity.TYPE_NUMBER -> {
                                                Text(
                                                    text = "$currentNumber.",
                                                    style = MaterialTheme.typography.bodyMedium.copy(
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        color = PaperPalette.MutedOliveTaupe
                                                    )
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                            }
                                        }

                                        Box(
                                            modifier = Modifier.weight(1f),
                                            contentAlignment = Alignment.CenterStart
                                        ) {
                                            if (idx == 0 && lines.size == 1 && line.text.isEmpty()) {
                                                Text(
                                                    text = when (line.lineType) {
                                                        NoteLineEntity.TYPE_CHECKBOX -> "One checklist item per line..."
                                                        NoteLineEntity.TYPE_BULLET -> "One bullet item per line..."
                                                        NoteLineEntity.TYPE_NUMBER -> "One numbered item per line..."
                                                        else -> "Jot it down..."
                                                    },
                                                    style = MaterialTheme.typography.bodyMedium.copy(
                                                        fontSize = 15.sp,
                                                        color = PaperPalette.TitlePlaceholderInk
                                                    )
                                                )
                                            }
                                            PaperKeyboard {
                                                BasicTextField(
                                                    value = displayTfv,
                                                    onValueChange = { updatedTfv ->
                                                        errorMessage = null
                                                        if (line.lineType != NoteLineEntity.TYPE_TEXT && updatedTfv.text.contains('\n')) {
                                                            if (pendingFocusKey != null) {
                                                                textFieldValues[line.key] = TextFieldValue(
                                                                    text = line.text,
                                                                    selection = TextRange(line.text.length)
                                                                )
                                                                return@BasicTextField
                                                            }
                                                            handleSplitLine(line.key, updatedTfv.text)
                                                        } else {
                                                            textFieldValues[line.key] = updatedTfv
                                                            val pos = lines.indexOfFirst { it.key == line.key }
                                                            if (pos != -1 && updatedTfv.text != lines[pos].text) {
                                                                lines[pos] = lines[pos].copy(text = updatedTfv.text)
                                                            }
                                                        }
                                                    },
                                                    enabled = !isSaving,
                                                    keyboardOptions = KeyboardOptions(
                                                        capitalization = KeyboardCapitalization.Sentences
                                                    ),
                                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                                        fontSize = 15.sp,
                                                        color = if (line.lineType == NoteLineEntity.TYPE_CHECKBOX && line.isChecked) {
                                                            PaperPalette.CheckedTextInk
                                                        } else {
                                                            PaperPalette.PrimaryInk
                                                        },
                                                        textDecoration = if (line.lineType == NoteLineEntity.TYPE_CHECKBOX && line.isChecked) {
                                                            TextDecoration.LineThrough
                                                        } else {
                                                            TextDecoration.None
                                                        }
                                                    ),
                                                    cursorBrush = SolidColor(PaperPalette.PrimaryInk),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .focusRequester(requester)
                                                        .onPreviewKeyEvent { keyEvent ->
                                                            if (keyEvent.type == KeyEventType.KeyDown &&
                                                                keyEvent.key == Key.Enter &&
                                                                line.lineType != NoteLineEntity.TYPE_TEXT
                                                            ) {
                                                                if (pendingFocusKey == null) {
                                                                    val cur = textFieldValues[line.key] ?: displayTfv
                                                                    val pos = cur.selection.start.coerceIn(0, cur.text.length)
                                                                    val combined = cur.text.substring(0, pos) + "\n" + cur.text.substring(pos)
                                                                    handleSplitLine(line.key, combined)
                                                                }
                                                                true
                                                            } else if (keyEvent.type == KeyEventType.KeyDown &&
                                                                keyEvent.key == Key.Backspace &&
                                                                line.text.isEmpty() &&
                                                                lines.size > 1
                                                            ) {
                                                                val pos = lines.indexOfFirst { it.key == line.key }
                                                                if (pos != -1) {
                                                                    lines.removeAt(pos)
                                                                    textFieldValues.remove(line.key)
                                                                    pendingFocusKey = lines.getOrNull((pos - 1).coerceAtLeast(0))?.key
                                                                }
                                                                true
                                                            } else {
                                                                false
                                                            }
                                                        }
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            AnimatedVisibility(
                                visible = errorMessage != null,
                                enter = fadeIn() + expandVertically(),
                                exit = fadeOut() + shrinkVertically()
                            ) {
                                Text(
                                    text = errorMessage.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = PaperPalette.DeleteIconTint
                                    ),
                                    modifier = Modifier.padding(top = 8.dp)
                                )
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val modeLabel = when (listMode) {
                                    NoteLineEntity.TYPE_CHECKBOX -> "Checklist"
                                    NoteLineEntity.TYPE_BULLET -> "Bullets"
                                    NoteLineEntity.TYPE_NUMBER -> "Numbered"
                                    else -> "Plain"
                                }
                                val modeIcon = when (listMode) {
                                    NoteLineEntity.TYPE_CHECKBOX -> PaperIcons.MorphChecklistOn
                                    NoteLineEntity.TYPE_BULLET -> PaperIcons.MorphBulletList
                                    NoteLineEntity.TYPE_NUMBER -> PaperIcons.MorphNumberList
                                    else -> PaperIcons.MorphChecklistOff
                                }
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(modeBg)
                                        .paperPress(enabled = !isSaving, pressScale = 0.92f) {
                                            val nextMode = when (listMode) {
                                                NoteLineEntity.TYPE_TEXT -> NoteLineEntity.TYPE_CHECKBOX
                                                NoteLineEntity.TYPE_CHECKBOX -> NoteLineEntity.TYPE_BULLET
                                                NoteLineEntity.TYPE_BULLET -> NoteLineEntity.TYPE_NUMBER
                                                else -> NoteLineEntity.TYPE_TEXT
                                            }
                                            listMode = nextMode
                                            if (nextMode != NoteLineEntity.TYPE_TEXT && lines.size == 1 && lines[0].text.contains('\n')) {
                                                val split = lines[0].text.replace("\r\n", "\n").split('\n')
                                                lines.clear()
                                                split.forEach { s ->
                                                    lines.add(QuickCaptureLine(key = nextKey++, text = s, lineType = nextMode))
                                                }
                                            } else {
                                                for (i in lines.indices) {
                                                    lines[i] = lines[i].copy(
                                                        lineType = nextMode,
                                                        isChecked = if (nextMode == NoteLineEntity.TYPE_CHECKBOX) lines[i].isChecked else false
                                                    )
                                                }
                                            }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    MorphIcon(
                                        icon = modeIcon,
                                        contentDescription = modeLabel,
                                        tint = if (isListActive) PaperPalette.ChecklistActiveTint else PaperPalette.MutedOliveTaupe,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = modeLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = if (isListActive) PaperPalette.ChecklistActiveTint else PaperPalette.PrimaryInk
                                        )
                                    )
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(PaperPalette.LineBoxFill)
                                            .paperPress(enabled = !isSaving, pressScale = 0.90f) { requestClose() }
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        MorphIcon(
                                            icon = PaperIcons.MorphCloseX,
                                            contentDescription = null,
                                            tint = PaperPalette.MutedOliveTaupe,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = "Cancel",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 13.sp,
                                                color = PaperPalette.MutedOliveTaupe
                                            )
                                        )
                                    }

                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(PaperPalette.PrimaryInk)
                                            .paperPress(enabled = !isSaving, pressScale = 0.90f, hapticOnPress = false) {
                                                val allBlank = lines.all { it.text.isBlank() }
                                                if (title.isBlank() && allBlank) {
                                                    if (FontStyleStore.hapticsEnabled.value) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                                    finishAndRemoveTask()
                                                    return@paperPress
                                                }
                                                isSaving = true
                                                errorMessage = null
                                                if (FontStyleStore.hapticsEnabled.value) view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                                val payloadLines = lines.flatMap { line ->
                                                    if (line.lineType == NoteLineEntity.TYPE_TEXT && line.text.contains('\n')) {
                                                        line.text.replace("\r\n", "\n").split('\n').map { seg ->
                                                            NoteRepository.QuickCaptureLineInput(
                                                                text = seg,
                                                                lineType = NoteLineEntity.TYPE_TEXT,
                                                                isChecked = false
                                                            )
                                                        }
                                                    } else {
                                                        listOf(
                                                            NoteRepository.QuickCaptureLineInput(
                                                                text = line.text,
                                                                lineType = line.lineType,
                                                                isChecked = line.isChecked
                                                            )
                                                        )
                                                    }
                                                }
                                                scope.launch {
                                                    try {
                                                        repository.createNoteFromQuickCaptureLines(
                                                            title = title,
                                                            lines = payloadLines,
                                                            colorHex = colorHex
                                                        )
                                                        finishAndRemoveTask()
                                                    } catch (_: Throwable) {
                                                        isSaving = false
                                                        errorMessage = "Could not save note. Please try again."
                                                        if (FontStyleStore.hapticsEnabled.value) view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                                    }
                                                }
                                            }
                                            .padding(horizontal = 14.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        MorphIcon(
                                            icon = PaperIcons.MorphCheck,
                                            contentDescription = null,
                                            tint = PaperPalette.BoardCanvas,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = if (isSaving) "Saving..." else "Save",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = PaperPalette.BoardCanvas
                                            )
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (extractSharedExtras(intent)) {
            intentRevision++
        } else if (incomingSubject.isNotEmpty() || incomingBody.isNotEmpty()) {
            incomingSubject = ""
            incomingBody = ""
            intentRevision++
        }
    }

    private fun extractSharedExtras(intent: Intent?): Boolean {
        if (intent?.action == Intent.ACTION_SEND) {
            incomingSubject = stripUnsafeTextChars(intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString().orEmpty())
            incomingBody = stripUnsafeTextChars(intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty())
            return true
        }
        return false
    }
}
