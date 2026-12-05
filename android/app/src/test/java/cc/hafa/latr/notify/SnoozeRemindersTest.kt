package cc.hafa.latr.notify

import cc.hafa.latr.data.Todo
import cc.hafa.latr.data.TodoState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class SnoozeRemindersTest {
    private val utc: ZoneId = ZoneOffset.UTC

    private fun millis(iso: String, zone: ZoneId = utc): Long = LocalDateTime.parse(iso).atZone(zone).toInstant().toEpochMilli()

    private fun end(id: String, until: String) = SnoozeEnd(todoItemId(id), until)

    @Test
    fun `item ids carry the todo prefix inbox's server uses`() {
        assertEquals("todo:abc", todoItemId("abc"))
        assertEquals("abc", todoIdOf("todo:abc"))
        assertNull(todoIdOf("18c2f0a1b2"))
    }

    @Test
    fun `a todo waits on its snooze unless done, deleted, unsnoozed or unreadable`() {
        val snoozed = Todo(id = "a", text = "x", snoozeUntil = "2026-12-04T09:00:00")
        assertEquals(end("a", "2026-12-04T09:00:00"), todoSnoozeEnd(snoozed))
        assertEquals(end("a", "2026-12-04T09:00:00"), todoSnoozeEnd(snoozed.copy(snoozeUntil = "2026-12-04T09:00")))
        assertNull(todoSnoozeEnd(snoozed.copy(state = TodoState.DONE)))
        assertNull(todoSnoozeEnd(snoozed.copy(deleted = true)))
        assertNull(todoSnoozeEnd(snoozed.copy(snoozeUntil = null)))
        assertNull(todoSnoozeEnd(snoozed.copy(snoozeUntil = "tomorrow")))
    }

    @Test
    fun `pending ends leave out those ended before the read window`() {
        val todos = listOf(
            Todo(id = "old", snoozeUntil = "2026-12-02T09:00:00"),
            Todo(id = "recent", snoozeUntil = "2026-12-03T12:00:00"),
            Todo(id = "ahead", snoozeUntil = "2026-12-05T09:00:00"),
        )
        assertEquals(
            listOf(end("recent", "2026-12-03T12:00:00"), end("ahead", "2026-12-05T09:00:00")),
            pendingSnoozeEnds(todos, "2026-12-03T10:00:00"),
        )
    }

    @Test
    fun `the first check notifies nothing and waits on the earliest end ahead`() {
        val ends = listOf(end("b", "2026-12-04T18:00:00"), end("a", "2026-12-04T09:00:00"), end("c", "2026-12-04T20:00:00"))
        val result = checkSnoozes(ends, null, millis("2026-12-04T10:00:00"), utc)
        assertEquals(emptyList<SnoozeEnd>(), result.ended)
        assertEquals(end("b", "2026-12-04T18:00:00"), result.next)
    }

    @Test
    fun `a check notifies the snoozes ended since the last, earliest first`() {
        val ends = listOf(
            end("before", "2026-12-04T08:00:00"),
            end("second", "2026-12-04T09:30:00"),
            end("first", "2026-12-04T09:00:00"),
            end("ahead", "2026-12-04T12:00:00"),
        )
        val since = LastCheck(millis("2026-12-04T08:00:00"), utc)
        val result = checkSnoozes(ends, since, millis("2026-12-04T10:00:00"), utc)
        assertEquals(listOf(end("first", "2026-12-04T09:00:00"), end("second", "2026-12-04T09:30:00")), result.ended)
        assertEquals(end("ahead", "2026-12-04T12:00:00"), result.next)
    }

    @Test
    fun `nothing ahead means no alarm`() {
        val result = checkSnoozes(listOf(end("a", "2026-12-04T09:00:00")), null, millis("2026-12-04T10:00:00"), utc)
        assertNull(result.next)
    }

    @Test
    fun `ends at the same instant wait in item order`() {
        val ends = listOf(end("b", "2026-12-04T12:00:00"), end("a", "2026-12-04T12:00:00"))
        assertEquals(end("a", "2026-12-04T12:00:00"), checkSnoozes(ends, null, millis("2026-12-04T10:00:00"), utc).next)
    }

    @Test
    fun `flying east skips no snooze`() {
        // Last checked at 08:00 in New York; now 15:00 in Berlin (09:00 New York).
        val newYork = ZoneId.of("America/New_York")
        val berlin = ZoneId.of("Europe/Berlin")
        val since = LastCheck(millis("2026-12-04T08:00:00", newYork), newYork)
        val now = millis("2026-12-04T15:00:00", berlin)
        val ends = listOf(end("noon", "2026-12-04T12:00:00"), end("evening", "2026-12-04T18:00:00"))
        val result = checkSnoozes(ends, since, now, berlin)
        assertEquals(listOf(end("noon", "2026-12-04T12:00:00")), result.ended)
        assertEquals(end("evening", "2026-12-04T18:00:00"), result.next)
    }

    @Test
    fun `flying west repeats no snooze`() {
        // Last checked at 15:00 in Berlin, after noon's reminder; now 10:00 in New York.
        val newYork = ZoneId.of("America/New_York")
        val berlin = ZoneId.of("Europe/Berlin")
        val since = LastCheck(millis("2026-12-04T15:00:00", berlin), berlin)
        val now = millis("2026-12-04T10:00:00", newYork)
        val ends = listOf(end("noon", "2026-12-04T12:00:00"))
        val result = checkSnoozes(ends, since, now, newYork)
        assertEquals(emptyList<SnoozeEnd>(), result.ended)
        assertEquals(end("noon", "2026-12-04T12:00:00"), result.next)
    }

    @Test
    fun `a reminder shows the text without markers and says it is back`() {
        val content = reminderContent(end("a", "2026-12-04T09:00:00"), "  Call *Ana* about _taxes_ ", utc)
        assertEquals("Call Ana about taxes", content.title)
        assertEquals("Back from snooze", content.body)
        assertEquals("todo:a", content.tag)
        assertEquals(millis("2026-12-04T09:00:00"), content.at)
        assertEquals("Todo", reminderContent(end("a", "2026-12-04T09:00:00"), " ", utc).title)
    }

    @Test
    fun `reminders go once their todo is done or snoozed again, and stay while it isn't listed`() {
        val now = millis("2026-12-04T10:00:00")
        val todos = listOf(
            Todo(id = "woke", snoozeUntil = "2026-12-04T09:00:00"),
            Todo(id = "done", state = TodoState.DONE),
            Todo(id = "again", snoozeUntil = "2026-12-05T09:00:00"),
            Todo(id = "edited"),
        )
        val shown = listOf("todo:woke", "todo:done", "todo:again", "todo:edited", "todo:gone")
        assertEquals(listOf("todo:done", "todo:again", "todo:edited"), staleReminders(shown, todos, now, utc))
    }
}
