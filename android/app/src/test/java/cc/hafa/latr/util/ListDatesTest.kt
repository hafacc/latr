package cc.hafa.latr.util

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class ListDatesTest {
    private val zone = ZoneId.of("America/New_York")
    private val now = at(2026, 4, 15, 12, 0)

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        LocalDateTime.of(year, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `list date is the clock today, the date this year, and the year before`() {
        assertEquals("09:05", formatListDate(at(2026, 4, 15, 9, 5), now, zone))
        assertEquals("Apr 14", formatListDate(at(2026, 4, 14, 20, 0), now, zone))
        assertEquals("Dec 31, 2025", formatListDate(at(2025, 12, 31, 8, 0), now, zone))
    }

    @Test
    fun `wake time is the clock today, the weekday within a week, else the date`() {
        assertEquals("20:30", formatWakeTime(at(2026, 4, 15, 20, 30), now, zone))
        assertEquals("Thu 09:00", formatWakeTime(at(2026, 4, 16, 9, 0), now, zone))
        assertEquals("Apr 22 09:00", formatWakeTime(at(2026, 4, 22, 9, 0), now, zone))
    }

    @Test
    fun `lapsed marker names when the snooze ended`() {
        assertEquals("Woke at 09:00", lapsedMarker(at(2026, 4, 15, 9, 0), now, zone))
        assertEquals("Woke yesterday at 18:00", lapsedMarker(at(2026, 4, 14, 18, 0), now, zone))
        assertEquals("Woke Monday at 07:00", lapsedMarker(at(2026, 4, 13, 7, 0), now, zone))
        assertEquals("Woke Apr 1 at 07:00", lapsedMarker(at(2026, 4, 1, 7, 0), now, zone))
    }
}
