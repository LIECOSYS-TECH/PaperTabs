// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperMenuRow
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.components.sharedSource
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette

@Composable
internal fun DrawerHeader(onNewFolder: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = stringResource(R.string.folders),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() }
        )
        Box(
            modifier = Modifier
                .size(44.dp)
                .paperPress(onClick = onNewFolder)
                .clip(CircleShape)
                .background(PaperPalette.CanvasWell)
                .paperBorder(1.dp, PaperPalette.CardBorder, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            MorphIcon(
                icon = PaperIcons.MorphPlus,
                contentDescription = stringResource(R.string.new_folder),
                tint = PaperPalette.PrimaryInk,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
internal fun DrawerPlaces(
    noteCount: Int,
    trashCount: Int,
    counts: NoteCounts,
    activeFilter: FolderFilter,
    onSelectFilter: (FolderFilter) -> Unit,
    onOpenReminders: () -> Unit,
    onOpenTrash: () -> Unit
) {
    DrawerNavItem(
        label = stringResource(R.string.all_notes),
        icon = PaperIcons.MorphGrid,
        count = noteCount,
        selected = activeFilter is FolderFilter.All,
        onClick = { onSelectFilter(FolderFilter.All) }
    )
    DrawerNavItem(
        label = stringResource(R.string.unfiled),
        icon = PaperIcons.MorphPage,
        count = counts.unfiled,
        selected = activeFilter is FolderFilter.Unfiled,
        onClick = { onSelectFilter(FolderFilter.Unfiled) }
    )
    DrawerNavItem(
        label = stringResource(R.string.reminders_and_timers),
        icon = PaperIcons.MorphBell,
        count = counts.withTime,
        selected = false,
        onClick = onOpenReminders
    )
    DrawerNavItem(
        label = stringResource(R.string.trash),
        icon = PaperIcons.MorphTrashIdle,
        count = trashCount,
        selected = false,
        onClick = onOpenTrash,
        modifier = Modifier.sharedSource("trash")
    )
}

@Composable
internal fun FolderMenu(
    folder: FolderEntity,
    isOpen: Boolean,
    moves: RowMoves,
    onAddSubfolder: (() -> Unit)?,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    AnimatedVisibility(
        visible = isOpen,
        enter = expandVertically(PaperMotion.move()) + fadeIn(PaperMotion.fade()),
        exit = shrinkVertically(PaperMotion.move()) + fadeOut(PaperMotion.fade())
    ) {
        Column {
            if (onAddSubfolder != null) {
                PaperMenuRow(stringResource(R.string.add_subfolder), PaperIcons.MorphPlus, onAddSubfolder)
            }
            moves.up?.let { PaperMenuRow(stringResource(R.string.move_up), PaperIcons.MorphArrowUp, it) }
            moves.down?.let { PaperMenuRow(stringResource(R.string.move_down), PaperIcons.MorphArrowDown, it) }
            PaperMenuRow(
                stringResource(R.string.rename),
                PaperIcons.MorphEdit,
                onRename,
                spoken = stringResource(R.string.rename_named, folder.name)
            )
            PaperMenuRow(
                stringResource(R.string.delete),
                PaperIcons.MorphTrashIdle,
                onDelete,
                spoken = stringResource(R.string.delete_named, folder.name),
                tint = PaperPalette.DeleteIconTint
            )
        }
    }
}

@Composable
internal fun DrawerFiles(onBackUp: () -> Unit, onImport: () -> Unit, onOpenDrawing: () -> Unit, onExport: () -> Unit) {
    Text(
        text = stringResource(R.string.import_and_export),
        style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.MutedOliveTaupe),
        modifier = Modifier.padding(horizontal = 6.dp)
    )

    DrawerAction(PaperIcons.MorphBackupShield, stringResource(R.string.backup_and_restore), onBackUp)
    DrawerAction(PaperIcons.MorphImport, stringResource(R.string.import_text_files), onImport)
    DrawerAction(PaperIcons.MorphEdit, stringResource(R.string.open_a_drawing), onOpenDrawing)
    DrawerAction(PaperIcons.MorphExportFile, stringResource(R.string.export_all), onExport)
}
