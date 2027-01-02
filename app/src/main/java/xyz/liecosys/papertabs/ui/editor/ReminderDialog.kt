// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.reminder.NoticeBlock
import xyz.liecosys.papertabs.reminder.ReminderNotices
import xyz.liecosys.papertabs.reminder.ReminderPlan
import xyz.liecosys.papertabs.reminder.RepeatEvery
import xyz.liecosys.papertabs.reminder.RepeatRule
import xyz.liecosys.papertabs.reminder.RepeatUnit
import xyz.liecosys.papertabs.reminder.toMillis
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperChip
import xyz.liecosys.papertabs.ui.components.PaperChips
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.fadingFill
import xyz.liecosys.papertabs.ui.components.momentText
import xyz.liecosys.papertabs.ui.components.openNotificationSettings
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.components.rememberNoticeBlock
import xyz.liecosys.papertabs.ui.components.repeatText
import xyz.liecosys.papertabs.ui.components.timeText
import xyz.liecosys.papertabs.ui.components.untilText
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

private const val MORNING = 9
private const val EVENING = 18
private const val NIGHT_ENDS = 5
private const val SOON_MINUTES = 5L
private const val CUSTOM = "CUSTOM"

internal fun nextEvening(now: LocalDateTime): LocalDateTime {
    val evening = now.toLocalDate().atTime(EVENING, 0)
    return if (evening.isAfter(now.plusMinutes(SOON_MINUTES))) evening else evening.plusDays(1)
}

internal fun nextMorning(now: LocalDateTime): LocalDateTime {
    val morning = now.toLocalDate().atTime(MORNING, 0)
    return if (now.hour < NIGHT_ENDS) morning else morning.plusDays(1)
}

@Composable
internal fun ReminderDialog(
    current: ReminderPlan?,
    snoozeUntil: Long?,
    onSet: (ReminderPlan) -> Unit,
    onClear: () -> Unit,
    onCancelSnooze: () -> Unit,
    onDismiss: () -> Unit,
    suggested: LocalDateTime? = null
) {
    val context = LocalContext.current
    val block by rememberNoticeBlock(ReminderNotices.REMINDERS)
    val everyBefore = remember { RepeatRule.every(current?.repeat) }
    var choice by remember { mutableStateOf(if (everyBefore != null) CUSTOM else current?.repeat) }
    var count by remember { mutableStateOf((everyBefore?.count ?: 2).toString()) }
    var unit by remember { mutableStateOf(everyBefore?.unit ?: RepeatUnit.DAYS) }
    var showPicker by remember { mutableStateOf(false) }
    val zone = remember { ZoneId.systemDefault() }
    val now = remember { LocalDateTime.now(zone) }

    val every = count.toIntOrNull()?.takeIf { it in 1..RepeatRule.MAX_COUNT }?.let { RepeatEvery(it, unit) }
    val canSet = choice != CUSTOM || every != null
    val repeat = if (choice == CUSTOM) every?.key else choice
    val small = MaterialTheme.typography.labelSmall

    fun planFor(at: Long) = ReminderPlan.of(at, repeat, zone)

    PaperAlertDialog(
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.reminder_title),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NoticeBlockedWarning(block, R.string.reminder_blocked, ReminderNotices.REMINDERS)
                if (snoozeUntil != null) {
                    SnoozedRow(snoozeUntil, onCancelSnooze)
                }
                Text(stringResource(R.string.reminder_repeat), style = small.copy(color = PaperPalette.MutedOliveTaupe))
                RepeatChips(choice) { choice = it }
                if (choice == CUSTOM) {
                    CustomRepeat(count, { count = it }, unit, { unit = it })
                }
                if (suggested != null) {
                    val plan = planFor(suggested.toMillis(zone))
                    PresetRow(
                        label = momentText(context, plan.at),
                        about = repeatText(context, plan.repeat, plan.first),
                        isActive = true,
                        onClick = { if (canSet) showPicker = true }
                    )
                } else if (current != null) {
                    val plan = if (repeat == current.repeat) current else planFor(current.at)
                    PresetRow(
                        label = momentText(context, plan.at),
                        about = repeatText(context, plan.repeat, plan.first),
                        isActive = true,
                        onClick = { if (canSet) showPicker = true }
                    )
                    ReminderPresets(now, zone, ::planFor, onSet = { if (canSet) onSet(it) })
                } else {
                    ReminderPresets(now, zone, ::planFor, onSet = { if (canSet) onSet(it) }) { if (canSet) showPicker = true }
                }
                if (current != null && suggested == null) {
                    PaperButton(onClick = onClear) { Text(stringResource(R.string.clear_reminder)) }
                }
            }
        },
        confirmButton = {
            if (suggested != null) {
                val plan = planFor(suggested.toMillis(zone))
                PaperButton(
                    primary = true,
                    enabled = canSet && plan.at > System.currentTimeMillis(),
                    onClick = { onSet(plan) }
                ) { Text(stringResource(R.string.set_reminder)) }
            } else if (current != null) {
                val plan = if (repeat == current.repeat) current else planFor(current.at)
                PaperButton(
                    primary = true,
                    enabled = canSet && repeat != current.repeat && plan.at > System.currentTimeMillis(),
                    onClick = { onSet(plan) }
                ) { Text(stringResource(R.string.save)) }
            }
        },
        dismissButton = {
            PaperButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )

    if (showPicker) {
        MomentPicker(
            current = suggested?.toMillis(zone) ?: current?.at,
            confirmLabel = stringResource(R.string.set_reminder),
            onPick = { onSet(planFor(it)) },
            onDismiss = { showPicker = false }
        )
    }
}

@Composable
private fun LocalDateTime.presetName(now: LocalDateTime, isMorning: Boolean): String {
    val isToday = toLocalDate() == now.toLocalDate()
    return stringResource(
        when {
            isMorning && isToday -> R.string.this_morning
            isMorning -> R.string.tomorrow_morning
            isToday -> R.string.later_today
            else -> R.string.tomorrow_evening
        }
    )
}

@Composable
internal fun NoticeBlockedWarning(block: NoticeBlock, message: Int, channel: String) {
    if (block == NoticeBlock.None) return
    val context = LocalContext.current
    Text(
        text = stringResource(message),
        style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.DeleteIconTint)
    )
    PaperButton(onClick = { openNotificationSettings(context, channel) }) {
        Text(stringResource(R.string.notification_settings))
    }
}

@Composable
private fun RepeatChips(selected: String?, onSelect: (String?) -> Unit) {
    PaperChips {
        listOf(
            null to R.string.repeat_once,
            RepeatRule.DAILY to R.string.repeat_daily,
            RepeatRule.WEEKDAYS to R.string.repeat_weekdays,
            RepeatRule.WEEKLY to R.string.repeat_weekly,
            RepeatRule.MONTHLY to R.string.repeat_monthly,
            RepeatRule.YEARLY to R.string.repeat_yearly,
            CUSTOM to R.string.repeat_custom
        ).forEach { (key, label) -> PaperChip(stringResource(label), key == selected, { onSelect(key) }) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomRepeat(count: String, onCount: (String) -> Unit, unit: RepeatUnit, onUnit: (RepeatUnit) -> Unit) {
    val number = count.toIntOrNull() ?: 0
    val howOften = stringResource(R.string.repeat_how_often)
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(PaperTokens.Space2),
        verticalArrangement = Arrangement.spacedBy(PaperTokens.Space2),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        Text(stringResource(R.string.repeat_every), style = MaterialTheme.typography.bodyMedium)
        BasicTextField(
            value = count,
            onValueChange = { typed -> onCount(typed.filter { it in '0'..'9' }.take(3)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.PrimaryInk, textAlign = TextAlign.Center),
            cursorBrush = SolidColor(PaperPalette.PrimaryInk),
            modifier = Modifier
                .width(56.dp)
                .clip(RoundedCornerShape(PaperTokens.CornerSmall))
                .background(PaperPalette.CanvasWell)
                .semantics { contentDescription = howOften }
                .padding(vertical = 8.dp)
        )
        listOf(
            RepeatUnit.HOURS to R.plurals.unit_hours,
            RepeatUnit.DAYS to R.plurals.unit_days,
            RepeatUnit.WEEKS to R.plurals.unit_weeks
        ).forEach { (key, label) -> PaperChip(pluralStringResource(label, number), key == unit, { onUnit(key) }) }
    }
}

@Composable
private fun PresetRow(label: String, about: String? = null, isActive: Boolean = false, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .paperPress(onClick = onClick)
            .clip(RoundedCornerShape(PaperTokens.CornerSmall))
            .background(fadingFill(if (isActive) PaperPalette.ChosenFill else PaperPalette.CanvasWell))
            .padding(horizontal = 12.dp, vertical = 12.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(color = if (isActive) PaperPalette.AccentTint else PaperPalette.PrimaryInk)
        )
        if (about != null) {
            Text(
                text = about,
                style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.MutedOliveTaupe)
            )
        }
    }
}

@Composable
private fun SnoozedRow(until: Long, onCancel: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(R.string.snoozed_until, untilText(LocalContext.current, until)),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        PaperButton(onClick = onCancel) { Text(stringResource(R.string.cancel_snooze)) }
    }
}

@Composable
private fun ReminderPresets(
    now: LocalDateTime,
    zone: ZoneId,
    planFor: (Long) -> ReminderPlan,
    onSet: (ReminderPlan) -> Unit,
    onPick: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val soon = now.plusHours(1).truncatedTo(ChronoUnit.MINUTES)
    listOf(
        stringResource(R.string.reminder_in_hour) to soon,
        nextEvening(now).let { it.presetName(now, isMorning = false) to it },
        nextMorning(now).let { it.presetName(now, isMorning = true) to it }
    ).forEach { (label, moment) ->
        val isHour = moment == soon
        val shown = planFor(moment.toMillis(zone))
        PresetRow(
            label = if (isHour) label else stringResource(R.string.preset_at, label, timeText(context, shown.at)),
            about = shown.at.takeIf { shown.first != moment }
                ?.let { stringResource(R.string.first_reminder, momentText(context, it)) },
            onClick = {
                onSet(if (isHour) planFor(LocalDateTime.now(zone).plusHours(1).toMillis(zone)) else shown)
            }
        )
    }
    if (onPick != null) PresetRow(label = stringResource(R.string.pick_moment), onClick = onPick)
}
