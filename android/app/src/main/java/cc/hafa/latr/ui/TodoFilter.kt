package cc.hafa.latr.ui

import cc.hafa.latr.data.Todo
import cc.hafa.latr.data.TodoState
import cc.hafa.latr.util.InlineStyle
import cc.hafa.latr.util.LocalDateTimeUtil
import cc.hafa.latr.util.Position
import cc.hafa.latr.util.Tags
import cc.hafa.latr.util.TextMemo
import java.time.ZoneId

/** The lists: search covers every todo, so there is no list of them all. */
enum class StatusFilter { ACTIVE, SNOOZED, DONE }

/** The lists in the bottom bar's order, as inbox's Inbox, Snoozed, Done. */
val TAB_ORDER = listOf(
    StatusFilter.ACTIVE,
    StatusFilter.SNOOZED,
    StatusFilter.DONE,
)

/** The page of [TAB_ORDER] the app opens on: Active. */
const val DEFAULT_TAB = 0

/** Snoozed-ness is derived, not stored: a live todo whose snooze time is still ahead. */
fun Todo.isSnoozed(nowMillis: Long): Boolean =
    state != TodoState.DONE &&
        snoozeUntil?.let { LocalDateTimeUtil.toEpochMillis(it) > nowMillis } == true

/** A row's own place: where a move put it, else its modify time. */
fun Todo.ownKey(): String = position ?: (Position.timeKey(modifiedAt) + Position.idKey(id))

/** A row's place in Active: an unsnoozed row sits at its unsnooze time. */
fun Todo.activeKey(zone: ZoneId = ZoneId.systemDefault()): String =
    snoozeUntil?.let { Position.timeKey(LocalDateTimeUtil.toEpochMillis(it, zone)) + ownKey() } ?: ownKey()

/** The key a filter's list orders by, newest first (Snoozed orders by snooze time before it); null is every todo, as search lists them. */
fun Todo.listKey(filter: StatusFilter?, zone: ZoneId = ZoneId.systemDefault()): String =
    if (filter == StatusFilter.ACTIVE) activeKey(zone) else ownKey()

/**
 * Keeps the todo being edited where it was in the list until it loses focus.
 *
 * [place] swaps the focused todo for a held copy: a text change keeps the held text and place, any
 * other change (a pin, say) is taken, text aside. Show the live todos in the order it gives.
 */
class HeldPlace {
    private var held: Todo? = null
    private var previous: Todo? = null

    /** The list to order by, with the focused todo at its held place. */
    fun place(todos: List<Todo>, focusId: String?): List<Todo> {
        val live = focusId?.let { id -> todos.firstOrNull { it.id == id } }
        val lastHeld = held
        val lastSeen = previous
        held = when {
            live == null -> null
            lastHeld == null || lastSeen == null || lastHeld.id != live.id -> live
            live == lastSeen -> lastHeld
            live.text != lastSeen.text -> live.copy(
                text = lastHeld.text,
                snoozeUntil = lastHeld.snoozeUntil,
                position = lastHeld.position,
                modifiedAt = lastHeld.modifiedAt,
            )
            else -> live.copy(text = lastHeld.text)
        }
        previous = live
        val heldTodo = held ?: return todos
        return todos.map { if (it.id == heldTodo.id) heldTodo else it }
    }
}

// A todo's text as search matches it: no style markers, in lower case.
private val searchTexts = TextMemo { InlineStyle.plain(it).lowercase() }

/** Work out ahead, off the main thread, what sorting, grouping and searching [todos] reads from each. */
fun prepareLists(todos: List<Todo>) {
    for (todo in todos) {
        Tags.prepare(todo.text)
        searchTexts[todo.text]
        todo.activeKey()
    }
}

/**
 * Pure filter+sort+search; ACTIVE floats pinned, SNOOZED goes by snooze time, then every list by
 * [listKey] newest first; a null [filter] keeps every todo, as search does. A query re-ranks by
 * word-boundary prefix matches.
 */
fun List<Todo>.filterAndSort(
    filter: StatusFilter?,
    searchQuery: String,
    nowMillis: Long,
): List<Todo> =
    filter { todo ->
        when (filter) {
            null -> true
            StatusFilter.ACTIVE ->
                todo.state != TodoState.DONE && !todo.isSnoozed(nowMillis)

            StatusFilter.SNOOZED -> todo.isSnoozed(nowMillis)
            StatusFilter.DONE -> todo.state == TodoState.DONE
        }
    }
    .map { it to it.listKey(filter) }
    .sortedWith(
        // Pinned floats to the top of ACTIVE only.
        compareByDescending<Pair<Todo, String>> { (todo, _) -> filter == StatusFilter.ACTIVE && todo.pinned }
            .thenBy { (todo, _) ->
                if (filter == StatusFilter.SNOOZED) {
                    todo.snoozeUntil?.let { LocalDateTimeUtil.toEpochMillis(it) } ?: Long.MAX_VALUE
                } else {
                    0L
                }
            }
            .thenByDescending { (_, key) -> key }
            // Final tie-break: id keeps equal rows from flip-flopping.
            .thenBy { (todo, _) -> todo.id }
    )
    .map { (todo, _) -> todo }
    .let { sorted ->
        if (searchQuery.isBlank()) {
            sorted
        } else {
            val searchPatterns =
                searchQuery.split("\\s+".toRegex())
                    .filter { it.isNotBlank() }
                    // `\b` only sits before a word char, so a word like `#work` anchors on "no word char before".
                    .map { word ->
                        val anchor = if (word.first().isLetterOrDigit() || word.first() == '_') "\\b" else "(?<!\\w)"
                        "$anchor${Regex.escape(word.lowercase())}".toRegex()
                    }
            sorted
                .map { todo ->
                    val todoTextLower = searchTexts[todo.text]
                    val matchCount = searchPatterns.count { pattern ->
                        pattern.containsMatchIn(todoTextLower)
                    }
                    todo to matchCount
                }
                .filter { (_, matchCount) -> matchCount > 0 }
                .sortedByDescending { (_, matchCount) -> matchCount }
                .map { (todo, _) -> todo }
        }
    }
