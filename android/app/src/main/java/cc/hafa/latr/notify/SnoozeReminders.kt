package cc.hafa.latr.notify

import cc.hafa.latr.data.Todo
import cc.hafa.latr.data.TodoState
import cc.hafa.latr.util.InlineStyle
import cc.hafa.latr.util.LocalDateTimeUtil
import java.time.ZoneId
import java.time.format.DateTimeParseException

private const val TODO_ITEM_PREFIX = "todo:"

/** The snooze item id of a todo, as inbox's server and phones name it: `todo:` and its id. */
fun todoItemId(todoId: String): String = TODO_ITEM_PREFIX + todoId

/** The todo a snooze item id names, or null when it names something else (an inbox thread). */
fun todoIdOf(itemId: String): String? = itemId.removePrefix(TODO_ITEM_PREFIX).takeIf { itemId.startsWith(TODO_ITEM_PREFIX) }

/** An item's snooze end as stored: a local `YYYY-MM-DDTHH:mm:ss`, read in the device's zone. */
data class SnoozeEnd(
    /** the snoozed todo's [todoItemId] */
    val itemId: String,
    /** when the snooze ends, local wall time */
    val until: String,
) {
    /** When the snooze ends in [zone], epoch milliseconds. */
    fun endsAt(zone: ZoneId): Long = LocalDateTimeUtil.toEpochMillis(until, zone)
}

/** What a snooze check found: the snoozes to notify about, and the one to wait on next. */
data class SnoozeCheck(
    /** snoozes that ended after the last check and by now, earliest first */
    val ended: List<SnoozeEnd>,
    /** the earliest snooze still ahead, or null when none is */
    val next: SnoozeEnd?,
)

/** When the last snooze check ran, and the zone the phone was in then. */
data class LastCheck(
    /** when it ran, epoch milliseconds */
    val at: Long,
    /** the phone's zone at the time */
    val zone: ZoneId,
)

/** The text of a todo's reminder notification. */
data class ReminderContent(
    /** the todo's text, markers removed */
    val title: String,
    /** the line under it */
    val body: String,
    /** the notification's tag: the todo's [todoItemId] */
    val tag: String,
    /** when the snooze ended, epoch milliseconds */
    val at: Long,
)

/** Whether [value] is a local time the reminders can read. */
private fun isLocalIso(value: String): Boolean =
    try {
        LocalDateTimeUtil.withSeconds(value)
        true
    } catch (_: DateTimeParseException) {
        false
    }

/**
 * A todo's snooze end, or null when it has none to wait on: deleted, done, never snoozed, or a
 * time that can't be read. One whose snooze already passed still has one (the time it woke).
 */
fun todoSnoozeEnd(todo: Todo): SnoozeEnd? {
    val until = todo.snoozeUntil
    return if (todo.deleted || todo.state == TodoState.DONE || until == null || !isLocalIso(until)) {
        null
    } else {
        SnoozeEnd(todoItemId(todo.id), LocalDateTimeUtil.withSeconds(until))
    }
}

/** The snooze ends of [todos] no earlier than [from] (a local time), as a check reads them. */
fun pendingSnoozeEnds(todos: List<Todo>, from: String): List<SnoozeEnd> =
    todos.mapNotNull(::todoSnoozeEnd).filter { it.until >= from }

/**
 * Sort [ends] for a check at [now]: those that ended after the previous check [since] are due a
 * notification (none on the first check, when [since] is null), and the earliest still ahead is
 * the one to wait on. After a zone change, "ended since" goes by wall time: a snooze ended when
 * its wall time lies after the old check's wall time (in the old zone) and by now's, so flying east
 * skips none and flying west repeats none.
 */
fun checkSnoozes(ends: List<SnoozeEnd>, since: LastCheck?, now: Long, zone: ZoneId): SnoozeCheck {
    val order = compareBy<SnoozeEnd>({ it.endsAt(zone) }, { it.itemId })
    val ended = if (since == null) {
        emptyList()
    } else if (since.zone == zone) {
        ends.filter { it.endsAt(zone) in (since.at + 1)..now }
    } else {
        val from = LocalDateTimeUtil.fromEpochMillis(since.at, since.zone)
        val until = LocalDateTimeUtil.fromEpochMillis(now, zone)
        ends.filter { it.until > from && it.until <= until }
    }
    return SnoozeCheck(ended.sortedWith(order), ends.filter { it.endsAt(zone) > now }.minWithOrNull(order))
}

/** The reminder for a todo whose snooze ended: its text, markers removed, and "Back from snooze". */
fun reminderContent(snooze: SnoozeEnd, text: String, zone: ZoneId): ReminderContent =
    ReminderContent(
        title = InlineStyle.plain(text).trim().ifEmpty { "Todo" },
        body = "Back from snooze",
        tag = snooze.itemId,
        at = snooze.endsAt(zone),
    )

/**
 * The shown reminders (by tag) that no longer apply, given the listed todos: the todo is done,
 * snoozed again past [now], or no longer marked as woken. One whose todo isn't listed is kept, as
 * the list may not be the account's yet (at launch it starts as the phone's own).
 */
fun staleReminders(shownTags: Collection<String>, todos: List<Todo>, now: Long, zone: ZoneId): List<String> {
    val byId = todos.associateBy { it.id }
    return shownTags.filter { tag ->
        val todo = todoIdOf(tag)?.let(byId::get)
        val end = todo?.let(::todoSnoozeEnd)
        todo != null && (end == null || end.endsAt(zone) > now)
    }
}
