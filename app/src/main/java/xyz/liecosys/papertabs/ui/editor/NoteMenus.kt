// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.reminder.KeptLists
import xyz.liecosys.papertabs.ui.components.KeyShortcuts
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperMenu
import xyz.liecosys.papertabs.ui.components.PaperMenuPages
import xyz.liecosys.papertabs.ui.components.PaperMenuSheet
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.components.screenInsets
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

@Composable
internal fun BoxScope.LineMenu(page: NotePage, bottom: Dp) = with(page) {
    val menuType by remember(fullState) {
        derivedStateOf { fullState.value.lines.firstOrNull { it.clientKey == linesController.menuKey }?.lineType }
    }
    PaperMenu(
        isOpen = menuType != null && canUse,
        title = stringResource(R.string.line_type),
        onClose = { linesController.menuKey = null },
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .windowInsetsPadding(screenInsets().union(WindowInsets.ime))
            .padding(bottom = bottom)
    ) {
        val withLine: ((Long) -> Unit) -> Unit = { action ->
            val key = linesController.menuKey
            linesController.menuKey = null
            if (key != null) action(key)
        }
        val at by remember(fullState) { derivedStateOf { fullState.value.lines.indexOfFirst { it.clientKey == linesController.menuKey } } }
        val last by remember(fullState) { derivedStateOf { fullState.value.lines.lastIndex } }
        fun mover(by: Int): (() -> Unit)? = if (at < 0 || at + by !in 0..last) null else {
            { linesController.menuKey?.let { linesController.move(it, by) } }
        }
        val canMoveIn by remember(fullState) {
            derivedStateOf { fullState.value.lines.isNotEmpty() && linesController.menuKey?.let(linesController::canMoveIn) == true }
        }
        val isIndented by remember(fullState) { derivedStateOf { fullState.value.lines.getOrNull(at)?.isIndented == true } }
        fun indenter(isIn: Boolean): () -> Unit = { withLine { linesController.setIndented(it, isIn) } }
        LineMenuRows(
            lineType = menuType,
            onType = { type -> withLine { linesController.changeType(it, type) } },
            onDelete = { withLine(linesController::delete) },
            allRows = linesController.changesAllRows.takeIf { linesController.menuChoice != null },
            onAllRows = { linesController.changesAllRows = it },
            onMoveUp = mover(-1),
            onMoveDown = mover(1),
            onMoveIn = indenter(true).takeIf { canMoveIn },
            onMoveOut = indenter(false).takeIf { isIndented }
        )
    }
}

@Composable
internal fun BoxScope.MoreMenu(page: NotePage, clipboard: Clipboard, showsLock: Boolean) = with(page) {
    val exports = rememberExports()
    val hasText by remember(fullState) {
        derivedStateOf { fullState.value.let { note -> note.title.isNotBlank() || note.lines.any { !it.isEmpty } } }
    }
    val keptLists by KeptLists.kept.collectAsStateWithLifecycle()
    val hasAppLock by AppSettings.appLockEnabled.collectAsStateWithLifecycle()
    val isKept = uiState.noteId in keptLists
    val hasOpenBoxes by remember(fullState) { derivedStateOf { fullState.value.lines.any { it.isChecklist && !it.isChecked && !it.isEmpty } } }
    val canKeep = hasOpenBoxes && !uiState.isLocked && !hasAppLock
    KeyShortcuts.ForPage(onNewNote = null) {
        if (!canUse || !hasText || linesController.viewing != null || viewModel.sketching != null) return@ForPage
        showMoreMenu = false
        leaveKeyboard()
        linesController.find.open()
    }
    PaperMenu(
        isOpen = showMoreMenu && canUse,
        title = stringResource(R.string.more_options),
        onClose = { showMoreMenu = false },
        modifier = Modifier
            .align(Alignment.TopEnd)
            .windowInsetsPadding(screenInsets().union(WindowInsets.ime))
            .padding(top = 48.dp),
        onBack = { showsSharing = false }.takeIf { showsSharing },
        hasPages = true
    ) {
        val choose: (() -> Unit) -> () -> Unit = { action ->
            {
                showMoreMenu = false
                action()
            }
        }
        PaperMenuPages(
            showsSharing,
            stringResource(R.string.share_or_export),
            PaperIcons.MorphShare,
            { showsSharing = false }
        ) { isSharing ->
            if (isSharing) {
                ShareMenuRows(
                    onText = choose(::shareText),
                    onCopy = choose { copyText(clipboard) },
                    onPicture = choose(::shareAsPicture),
                    onMarkdown = choose { exportMarkdown(exports) },
                    onPlainText = choose { exportPlainText(exports) }
                )
            } else {
                EditorMenuRows(
                    state = uiState,
                    showsLock = showsLock,
                    hasText = hasText,
                    actions = EditorMenuActions(
                        toggleLock = choose { toggleLock() },
                        find = choose {
                            leaveKeyboard()
                            linesController.find.open()
                        },
                        move = choose { showMoveSheet = true },
                        share = { showsSharing = true },
                        destruct = choose { showDestructDialog = true },
                        duplicate = choose { duplicate() },
                        keep = choose(::keepInNotifications).takeIf { canKeep && !isKept },
                        stopKeeping = choose(::stopKeeping).takeIf { isKept && !hasAppLock },
                        info = choose { showInfoDialog = true },
                        delete = choose {
                            feel(HapticFeedbackType.LongPress)
                            leaveKeyboard()
                            finish(viewModel.deleteNote())
                        }
                    )
                )
            }
        }
    }
}

@Composable
internal fun NotePage.DoneItemsMenu() {
    PaperMenuSheet(expanded = showDoneItems, onDismissRequest = { showDoneItems = false }) {
        DoneItemsRow(stringResource(R.string.uncheck_all), PaperPalette.PrimaryInk) {
            showDoneItems = false
            viewModel.uncheckAllChecklistLines()
        }
        DoneItemsRow(stringResource(R.string.delete_done_items), PaperPalette.DeleteIconTint) {
            showDoneItems = false
            val removed = viewModel.clearCompletedChecklistLines()
            if (removed.isNotEmpty()) {
                PaperSonarController.show(
                    message = resources.getQuantityString(R.plurals.deleted_done_items, removed.size, removed.size),
                    actionLabel = resources.getString(R.string.undo),
                    onAction = { if (!viewModel.putLinesBack(removed)) didNotWork(R.string.undo_too_late) }
                )
            }
        }
    }
}

@Composable
private fun DoneItemsRow(label: String, color: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .paperPress(onClick = onClick)
            .clip(RoundedCornerShape(PaperTokens.CornerMedium))
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyLarge.copy(color = color))
    }
}
