// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import xyz.liecosys.papertabs.ui.components.paperTextFieldColors
import xyz.liecosys.papertabs.ui.components.PaperFieldShape
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.TextLimits
import xyz.liecosys.papertabs.data.cleanLine
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.MorphIconData
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperKeyboard
import xyz.liecosys.papertabs.ui.components.PaperSheet
import xyz.liecosys.papertabs.ui.components.PaperTapSurface
import xyz.liecosys.papertabs.ui.components.paperSelected
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

internal class FolderRow(val folder: FolderEntity, val isInside: Boolean)

internal fun folderRows(folders: List<FolderEntity>): List<FolderRow> {
    val ids = folders.mapTo(HashSet()) { it.id }
    val inside = folders.filter { it.parentId in ids }.groupBy { it.parentId }
    return folders.filter { it.parentId !in ids }.flatMap { root ->
        listOf(FolderRow(root, isInside = false)) + inside[root.id].orEmpty().map { FolderRow(it, isInside = true) }
    }
}

internal class CurrentFolder(val id: Long?)

@Composable
internal fun MoveToFolderSheet(
    folders: List<FolderEntity>,
    current: CurrentFolder?,
    onMove: (Long?, String) -> Unit,
    onMoveToNew: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val unfiled = stringResource(R.string.unfiled)
    val rows = remember(folders) { folderRows(folders) }
    PaperSheet(onDismissRequest = onDismiss) {
        Text(
            text = stringResource(R.string.move_to_folder),
            style = MaterialTheme.typography.titleLarge,
            color = PaperPalette.PrimaryInk,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp).semantics { heading() }
        )
        LazyColumn(modifier = Modifier.weight(1f, fill = false).fillMaxWidth().padding(horizontal = PaperTokens.Space3)) {
            item(key = "unfiled") {
                FolderChoiceRow(unfiled, PaperIcons.MorphPage, isInside = false, isCurrent = current != null && current.id == null) {
                    onMove(null, unfiled)
                }
            }
            items(rows, key = { it.folder.id }) { row ->
                FolderChoiceRow(row.folder.name, PaperIcons.MorphFolder, row.isInside, isCurrent = current?.id == row.folder.id) {
                    onMove(row.folder.id, row.folder.name)
                }
            }
            item(key = "new") { NewFolderRow(onMoveToNew) }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = PaperTokens.Space3),
            horizontalArrangement = Arrangement.End
        ) {
            PaperButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    }
}

@Composable
private fun FolderChoiceRow(
    name: String,
    icon: MorphIconData,
    isInside: Boolean,
    isCurrent: Boolean,
    role: Role = Role.RadioButton,
    onClick: () -> Unit
) {
    PaperTapSurface(
        onClick = onClick,
        pressScale = 0.98f,
        role = role,
        shape = RoundedCornerShape(PaperTokens.CornerMedium),
        color = if (isCurrent) PaperPalette.AccentBg else Color.Transparent,
        outer = Modifier.padding(start = if (isInside) 24.dp else 0.dp).then(
            if (role == Role.RadioButton) Modifier.paperSelected(isCurrent) else Modifier
        ),
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier.heightIn(min = PaperTokens.Touch).padding(horizontal = PaperTokens.Space3, vertical = PaperTokens.Space2),
            horizontalArrangement = Arrangement.spacedBy(PaperTokens.Space3),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val ink = if (isCurrent) PaperPalette.AccentTint else PaperPalette.PrimaryInk
            MorphIcon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(PaperTokens.IconMedium))
            Text(
                name,
                fontSize = PaperTokens.TextList,
                color = ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (isCurrent) {
                MorphIcon(PaperIcons.MorphCheck, contentDescription = null, tint = ink, modifier = Modifier.size(PaperTokens.IconSmall))
            }
        }
    }
}

@Composable
private fun NewFolderRow(onCreate: (String) -> Unit) {
    var isNaming by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    val create = { if (name.isNotBlank()) onCreate(name.trim()) }
    AnimatedContent(isNaming, label = "newFolder") { naming ->
        if (!naming) {
            FolderChoiceRow(
                stringResource(R.string.new_folder),
                PaperIcons.MorphPlus,
                isInside = false,
                isCurrent = false,
                role = Role.Button
            ) { isNaming = true }
        } else {
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            Row(
                modifier = Modifier.fillMaxWidth().padding(PaperTokens.Space2),
                horizontalArrangement = Arrangement.spacedBy(PaperTokens.Space2),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PaperKeyboard {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = cleanLine(it, TextLimits.FOLDER) },
                        label = { Text(stringResource(R.string.folder_name)) },
                        singleLine = true,
                        shape = PaperFieldShape,
                        colors = paperTextFieldColors(),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { create() }),
                        modifier = Modifier.weight(1f).focusRequester(focus)
                    )
                }
                PaperButton(primary = true, enabled = name.isNotBlank(), onClick = create) { Text(stringResource(R.string.create)) }
            }
        }
    }
}
