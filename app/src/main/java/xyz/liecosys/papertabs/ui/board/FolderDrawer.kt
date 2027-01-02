// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.repository.NotesGo
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.MorphIconData
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperTapSurface
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.components.paperSelected
import xyz.liecosys.papertabs.ui.components.screenInsets
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.theme.fadingColor
import xyz.liecosys.papertabs.ui.theme.written

private val RowGap = 6.dp
private val IconGap = 10.dp

sealed class FolderFilter(val key: Long) {
    data object All : FolderFilter(ALL)
    data object Unfiled : FolderFilter(UNFILED)
    data class Folder(val folderId: Long) : FolderFilter(folderId)

    companion object {
        private const val ALL = -1L
        private const val UNFILED = -2L

        fun of(key: Long) = when (key) {
            ALL -> All
            UNFILED -> Unfiled
            else -> Folder(key)
        }
    }
}

@Composable
fun FolderDrawer(
    folders: List<FolderEntity>,
    noteCount: Int,
    counts: NoteCounts,
    activeFilter: FolderFilter,
    onSelectFilter: (FolderFilter) -> Unit,
    trashCount: Int,
    onCreateFolder: (name: String, parentId: Long?, onFailed: () -> Unit, onSaved: () -> Unit) -> Unit,
    onRenameFolder: (folderId: Long, newName: String, onFailed: () -> Unit, onSaved: () -> Unit) -> Unit,
    onArrangeFolders: (folderIds: List<Long>) -> Unit,
    onDeleteFolder: (folderId: Long, notesGo: NotesGo) -> Unit,
    onOpenReminders: () -> Unit,
    onOpenTrash: () -> Unit,
    onBackUp: () -> Unit,
    onImportTextOrMarkdown: () -> Unit,
    onOpenDrawing: () -> Unit,
    onExportMarkdownZip: () -> Unit,
    modifier: Modifier = Modifier
) {
    var createParentId by remember { mutableStateOf<Long?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<FolderEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<FolderEntity?>(null) }
    var menuFor by remember { mutableStateOf<Long?>(null) }

    val rootFolders = remember(folders) { folders.filter { it.parentId == null } }
    val childrenByParent = remember(folders) {
        buildMap<Long, MutableList<FolderEntity>> {
            folders.forEach { folder ->
                folder.parentId?.let { pid -> getOrPut(pid) { mutableListOf() }.add(folder) }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(PaperPalette.BoardCanvas)
            .windowInsetsPadding(screenInsets().only(WindowInsetsSides.Top))
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(screenInsets().only(WindowInsetsSides.Bottom))
            .padding(horizontal = 14.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(RowGap)
    ) {
        DrawerHeader {
            createParentId = null
            showCreateDialog = true
        }

        DrawerPlaces(noteCount, trashCount, counts, activeFilter, onSelectFilter, onOpenReminders, onOpenTrash)

        if (rootFolders.isNotEmpty()) {
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 6.dp),
                color = PaperPalette.CardBorder
            )
        }

        val treeRow: @Composable (FolderEntity, RowMoves) -> Unit = { folder, moves ->
            FolderTreeRow(
                folder = folder,
                noteCount = counts.byFolder[folder.id] ?: 0,
                isChild = folder.parentId != null,
                selected = (activeFilter as? FolderFilter.Folder)?.folderId == folder.id,
                showsMenu = menuFor == folder.id,
                moves = moves,
                onMenu = { menuFor = folder.id.takeIf { menuFor != folder.id } },
                onSelect = { onSelectFilter(FolderFilter.Folder(folder.id)) },
                onAddSubfolder = {
                    menuFor = null
                    createParentId = folder.id
                    showCreateDialog = true
                }.takeIf { folder.parentId == null },
                onRename = {
                    menuFor = null
                    renameTarget = folder
                },
                onDelete = {
                    menuFor = null
                    deleteTarget = folder
                }
            )
        }
        val openMenu: (Long) -> Unit = { menuFor = it.takeIf { menuFor != it } }
        val askToDelete: (Long) -> Unit = { id -> deleteTarget = folders.firstOrNull { it.id == id } }
        FolderRows(rootFolders, RowGap, onArrangeFolders, openMenu, askToDelete) { folder, moves ->
            val children = childrenByParent[folder.id].orEmpty()
            Column(verticalArrangement = Arrangement.spacedBy(RowGap)) {
                treeRow(folder, moves)
                FolderRows(children, RowGap, onArrangeFolders, openMenu, askToDelete, treeRow)
            }
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 8.dp),
            color = PaperPalette.CardBorder
        )

        DrawerFiles(onBackUp, onImportTextOrMarkdown, onOpenDrawing, onExportMarkdownZip)
    }

    if (showCreateDialog) {
        val parentId = createParentId
        NewFolderDialog(
            parentId = parentId,
            folders = folders,
            onSave = { name, onFailed -> onCreateFolder(name, parentId, onFailed) { showCreateDialog = false } },
            onDismiss = { showCreateDialog = false }
        )
    }

    renameTarget?.let { target ->
        FolderNameDialog(
            title = stringResource(R.string.rename_folder),
            confirm = stringResource(R.string.save),
            start = target.name,
            takenBy = { folderCalled(it, target.parentId, folders, except = target.id) },
            onSave = { name, onFailed -> onRenameFolder(target.id, name, onFailed) { renameTarget = null } },
            onDismiss = { renameTarget = null }
        )
    }

    deleteTarget?.let { target ->
        DeleteFolderDialog(
            folder = target,
            subfolders = childrenByParent[target.id].orEmpty().size,
            isEmpty = target.id !in counts.byFolder,
            onDismiss = { deleteTarget = null }
        ) { notesGo ->
            deleteTarget = null
            onDeleteFolder(target.id, notesGo)
        }
    }
}

@Composable
internal fun DrawerAction(icon: MorphIconData, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .paperPress(onClick = onClick)
            .clip(RoundedCornerShape(PaperTokens.CornerSmall))
            .background(PaperPalette.CanvasWell)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(IconGap)
    ) {
        MorphIcon(
            icon = icon,
            contentDescription = null,
            tint = PaperPalette.PrimaryInk,
            modifier = Modifier.size(PaperTokens.IconMedium)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = PaperPalette.PrimaryInk
        )
    }
}

@Composable
private fun DeleteFolderDialog(
    folder: FolderEntity,
    subfolders: Int,
    isEmpty: Boolean,
    onDismiss: () -> Unit,
    onDelete: (NotesGo) -> Unit
) {
    PaperAlertDialog(
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        onDismissRequest = onDismiss,
        containerColor = PaperPalette.BoardCanvas,
        title = { Text(stringResource(R.string.delete_folder_question, folder.name), color = PaperPalette.PrimaryInk) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = when {
                        isEmpty && subfolders == 0 -> stringResource(R.string.folder_is_empty)
                        isEmpty -> pluralStringResource(R.plurals.folder_and_subfolders_empty, subfolders, subfolders)
                        subfolders == 0 -> stringResource(R.string.folder_delete_where)
                        else -> pluralStringResource(R.plurals.folder_delete_with_subfolders, subfolders, subfolders)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = PaperPalette.MutedOliveTaupe
                )
                if (isEmpty) return@Column
                DeleteFolderOptionButton(
                    text = stringResource(R.string.notes_to_unfiled),
                    color = PaperPalette.PrimaryInk,
                    onClick = { onDelete(NotesGo.ToUnfiled) }
                )
                if (folder.parentId != null) {
                    DeleteFolderOptionButton(
                        text = stringResource(R.string.notes_to_parent),
                        color = PaperPalette.PrimaryInk,
                        onClick = { onDelete(NotesGo.ToParent) }
                    )
                }
                DeleteFolderOptionButton(
                    text = stringResource(R.string.notes_to_trash),
                    color = PaperPalette.DeleteIconTint,
                    onClick = { onDelete(NotesGo.ToTrash) }
                )
            }
        },
        confirmButton = {
            if (isEmpty) {
                PaperButton(
                    destructive = true,
                    onClick = { onDelete(NotesGo.ToUnfiled) }
                ) { Text(stringResource(R.string.delete)) }
            }
        },
        dismissButton = {
            PaperButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
private fun rowFill(color: Color): State<Color> = fadingColor(color, PaperMotion.fade(), label = "rowFill")

@Composable
internal fun DrawerNavItem(
    label: String,
    icon: MorphIconData,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spokenCount = pluralStringResource(R.plurals.notes_count, count, count)
    val fill = rowFill(if (selected) PaperPalette.AccentBg else PaperPalette.AccentBg.copy(alpha = 0f))
    Row(
        modifier = modifier
            .fillMaxWidth()
            .paperSelected(selected)
            .paperPress(onClick = onClick)
            .clip(RoundedCornerShape(PaperTokens.CornerSmall))
            .drawBehind { drawRect(fill.value) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(IconGap)
    ) {
        MorphIcon(
            icon = icon,
            contentDescription = null,
            tint = if (selected) PaperPalette.AccentTint else PaperPalette.MutedOliveTaupe,
            modifier = Modifier.size(PaperTokens.IconMedium)
        )
        Text(
            text = label,
            style = if (selected) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            color = if (selected) PaperPalette.AccentTint else PaperPalette.PrimaryInk,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.bodySmall,
            color = PaperPalette.MutedOliveTaupe,
            modifier = Modifier.semantics { contentDescription = spokenCount }
        )
    }
}

@Composable
private fun FolderTreeRow(
    folder: FolderEntity,
    noteCount: Int,
    isChild: Boolean,
    selected: Boolean,
    showsMenu: Boolean,
    moves: RowMoves,
    onMenu: () -> Unit,
    onSelect: () -> Unit,
    onAddSubfolder: (() -> Unit)?,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val shape = RoundedCornerShape(PaperTokens.CornerSmall)
    val more = stringResource(R.string.folder_options, folder.name)
    val spokenCount = pluralStringResource(R.plurals.notes_count, noteCount, noteCount)
    val fill = rowFill(
        when {
            selected -> PaperPalette.AccentBg
            showsMenu -> PaperPalette.CanvasWell
            else -> PaperPalette.CanvasWell.copy(alpha = 0f)
        }
    )
    val moveUp = stringResource(R.string.move_up)
    val moveDown = stringResource(R.string.move_down)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (isChild) 18.dp else 0.dp)
            .clip(shape)
            .drawBehind { drawRect(fill.value) }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .paperSelected(selected)
                .semantics {
                    onLongClick(more) { onMenu(); true }
                    customActions = listOfNotNull(
                        moves.up?.let { CustomAccessibilityAction(moveUp) { it(); true } },
                        moves.down?.let { CustomAccessibilityAction(moveDown) { it(); true } }
                    )
                }
                .paperPress(onClick = onSelect),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f).then(moves.hold).heightIn(min = PaperTokens.Touch).padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MorphIcon(
                    icon = PaperIcons.MorphFolder,
                    contentDescription = null,
                    tint = if (selected) PaperPalette.AccentTint else PaperPalette.MutedOliveTaupe,
                    modifier = Modifier.size(PaperTokens.IconMedium)
                )
                Spacer(modifier = Modifier.width(IconGap))
                Text(
                    text = folder.name,
                    style = (if (selected) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium).written(),
                    color = if (selected) PaperPalette.AccentTint else PaperPalette.PrimaryInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = noteCount.toString(),
                    style = MaterialTheme.typography.bodySmall,
                    color = PaperPalette.MutedOliveTaupe,
                    modifier = Modifier.padding(start = 6.dp).semantics { contentDescription = spokenCount }
                )
            }
            PaperTapSurface(onClick = onMenu) {
                MorphIcon(
                    icon = if (showsMenu) PaperIcons.MorphCloseX else PaperIcons.MorphMore,
                    contentDescription = more,
                    tint = PaperPalette.MutedOliveTaupe,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        FolderMenu(folder, showsMenu, moves, onAddSubfolder, onRename, onDelete)
    }
}

@Composable
private fun DeleteFolderOptionButton(
    text: String,
    color: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .paperPress(onClick = onClick)
            .clip(RoundedCornerShape(PaperTokens.CornerSmall))
            .background(PaperPalette.CanvasWell)
            .paperBorder(1.dp, PaperPalette.CardBorder, RoundedCornerShape(PaperTokens.CornerSmall))
            .padding(horizontal = 12.dp, vertical = 11.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = color
        )
    }
}

@Composable
private fun NewFolderDialog(
    parentId: Long?,
    folders: List<FolderEntity>,
    onSave: (String, () -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    FolderNameDialog(
        title = stringResource(if (parentId == null) R.string.new_folder else R.string.new_subfolder),
        confirm = stringResource(R.string.create),
        start = "",
        takenBy = { folderCalled(it, parentId, folders) },
        onSave = onSave,
        onDismiss = onDismiss
    )
}
