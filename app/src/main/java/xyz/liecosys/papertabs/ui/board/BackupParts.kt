// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.security.PassphraseStrength
import xyz.liecosys.papertabs.data.security.PassphraseTier
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSwitchRow
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.dateText
import xyz.liecosys.papertabs.ui.components.fadingFill
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.components.paperSelected
import xyz.liecosys.papertabs.ui.components.rememberReducedMotion
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.theme.fadingColor

@Composable
internal fun StrengthMeter(strength: PassphraseStrength) {
    val progress by animateFloatAsState(
        targetValue = strength.score,
        animationSpec = PaperMotion.move(),
        label = "backup_strength_progress"
    )
    val color by fadingColor(
        targetValue = when (strength.tier) {
            PassphraseTier.EMPTY -> PaperPalette.CanvasWell
            PassphraseTier.WEAK -> PaperPalette.DeleteIconTint
            PassphraseTier.FAIR -> if (PaperPalette.isDarkMode) Color(0xFFE0A050) else Color(0xFF8A5410)
            PassphraseTier.GOOD -> if (PaperPalette.isDarkMode) Color(0xFF6CC98A) else Color(0xFF2F6E41)
            PassphraseTier.STRONG -> PaperPalette.ChecklistActiveTint
        },
        animationSpec = PaperMotion.fade(),
        label = "backup_strength_color"
    )
    AnimatedVisibility(
        visible = strength.tier != PassphraseTier.EMPTY,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically()
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MorphIcon(
                    icon = when (strength.tier) {
                        PassphraseTier.STRONG -> PaperIcons.MorphBackupShield
                        PassphraseTier.GOOD, PassphraseTier.FAIR -> PaperIcons.MorphLockClosed
                        else -> PaperIcons.MorphLockOpen
                    },
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(16.dp)
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(PaperPalette.CanvasWell)
                        .paperBorder(1.dp, PaperPalette.ControlBorder, RoundedCornerShape(50))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(50))
                            .background(color)
                    )
                }
                Text(
                    text = strength.label?.let { stringResource(it) }.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = color
                )
            }
            strength.warning?.let { warning ->
                Text(
                    text = stringResource(warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = PaperPalette.MutedOliveTaupe
                )
            }
        }
    }
}

@Composable
internal fun BusyBar(words: String, share: Float?) {
    val isReduced = rememberReducedMotion()
    val way by rememberInfiniteTransition(label = "busy").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1_000, easing = LinearEasing)),
        label = "busyWay"
    )
    val done by animateFloatAsState(share ?: 0f, PaperMotion.move(), label = "busyShare")
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(words, style = MaterialTheme.typography.bodySmall, color = PaperPalette.MutedOliveTaupe)
        Canvas(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape)) {
            drawRect(PaperPalette.CanvasWell)
            val width = if (share == null) size.width * 0.35f else size.width * done
            val left = if (share != null || isReduced) 0f else (size.width + width) * way - width
            drawRoundRect(PaperPalette.AccentTint, Offset(left, 0f), Size(width, size.height), CornerRadius(size.height / 2))
        }
    }
}

@Composable
internal fun RestoreChoices(preview: BackupPreview, choice: RestoreChoice, isAlone: Boolean, onChange: (RestoreChoice) -> Unit) {
    val context = LocalContext.current
    val here = preview.notes - preview.missing
    val inside = listOfNotNull(
        pluralStringResource(R.plurals.notes_count, preview.notes, preview.notes),
        pluralStringResource(R.plurals.folders_count, preview.folders, preview.folders).takeIf { preview.folders > 0 }
    ).joinToString(" \u00B7 ")
    Text(
        text = preview.exportedAt?.let {
            stringResource(R.string.backup_from, inside, dateText(context, it, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_ALL))
        } ?: inside,
        style = MaterialTheme.typography.titleSmall,
        color = PaperPalette.PrimaryInk
    )
    val also = listOfNotNull(
        pluralStringResource(R.plurals.backup_pictures_inside, preview.pictures, preview.pictures).takeIf { preview.pictures > 0 },
        stringResource(R.string.backup_has_locked).takeIf { preview.hasLocked },
        stringResource(R.string.backup_lacks_pictures).takeIf { preview.lacksPictures }
    )
    if (also.isNotEmpty()) Text(
        text = also.joinToString("\n"),
        style = MaterialTheme.typography.bodySmall,
        color = PaperPalette.MutedOliveTaupe
    )
    if (here > 0 || !isAlone) ChoiceRow(
        label = stringResource(R.string.add_missing),
        about = if (here == 0) null else pluralStringResource(R.plurals.already_here, here, here),
        isSelected = choice.onlyMissing
    ) { onChange(choice.copy(onlyMissing = true)) }
    if (here > 0 || !isAlone) ChoiceRow(
        label = stringResource(R.string.add_everything),
        about = stringResource(R.string.add_everything_about).takeIf { here > 0 },
        isSelected = !choice.onlyMissing
    ) { onChange(choice.copy(onlyMissing = false)) }
    if (preview.hasSettings) {
        PaperSwitchRow(
            title = stringResource(R.string.also_settings),
            checked = choice.withSettings
        ) { onChange(choice.copy(withSettings = it)) }
        if (choice.withSettings) Text(
            text = stringResource(R.string.also_settings_about),
            style = MaterialTheme.typography.bodySmall,
            color = PaperPalette.MutedOliveTaupe
        )
    }
}

@Composable
internal fun ChoiceRow(label: String, about: String?, isSelected: Boolean, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .paperPress(role = Role.RadioButton, onClick = onClick)
            .clip(RoundedCornerShape(PaperTokens.CornerMedium))
            .background(fadingFill(if (isSelected) PaperPalette.ChosenFill else PaperPalette.CanvasWell))
            .paperBorder(
                1.dp,
                if (isSelected) PaperPalette.AccentTint else PaperPalette.ControlBorder,
                RoundedCornerShape(PaperTokens.CornerMedium)
            )
            .paperSelected(isSelected)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            color = if (isSelected) PaperPalette.AccentTint else PaperPalette.PrimaryInk
        )
        if (about != null) {
            Text(
                text = about,
                style = MaterialTheme.typography.bodySmall,
                color = if (isSelected) PaperPalette.AccentTint else PaperPalette.MutedOliveTaupe
            )
        }
    }
}
