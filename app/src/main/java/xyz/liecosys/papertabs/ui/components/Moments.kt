// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.delay
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.reminder.RepeatRule
import xyz.liecosys.papertabs.reminder.RepeatUnit
import xyz.liecosys.papertabs.reminder.localTime
import xyz.liecosys.papertabs.reminder.toMillis

private const val MINUTE_MS = 60_000L

@Composable
fun rememberNow(): Long {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(MINUTE_MS - System.currentTimeMillis() % MINUTE_MS)
            value = System.currentTimeMillis()
        }
    }
    return now
}

fun dateText(context: Context, at: Long, flags: Int): String =
    DateUtils.formatDateTime(context, at, flags).replace('\u202F', '\u00A0')

fun timeText(context: Context, at: Long): String = dateText(context, at, DateUtils.FORMAT_SHOW_TIME)

fun daysUntil(at: Long, nowMs: Long = System.currentTimeMillis()): Long {
    val zone = ZoneId.systemDefault()
    return ChronoUnit.DAYS.between(localTime(nowMs, zone).toLocalDate(), localTime(at, zone).toLocalDate())
}

fun momentText(context: Context, at: Long, nowMs: Long = System.currentTimeMillis()): String = when (daysUntil(at, nowMs)) {
    0L -> context.getString(R.string.moment_today, timeText(context, at))
    1L -> context.getString(R.string.moment_tomorrow, timeText(context, at))
    else -> dateText(
        context,
        at,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_ALL
    )
}

fun untilText(context: Context, at: Long): String =
    if (daysUntil(at) == 0L) timeText(context, at) else momentText(context, at)

fun repeatText(context: Context, repeat: String?, first: LocalDateTime): String? {
    val at = first.toMillis(ZoneId.systemDefault())
    val every = RepeatRule.every(repeat)
    fun date(flags: Int) = dateText(context, at, flags)
    return when {
        every != null -> {
            val plural = when (every.unit) {
                RepeatUnit.HOURS -> R.plurals.every_hours
                RepeatUnit.DAYS -> R.plurals.every_days
                RepeatUnit.WEEKS -> R.plurals.every_weeks
            }
            context.resources.getQuantityString(plural, every.count, every.count)
        }
        repeat == RepeatRule.DAILY -> context.getString(R.string.repeat_daily)
        repeat == RepeatRule.WEEKDAYS -> context.getString(R.string.repeat_weekdays)
        repeat == RepeatRule.WEEKLY -> context.getString(R.string.repeat_weekly_on, date(DateUtils.FORMAT_SHOW_WEEKDAY))
        repeat == RepeatRule.MONTHLY -> context.getString(R.string.repeat_monthly_on, first.dayOfMonth)
        repeat == RepeatRule.YEARLY -> context.getString(
            R.string.repeat_yearly_on,
            date(DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_YEAR)
        )
        else -> null
    }
}
