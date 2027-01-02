// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.reminder

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

enum class RepeatUnit { HOURS, DAYS, WEEKS }

data class RepeatEvery(val count: Int, val unit: RepeatUnit) {
    val key: String get() = "EVERY:$count:$unit"
}

object RepeatRule {
    const val DAILY = "DAILY"
    const val WEEKDAYS = "WEEKDAYS"
    const val WEEKLY = "WEEKLY"
    const val MONTHLY = "MONTHLY"
    const val YEARLY = "YEARLY"
    const val MAX_COUNT = 999

    private val NAMED = setOf(DAILY, WEEKDAYS, WEEKLY, MONTHLY, YEARLY)

    fun every(repeat: String?): RepeatEvery? {
        val parts = repeat?.split(':') ?: return null
        if (parts.size != 3 || parts[0] != "EVERY") return null
        val count = parts[1].toIntOrNull()?.takeIf { it in 1..MAX_COUNT } ?: return null
        val unit = RepeatUnit.entries.firstOrNull { it.name == parts[2] } ?: return null
        return RepeatEvery(count, unit)
    }

    fun known(repeat: String?): String? = repeat?.takeIf { it in NAMED || every(it) != null }

    fun first(chosen: LocalDateTime, repeat: String?): LocalDateTime {
        if (repeat != WEEKDAYS) return chosen
        return when (chosen.dayOfWeek) {
            DayOfWeek.SATURDAY -> chosen.plusDays(2)
            DayOfWeek.SUNDAY -> chosen.plusDays(1)
            else -> chosen
        }
    }

    fun next(first: LocalDateTime, repeat: String?, zone: ZoneId, afterMs: Long): Long? {
        val after = Instant.ofEpochMilli(afterMs).atZone(zone).toLocalDate()
        val start = first.toLocalDate()
        val passedDays = ChronoUnit.DAYS.between(start, after).coerceAtLeast(0)
        val every = every(repeat)
        return when {
            every?.unit == RepeatUnit.HOURS -> nextHours(first.toMillis(zone), every.count, afterMs)
            every != null -> {
                val step = every.count * if (every.unit == RepeatUnit.WEEKS) 7L else 1L
                firstAfter(first, zone, afterMs, passedDays / step) { start.plusDays(it * step) }
            }
            repeat == DAILY -> firstAfter(first, zone, afterMs, passedDays) { start.plusDays(it) }
            repeat == WEEKDAYS -> firstAfter(first, zone, afterMs, passedDays) { step ->
                start.plusDays(step).takeIf { it.dayOfWeek < DayOfWeek.SATURDAY }
            }
            repeat == WEEKLY -> firstAfter(first, zone, afterMs, passedDays / 7) { start.plusWeeks(it) }
            repeat == MONTHLY -> {
                val passed = ChronoUnit.MONTHS.between(start.withDayOfMonth(1), after.withDayOfMonth(1))
                firstAfter(first, zone, afterMs, passed.coerceAtLeast(0)) { start.plusMonths(it) }
            }
            repeat == YEARLY -> {
                val passed = (after.year - start.year).toLong()
                firstAfter(first, zone, afterMs, passed.coerceAtLeast(0)) { start.plusYears(it) }
            }
            else -> null
        }
    }

    private fun firstAfter(
        first: LocalDateTime,
        zone: ZoneId,
        afterMs: Long,
        from: Long,
        date: (Long) -> LocalDate?
    ): Long {
        var step = from
        while (true) {
            val at = date(step)?.atTime(first.toLocalTime())?.toMillis(zone)
            if (at != null && at > afterMs) return at
            step++
        }
    }

    private fun nextHours(firstMs: Long, hours: Int, afterMs: Long): Long {
        if (firstMs > afterMs) return firstMs
        val length = hours * 3_600_000L
        return firstMs + ((afterMs - firstMs) / length + 1) * length
    }
}

internal fun LocalDateTime.toMillis(zone: ZoneId): Long = atZone(zone).toInstant().toEpochMilli()

internal fun localTime(ms: Long, zone: ZoneId): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), zone)

data class ReminderPlan(val at: Long, val first: LocalDateTime, val repeat: String?) {
    companion object {
        fun of(
            chosenAt: Long,
            repeat: String?,
            zone: ZoneId = ZoneId.systemDefault(),
            nowMs: Long = System.currentTimeMillis(),
            firstBefore: LocalDateTime? = null
        ): ReminderPlan {
            val first = firstBefore ?: RepeatRule.first(localTime(chosenAt, zone), repeat)
            val at = RepeatRule.next(first, repeat, zone, nowMs) ?: first.toMillis(zone)
            return ReminderPlan(at, first, repeat)
        }
    }
}
