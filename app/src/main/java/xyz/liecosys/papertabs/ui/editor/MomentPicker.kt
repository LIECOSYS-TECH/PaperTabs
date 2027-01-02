// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerState
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperDatePickerDialog
import xyz.liecosys.papertabs.ui.components.PaperSteps
import xyz.liecosys.papertabs.ui.components.SheetExit
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.dateText
import xyz.liecosys.papertabs.ui.theme.PaperPalette

internal fun startingMoment(current: Long?, now: Long, zone: ZoneId): LocalDateTime =
    if (current != null && current > now) {
        LocalDateTime.ofInstant(Instant.ofEpochMilli(current), zone)
    } else {
        LocalDateTime.ofInstant(Instant.ofEpochMilli(now), zone).plusHours(1).truncatedTo(ChronoUnit.HOURS)
    }

internal fun pickerDate(moment: LocalDateTime): Long =
    moment.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

internal fun pickedMoment(pickerDate: Long, hour: Int, minute: Int, zone: ZoneId): Long =
    Instant.ofEpochMilli(pickerDate).atZone(ZoneOffset.UTC).toLocalDate()
        .atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MomentPicker(
    current: Long?,
    confirmLabel: String,
    onPick: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val zone = remember { ZoneId.systemDefault() }
    val start = remember { startingMoment(current, System.currentTimeMillis(), zone) }
    val today = remember { LocalDateTime.now(zone) }
    val dates = remember {
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= pickerDate(today)
            override fun isSelectableYear(year: Int) = year >= today.year
        }
    }
    val isSmall = LocalConfiguration.current.run { screenWidthDp < 360 || screenHeightDp < 600 }
    val dateMode = if (isSmall) DisplayMode.Input else DisplayMode.Picker
    val dateState = rememberDatePickerState(
        initialDisplayMode = dateMode,
        initialSelectedDateMillis = pickerDate(start),
        yearRange = today.year..today.year + 100,
        selectableDates = dates
    )
    val timeState = rememberTimePickerState(
        initialHour = start.hour,
        initialMinute = start.minute,
        is24Hour = DateFormat.is24HourFormat(context)
    )
    LaunchedEffect(dateMode) { dateState.displayMode = dateMode }
    var pickingTime by remember { mutableStateOf(false) }
    var isPast by remember { mutableStateOf(false) }

    val date = dateState.selectedDateMillis
    PaperDatePickerDialog(
        onDismissRequest = onDismiss,
        canDismiss = { !pickingTime },
        onHeld = { exit -> if (exit == SheetExit.Back) pickingTime = false else onDismiss() },
        confirmButton = {
            if (pickingTime) {
                PaperButton(
                    primary = true,
                    onClick = {
                        val moment = pickedMoment(checkNotNull(date), timeState.hour, timeState.minute, zone)
                        isPast = moment <= System.currentTimeMillis()
                        if (!isPast) onPick(moment)
                    }
                ) { Text(confirmLabel) }
            } else {
                PaperButton(primary = true, enabled = date != null, onClick = { pickingTime = true }) {
                    Text(stringResource(R.string.next))
                }
            }
        },
        dismissButton = {
            PaperButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
        }
    ) {
        PaperSteps(pickingTime, PaperPalette.BoardCanvas) { isTime ->
            if (!isTime || date == null) {
                DatePicker(state = dateState, colors = DatePickerDefaults.colors(containerColor = Color.Transparent))
                return@PaperSteps
            }
            TimeStep(date, zone, timeState, isSmall, isPast) { pickingTime = false }
        }
    }
}

@Composable
private fun TimeStep(date: Long, zone: ZoneId, timeState: TimePickerState, isSmall: Boolean, isPast: Boolean, onBack: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = stringResource(R.string.pick_time),
            style = MaterialTheme.typography.titleLarge,
            color = PaperPalette.PrimaryInk,
            modifier = Modifier.fillMaxWidth().semantics { heading() }
        )
        PaperButton(onClick = onBack) {
            Text(
                dateText(
                    LocalContext.current,
                    pickedMoment(date, 12, 0, zone),
                    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_ALL
                )
            )
        }
        if (isSmall) TimeInput(state = timeState) else TimePicker(state = timeState)
        if (isPast) {
            Text(
                text = stringResource(R.string.pick_future_time),
                style = MaterialTheme.typography.labelSmall.copy(color = PaperPalette.DeleteIconTint)
            )
        }
    }
}
