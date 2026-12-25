// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.TextLimits
import xyz.liecosys.papertabs.data.cleanLine
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.repository.NotesGo
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperFieldShape
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperKeyboard
import xyz.liecosys.papertabs.ui.components.PaperMenuRow
import xyz.liecosys.papertabs.ui.components.PaperTapSurface
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.components.paperTextFieldColors
import xyz.liecosys.papertabs.ui.components.screenInsets
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

sealed class FolderFilter {
    data object All : FolderFilter()
    data object Unfiled : FolderFilter()
    data class Folder(val folderId: Long) : FolderFilter()
}

@Composable
fun FolderDrawerContent(
    folders: List<FolderEntity>,
    notes: List<NoteWithLines>,
    activeFilter: FolderFilter,
    onSelectFilter: (FolderFilter) -> Unit,
    onCreateFolder: (name: String, parentId: Long?) -> Unit,
    onRenameFolder: (folderId: Long, newName: String) -> Unit,
    onDeleteFolder: (folderId: Long, notesGo: NotesGo) -> Unit,
    onOpenReminders: () -> Unit,
    onImportTextOrMarkdown: () -> Unit,
    onExportMarkdownZip: () -> Unit,
    modifier: Modifier = Modifier
) {
    var createParentId by remember { mutableStateOf<Long?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<FolderEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<FolderEntity?>(null) }
    var menuFor by remember { mutableStateOf<Long?>(null) }
    var folderNameInput by remember { mutableStateOf("") }

    val rootFolders = remember(folders) { folders.filter { it.parentId == null } }
    val childrenByParent = remember(folders) {
        buildMap<Long, MutableList<FolderEntity>> {
            folders.forEach { folder ->
                folder.parentId?.let { pid -> getOrPut(pid) { mutableListOf() }.add(folder) }
            }
        }
    }
    val reminderCount = remember(notes) {
        notes.count { it.note.reminderAt != null || it.note.destructAt != null }
    }
    val unfiledCount = remember(notes) {
        notes.count { it.note.folderId == null }
    }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(PaperPalette.BoardCanvas)
            .windowInsetsPadding(screenInsets().only(WindowInsetsSides.Top))
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(screenInsets().only(WindowInsetsSides.Bottom))
            .padding(horizontal = 14.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Folders",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PaperPalette.PrimaryInk
                )
            )
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .paperPress(pressScale = 0.88f) {
                        createParentId = null
                        folderNameInput = ""
                        showCreateDialog = true
                    }
                    .clip(CircleShape)
                    .background(PaperPalette.CanvasWell)
                    .paperBorder(1.dp, PaperPalette.CardBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                MorphIcon(
                    icon = PaperIcons.MorphPlus,
                    contentDescription = "New Folder",
                    tint = PaperPalette.PrimaryInk,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        DrawerNavItem(
            label = "All Notes",
            count = notes.size,
            selected = activeFilter is FolderFilter.All,
            onClick = { onSelectFilter(FolderFilter.All) }
        )
        DrawerNavItem(
            label = "Unfiled",
            count = unfiledCount,
            selected = activeFilter is FolderFilter.Unfiled,
            onClick = { onSelectFilter(FolderFilter.Unfiled) }
        )
        DrawerNavItem(
            label = stringResource(R.string.reminders_and_timers),
            count = reminderCount,
            selected = false,
            onClick = onOpenReminders
        )

        if (rootFolders.isNotEmpty()) {
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 6.dp),
                color = PaperPalette.CardBorder
            )
        }

        rootFolders.forEach { folder ->
            val children = childrenByParent[folder.id].orEmpty()
            val folderNoteCount = notes.count { note ->
                note.note.folderId == folder.id || children.any { it.id == note.note.folderId }
            }
            FolderTreeRow(
                folder = folder,
                noteCount = folderNoteCount,
                isChild = false,
                selected = (activeFilter as? FolderFilter.Folder)?.folderId == folder.id,
                showsMenu = menuFor == folder.id,
                onMenu = { menuFor = folder.id.takeIf { menuFor != folder.id } },
                onSelect = { onSelectFilter(FolderFilter.Folder(folder.id)) },
                onAddSubfolder = {
                    menuFor = null
                    createParentId = folder.id
                    folderNameInput = ""
                    showCreateDialog = true
                },
                onRename = {
                    menuFor = null
                    renameTarget = folder
                    folderNameInput = folder.name
                },
                onDelete = {
                    menuFor = null
                    deleteTarget = folder
                }
            )
            children.forEach { child ->
                val childCount = notes.count { it.note.folderId == child.id }
                FolderTreeRow(
                    folder = child,
                    noteCount = childCount,
                    isChild = true,
                    selected = (activeFilter as? FolderFilter.Folder)?.folderId == child.id,
                    showsMenu = menuFor == child.id,
                    onMenu = { menuFor = child.id.takeIf { menuFor != child.id } },
                    onSelect = { onSelectFilter(FolderFilter.Folder(child.id)) },
                    onAddSubfolder = null,
                    onRename = {
                        menuFor = null
                        renameTarget = child
                        folderNameInput = child.name
                    },
                    onDelete = {
                        menuFor = null
                        deleteTarget = child
                    }
                )
            }
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 8.dp),
            color = PaperPalette.CardBorder
        )

        Text(
            text = "Import & Export",
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = PaperPalette.MutedOliveTaupe
            ),
            modifier = Modifier.padding(horizontal = 6.dp)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .paperPress(pressScale = 0.96f, onClick = onImportTextOrMarkdown)
                .clip(RoundedCornerShape(PaperTokens.CornerSmall))
                .background(PaperPalette.CanvasWell)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MorphIcon(
                icon = PaperIcons.MorphImport,
                contentDescription = null,
                tint = PaperPalette.PrimaryInk,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "Import .txt / .md",
                fontSize = 13.sp,
                color = PaperPalette.PrimaryInk
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .paperPress(pressScale = 0.96f, onClick = onExportMarkdownZip)
                .clip(RoundedCornerShape(PaperTokens.CornerSmall))
                .background(PaperPalette.CanvasWell)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MorphIcon(
                icon = PaperIcons.MorphExportFile,
                contentDescription = null,
                tint = PaperPalette.PrimaryInk,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "Export all as .md zip",
                fontSize = 13.sp,
                color = PaperPalette.PrimaryInk
            )
        }
    }

    if (showCreateDialog) {
        PaperAlertDialog(
            shape = RoundedCornerShape(PaperTokens.CornerLarge),
            titleContentColor = PaperPalette.PrimaryInk,
            textContentColor = PaperPalette.PrimaryInk,
            onDismissRequest = { showCreateDialog = false },
            containerColor = PaperPalette.BoardCanvas,
            title = {
                Text(
                    text = if (createParentId == null) "New Folder" else "New Subfolder",
                    color = PaperPalette.PrimaryInk
                )
            },
            text = {
                PaperKeyboard {
                    OutlinedTextField(
                        value = folderNameInput,
                        onValueChange = { folderNameInput = cleanLine(it, TextLimits.FOLDER) },
                        label = { Text("Folder name") },
                        singleLine = true,
                        shape = PaperFieldShape,
                        colors = paperTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                PaperButton(primary = true,
                    onClick = {
                        if (folderNameInput.isNotBlank()) {
                            onCreateFolder(folderNameInput.trim(), createParentId)
                        }
                        showCreateDialog = false
                    }
                ) {
                    Text("Create", color = PaperPalette.PrimaryInk, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                PaperButton(onClick = { showCreateDialog = false }) {
                    Text("Cancel", color = PaperPalette.MutedOliveTaupe)
                }
            }
        )
    }

    renameTarget?.let { target ->
        PaperAlertDialog(
            shape = RoundedCornerShape(PaperTokens.CornerLarge),
            titleContentColor = PaperPalette.PrimaryInk,
            textContentColor = PaperPalette.PrimaryInk,
            onDismissRequest = { renameTarget = null },
            containerColor = PaperPalette.BoardCanvas,
            title = { Text("Rename Folder", color = PaperPalette.PrimaryInk) },
            text = {
                PaperKeyboard {
                    OutlinedTextField(
                        value = folderNameInput,
                        onValueChange = { folderNameInput = cleanLine(it, TextLimits.FOLDER) },
                        label = { Text("Folder name") },
                        singleLine = true,
                        shape = PaperFieldShape,
                        colors = paperTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                PaperButton(primary = true,
                    onClick = {
                        if (folderNameInput.isNotBlank()) {
                            onRenameFolder(target.id, folderNameInput.trim())
                        }
                        renameTarget = null
                    }
                ) {
                    Text("Save", color = PaperPalette.PrimaryInk, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                PaperButton(onClick = { renameTarget = null }) {
                    Text("Cancel", color = PaperPalette.MutedOliveTaupe)
                }
            }
        )
    }

    deleteTarget?.let { target ->
        PaperAlertDialog(
            shape = RoundedCornerShape(PaperTokens.CornerLarge),
            titleContentColor = PaperPalette.PrimaryInk,
            textContentColor = PaperPalette.PrimaryInk,
            onDismissRequest = { deleteTarget = null },
            containerColor = PaperPalette.BoardCanvas,
            title = { Text("Delete \"${target.name}\"?", color = PaperPalette.PrimaryInk) },
            text = {
                Column(
                modifier = Modifier.animateContentSize(
                    animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                    Text(
                        text = when (val subfolders = childrenByParent[target.id].orEmpty().size) {
                            0 -> stringResource(R.string.folder_delete_where)
                            else -> pluralStringResource(R.plurals.folder_delete_with_subfolders, subfolders, subfolders)
                        },
                        fontSize = 13.sp,
                        color = PaperPalette.MutedOliveTaupe
                    )
                    DeleteFolderOptionButton(
                        text = "Move notes to Unfiled",
                        color = PaperPalette.PrimaryInk,
                        onClick = {
                            deleteTarget = null
                            onDeleteFolder(target.id, NotesGo.ToUnfiled)
                        }
                    )
                    if (target.parentId != null) {
                        DeleteFolderOptionButton(
                            text = "Move notes to parent folder",
                            color = PaperPalette.PrimaryInk,
                            onClick = {
                                deleteTarget = null
                                onDeleteFolder(target.id, NotesGo.ToParent)
                            }
                        )
                    }
                    DeleteFolderOptionButton(
                        text = "Move notes to Trash",
                        color = PaperPalette.DeleteIconTint,
                        onClick = {
                            deleteTarget = null
                            onDeleteFolder(target.id, NotesGo.ToTrash)
                        }
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                PaperButton(primary = true, onClick = { deleteTarget = null }) {
                    Text("Cancel", color = PaperPalette.MutedOliveTaupe)
                }
            }
        )
    }
}

@Composable
private fun DrawerNavItem(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .paperPress(pressScale = 0.97f, onClick = onClick)
            .clip(RoundedCornerShape(PaperTokens.CornerSmall))
            .background(if (selected) PaperPalette.AccentBg else Color.Transparent)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) PaperPalette.AccentTint else PaperPalette.PrimaryInk
        )
        Text(
            text = count.toString(),
            fontSize = 12.sp,
            color = PaperPalette.MutedOliveTaupe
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
    onMenu: () -> Unit,
    onSelect: () -> Unit,
    onAddSubfolder: (() -> Unit)?,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val shape = RoundedCornerShape(PaperTokens.CornerSmall)
    val more = stringResource(R.string.folder_options, folder.name)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (isChild) 18.dp else 0.dp)
            .clip(shape)
            .background(
                when {
                    selected -> PaperPalette.AccentBg
                    showsMenu -> PaperPalette.CanvasWell
                    else -> Color.Transparent
                }
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .paperPress(pressScale = 0.97f, onLongClickLabel = more, onLongClick = onMenu, onClick = onSelect)
                .padding(start = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MorphIcon(
                icon = PaperIcons.MorphFolder,
                contentDescription = null,
                tint = if (selected) PaperPalette.AccentTint else PaperPalette.MutedOliveTaupe,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = folder.name,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) PaperPalette.AccentTint else PaperPalette.PrimaryInk,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = noteCount.toString(),
                fontSize = 12.sp,
                color = PaperPalette.MutedOliveTaupe,
                modifier = Modifier.padding(start = 6.dp)
            )
            PaperTapSurface(onClick = onMenu, pressScale = 0.85f) {
                MorphIcon(
                    icon = if (showsMenu) PaperIcons.MorphCloseX else PaperIcons.MorphMore,
                    contentDescription = more,
                    tint = PaperPalette.MutedOliveTaupe,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        AnimatedVisibility(
            visible = showsMenu,
            enter = expandVertically(PaperMotion.move()) + fadeIn(PaperMotion.fade()),
            exit = shrinkVertically(PaperMotion.move()) + fadeOut(PaperMotion.fade())
        ) {
            Column {
                if (onAddSubfolder != null) {
                    PaperMenuRow(stringResource(R.string.add_subfolder), PaperIcons.MorphPlus, onAddSubfolder)
                }
                PaperMenuRow(stringResource(R.string.rename), PaperIcons.MorphEdit, onRename)
                PaperMenuRow(stringResource(R.string.delete), PaperIcons.MorphTrashIdle, onDelete, tint = PaperPalette.DeleteIconTint)
            }
        }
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
            .paperPress(pressScale = 0.96f, onClick = onClick)
            .clip(RoundedCornerShape(PaperTokens.CornerSmall))
            .background(PaperPalette.CanvasWell)
            .paperBorder(1.dp, PaperPalette.CardBorder, RoundedCornerShape(PaperTokens.CornerSmall))
            .padding(horizontal = 12.dp, vertical = 11.dp)
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = color
        )
    }
}
