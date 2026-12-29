package cc.hafa.latr.util

// The dates a row shows, ported from inbox's android/core mail/TimeFormat.kt.

import cc.hafa.latr.util.SnoozeSuggestions.LABEL_LOCALE
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val SHORT_DATE = DateTimeFormatter.ofPattern("MMM d", LABEL_LOCALE)
private val SHORT_DATE_YEAR = DateTimeFormatter.ofPattern("MMM d, yyyy", LABEL_LOCALE)
private val WEEKDAY_SHORT = DateTimeFormatter.ofPattern("EEE", LABEL_LOCALE)
private val WEEKDAY_LONG = DateTimeFormatter.ofPattern("EEEE", LABEL_LOCALE)
private const val WEEK_DAYS = 7

private fun zoned(epoch: Long, zone: ZoneId): ZonedDateTime = Instant.ofEpochMilli(epoch).atZone(zone)

/** Whole calendar days from [from]'s day to [to]'s day (negative when [to] is earlier). */
fun dayDistance(from: Long, to: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
    ChronoUnit.DAYS.between(zoned(from, zone).toLocalDate(), zoned(to, zone).toLocalDate())

/** A row's date: `HH:mm` today, `Oct 28` this year, `Oct 28, 2025` before. */
fun formatListDate(epoch: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val date = zoned(epoch, zone)
    return when {
        dayDistance(epoch, now, zone) == 0L -> SnoozeSuggestions.formatClock(epoch, zone)
        date.year == zoned(now, zone).year -> SHORT_DATE.format(date)
        else -> SHORT_DATE_YEAR.format(date)
    }
}

/** A wake time: `20:30` today, `Tue 09:00` within a week, `Nov 19 09:00` later. */
fun formatWakeTime(epoch: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val distance = dayDistance(now, epoch, zone)
    val clock = SnoozeSuggestions.formatClock(epoch, zone)
    return when {
        distance == 0L -> clock
        distance in 1 until WEEK_DAYS -> "${WEEKDAY_SHORT.format(zoned(epoch, zone))} $clock"
        else -> "${SHORT_DATE.format(zoned(epoch, zone))} $clock"
    }
}

/** The marker on a todo whose snooze ended: `Woke at 09:00`, `Woke yesterday at 09:00`, `Woke Friday at 09:00`. */
fun lapsedMarker(snoozeUntil: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val distance = dayDistance(snoozeUntil, now, zone)
    val clock = SnoozeSuggestions.formatClock(snoozeUntil, zone)
    val date = zoned(snoozeUntil, zone)
    return when {
        distance == 0L -> "Woke at $clock"
        distance == 1L -> "Woke yesterday at $clock"
        distance < WEEK_DAYS -> "Woke ${WEEKDAY_LONG.format(date)} at $clock"
        else -> "Woke ${SHORT_DATE.format(date)} at $clock"
    }
}
