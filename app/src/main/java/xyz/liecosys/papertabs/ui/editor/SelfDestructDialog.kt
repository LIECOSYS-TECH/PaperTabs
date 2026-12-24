// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import android.content.Context
import android.text.format.DateUtils
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.components.paperSelected
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperPalette

private const val MINUTE_MS = 60_000L
private const val HOUR = 60
private const val DAY = 24 * HOUR
private const val WARNING_MARGIN_MS = 5_000L
private val DELAYS = listOf(15, HOUR, DAY, 7 * DAY)
private val WARNINGS = listOf(1, 5, 15, HOUR, DAY)

internal fun warningFits(minutes: Int, remainingMs: Long): Boolean =
    remainingMs - minutes * MINUTE_MS > WARNING_MARGIN_MS

internal fun fittingWarning(wanted: Int, remainingMs: Long): Int =
    WARNINGS.lastOrNull { it <= wanted && warningFits(it, remainingMs) } ?: WARNINGS.first()

internal fun usualWarning(remainingMs: Long): Int =
    WARNINGS.lastOrNull { it * MINUTE_MS * 3 <= remainingMs } ?: WARNINGS.first()

internal fun formatShortMoment(context: Context, moment: Long): String = DateUtils.formatDateTime(
    context,
    moment,
    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL
)

@Composable
private fun lengthText(minutes: Int): String = when {
    minutes >= 7 * DAY -> pluralStringResource(R.plurals.days, minutes / DAY, minutes / DAY)
    minutes >= HOUR -> pluralStringResource(R.plurals.hours, minutes / HOUR, minutes / HOUR)
    else -> pluralStringResource(R.plurals.minutes, minutes, minutes)
}

@Composable
private fun Chips(options: List<Pair<Int, String>>, selected: Int?, enabled: (Int) -> Boolean, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (value, label) ->
            val active = value == selected
            val usable = enabled(value)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .alpha(if (usable) 1f else 0.4f)
                    .clip(RoundedCornerShape(50))
                    .background(if (active) PaperPalette.ChecklistActiveBg else PaperPalette.LineBoxFill)
                    .paperSelected(active)
                    .paperPress(enabled = usable, pressScale = 0.94f, role = Role.RadioButton) { onSelect(value) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                        color = if (active) PaperPalette.ChecklistActiveTint else PaperPalette.PrimaryInk
                    )
                )
            }
        }
    }
}

@Composable
internal fun SelfDestructDialog(
    currentDestructAt: Long?,
    currentNotifyMinutes: Int?,
    onSelectDestruct: (Long, Int?) -> Unit,
    onClearDestruct: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var moment by remember { mutableStateOf(currentDestructAt) }
    var delay by remember { mutableIntStateOf(DELAYS.first()) }
    var warns by remember { mutableStateOf(currentDestructAt == null || (currentNotifyMinutes ?: 0) > 0) }
    var wantedWarning by remember { mutableStateOf(currentNotifyMinutes?.takeIf { currentDestructAt != null && it > 0 }) }
    var showPicker by remember { mutableStateOf(false) }
    var isPast by remember { mutableStateOf(false) }
    val picked = moment

    fun target(now: Long) = moment ?: (now + delay * MINUTE_MS)

    val now = System.currentTimeMillis()
    val remaining = target(now) - now
    fun warningFor(remainingMs: Long) = wantedWarning?.let { fittingWarning(it, remainingMs) } ?: usualWarning(remainingMs)
    val warning = warningFor(remaining)
    val view = LocalView.current
    val small = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp)

    PaperAlertDialog(
        shape = RoundedCornerShape(24.dp),
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.destruct_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.destruct_about), style = small.copy(color = PaperPalette.DeleteIconTint))
                val notificationsAllowed by rememberNotificationsAllowed()
                if (!notificationsAllowed) {
                    Text(stringResource(R.string.destruct_no_warning_possible), style = small.copy(color = PaperPalette.DeleteIconTint))
                    PaperButton(onClick = { openNotificationSettings(context) }) {
                        Text(stringResource(R.string.notification_settings))
                    }
                }
                Text(stringResource(R.string.destruct_when), style = small.copy(color = PaperPalette.MutedOliveTaupe))
                Chips(
                    options = listOf(
                        15 to stringResource(R.string.chip_15_min),
                        HOUR to stringResource(R.string.chip_1_hour),
                        DAY to stringResource(R.string.chip_24_hours),
                        7 * DAY to stringResource(R.string.chip_7_days)
                    ),
                    selected = delay.takeIf { picked == null },
                    enabled = { true },
                    onSelect = {
                        moment = null
                        delay = it
                        isPast = false
                    }
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (picked != null) PaperPalette.ChecklistActiveBg else PaperPalette.LineBoxFill)
                        .paperSelected(picked != null)
                        .paperPress(pressScale = 0.97f) { showPicker = true }
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = picked?.let { formatShortMoment(context, it) } ?: stringResource(R.string.pick_moment),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Medium,
                            color = if (picked != null) PaperPalette.ChecklistActiveTint else PaperPalette.PrimaryInk
                        )
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(value = warns, role = Role.Switch) {
                            if (FontStyleStore.hapticsEnabled.value) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            warns = it
                        },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.destruct_warn),
                        style = MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.PrimaryInk),
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = warns,
                        onCheckedChange = null,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = PaperPalette.BoardCanvas,
                            checkedTrackColor = PaperPalette.ChecklistActiveTint
                        )
                    )
                }
                AnimatedVisibility(visible = warns) {
                Chips(
                    options = listOf(
                        1 to stringResource(R.string.chip_1m),
                        5 to stringResource(R.string.chip_5m),
                        15 to stringResource(R.string.chip_15m),
                        HOUR to stringResource(R.string.chip_1h),
                        DAY to stringResource(R.string.chip_1d)
                    ),
                    selected = warning,
                    enabled = { warningFits(it, remaining) },
                    onSelect = { wantedWarning = it }
                )
                }
                Text(
                    text = if (!warns) {
                        stringResource(R.string.destruct_no_warning)
                    } else if (!warningFits(warning, remaining)) {
                        stringResource(R.string.destruct_warns_now)
                    } else {
                        stringResource(R.string.destruct_warns, lengthText(warning))
                    },
                    style = small.copy(color = PaperPalette.MutedOliveTaupe)
                )
                if (isPast) {
                    Text(stringResource(R.string.pick_future_time), style = small.copy(color = PaperPalette.DeleteIconTint))
                }
                if (currentDestructAt != null) {
                    PaperButton(onClick = onClearDestruct) { Text(stringResource(R.string.destruct_turn_off)) }
                }
            }
        },
        confirmButton = {
            PaperButton(
                primary = true,
                onClick = {
                    val tapped = System.currentTimeMillis()
                    val at = target(tapped)
                    isPast = at <= tapped
                    if (!isPast) onSelectDestruct(at, warningFor(at - tapped).takeIf { warns })
                }
            ) {
                Text(
                    text = if (picked != null) {
                        stringResource(R.string.destruct_on, formatShortMoment(context, picked))
                    } else {
                        stringResource(R.string.destruct_in, lengthText(delay))
                    },
                    color = PaperPalette.DeleteIconTint
                )
            }
        },
        dismissButton = {
            PaperButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
        }
    )

    if (showPicker) {
        MomentPicker(
            current = picked,
            confirmLabel = stringResource(R.string.use_this_time),
            onPick = {
                moment = it
                isPast = false
                showPicker = false
            },
            onDismiss = { showPicker = false }
        )
    }
}
