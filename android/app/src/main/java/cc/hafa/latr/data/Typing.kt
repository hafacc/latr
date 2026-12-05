package cc.hafa.latr.data

import cc.hafa.latr.util.LocalDateTimeUtil
import java.time.ZoneId

// Undo and the end of an edit; web's utils/typing.ts is the same. Both run
// testdata/todo-typing-fixtures.json.

// Whether this row is active and woke from a snooze at or before [now].
private fun Todo.woke(now: Long, zone: ZoneId): Boolean =
    state != TodoState.DONE && snoozeUntil?.let { LocalDateTimeUtil.toEpochMillis(it, zone) <= now } == true

/**
 * This todo given new [text] while it is edited. A row woken from a snooze drops its snooze and any
 * place a move gave it, keeping where it sits (`modifiedAt` becomes its wake time); any other row
 * changes only its text.
 */
fun Todo.withText(text: String, now: Long, zone: ZoneId = ZoneId.systemDefault()): Todo {
    val wokeAt = snoozeUntil
    return if (wokeAt != null && woke(now, zone)) {
        copy(text = text, snoozeUntil = null, position = null, modifiedAt = LocalDateTimeUtil.toEpochMillis(wokeAt, zone))
    } else {
        copy(text = text)
    }
}

/**
 * What undoing an action writes back for this todo, as it was before: the text typed into
 * [current] since is kept unless it is blank; a todo no longer live (deleted) comes back as it was.
 */
fun Todo.undone(current: Todo?, now: Long, zone: ZoneId = ZoneId.systemDefault()): Todo =
    if (current == null || current.text == text || current.text.isBlank()) this else withText(current.text, now, zone)

/** What undoing an action on these todos writes back ([undone]); one [live] no longer finds was deleted since, and stays so. */
fun List<Todo>.undone(now: Long, live: (String) -> Todo?): List<Todo> =
    mapNotNull { before -> live(before.id)?.let { before.undone(it, now) } }

/** These todos as [live] has them now, without the ones it no longer finds, nor, unless [withBlank], ones with no text. */
fun List<Todo>.asNow(withBlank: Boolean, live: (String) -> Todo?): List<Todo> =
    mapNotNull { live(it.id) }.filter { withBlank || it.text.isNotBlank() }

/**
 * What undo brings back for this saved todo once its text was erased: the text it had when editing
 * began ([startText]), since each keystroke that erased it was saved; as saved when it had none.
 */
fun Todo.beforeErased(startText: String?): Todo = if (startText.isNullOrBlank()) this else copy(text = startText)

/**
 * This todo as editing it ends at [now], its text [startText] when editing began (null for one new
 * in this edit). Changed text stamps `modifiedAt` and drops a place set by a move, so the row takes
 * its new place once, as editing ends; a row that woke from a snooze leaves the snooze behind.
 * Saves made while typing change only the text ([withText]), so the row holds its place.
 */
fun Todo.editEnded(startText: String?, now: Long, zone: ZoneId = ZoneId.systemDefault()): Todo =
    if (startText == null || text == startText) {
        this
    } else {
        copy(modifiedAt = now, position = null, snoozeUntil = if (woke(now, zone)) null else snoozeUntil)
    }
