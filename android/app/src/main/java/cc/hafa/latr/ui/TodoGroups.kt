package cc.hafa.latr.ui

import cc.hafa.latr.data.Todo
import cc.hafa.latr.util.LocalDateTimeUtil
import cc.hafa.latr.util.Position
import cc.hafa.latr.util.Section
import cc.hafa.latr.util.TagEntry
import cc.hafa.latr.util.bundleByTag
import cc.hafa.latr.util.futureSection
import cc.hafa.latr.util.pastSection
import cc.hafa.latr.util.sectionize
import java.time.ZoneId

/** An entry of a group: a todo on its own row, or the Active todos sharing a tag folded into a bundle. */
sealed interface GroupEntry {
    /** Every todo of the entry, in list order. */
    val todos: List<Todo>

    /** One todo on its own row. */
    data class Single(
        /** the todo */
        val todo: Todo,
    ) : GroupEntry {
        override val todos: List<Todo> get() = listOf(todo)
    }

    /** Todos sharing a tag, folded into one row. */
    data class Bundle(
        /** the tag's key (see `Tags.key`) */
        val key: String,
        /** the tag as most of its todos spell it, without `#` */
        val name: String,
        /** its todos, in Active order */
        override val todos: List<Todo>,
    ) : GroupEntry
}

/** One headed run of rows; mirrors web's `utils/group.ts`. */
data class TodoGroup(
    /** key that identifies the heading */
    val key: String,
    /** heading text */
    val label: String,
    /** its rows and bundles, in order */
    val entries: List<GroupEntry>,
) {
    /** Every todo under the heading, bundles' todos in their place, in order. */
    val todos: List<Todo> get() = entries.flatMap { it.todos }

    /** The same group with each todo swapped for what [swap] gives (the live copy of a held one), its place kept. */
    fun withTodos(swap: (Todo) -> Todo): TodoGroup = copy(
        entries = entries.map { entry ->
            when (entry) {
                is GroupEntry.Single -> GroupEntry.Single(swap(entry.todo))
                is GroupEntry.Bundle -> entry.copy(todos = entry.todos.map(swap))
            }
        },
    )
}

private fun <Item> Section<Item>.toGroup(entries: List<GroupEntry>) = TodoGroup(key, title, entries)

private fun pastGroups(entries: List<GroupEntry>, keyOf: (Todo) -> String, nowMillis: Long, zone: ZoneId): List<TodoGroup> =
    sectionize(entries) { entry ->
        val first = entry.todos.firstOrNull()
        pastSection(first?.let { Position.keyTime(keyOf(it)) } ?: nowMillis, nowMillis, zone)
    }.map { it.toGroup(it.items) }

/**
 * Groups an already-sorted list, preserving its order.
 *
 * Active: Pinned on top, then the rest with todos sharing a tag folded into bundles (see
 * [bundleByTag]), each entry under the [pastSection] of its newest todo's Active key. Done:
 * [pastSection] of each row's own key. Snoozed: [futureSection] of each row's snooze time.
 */
fun groupForFilter(
    sorted: List<Todo>,
    filter: StatusFilter,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): List<TodoGroup> = when (filter) {
    StatusFilter.SNOOZED -> {
        val snoozed = sorted.mapNotNull { todo -> todo.snoozeUntil?.let { todo to LocalDateTimeUtil.toEpochMillis(it, zone) } }
        sectionize(snoozed) { (_, wakes) -> futureSection(wakes, nowMillis, zone) }
            .map { section -> section.toGroup(section.items.map { (todo, _) -> GroupEntry.Single(todo) }) }
    }
    StatusFilter.ACTIVE -> {
        val (pinned, rest) = sorted.partition { it.pinned }
        val pinnedGroup = if (pinned.isEmpty()) emptyList() else listOf(TodoGroup("pinned", "Pinned", pinned.map { GroupEntry.Single(it) }))
        val entries = bundleByTag(rest, { it.text }).map { entry ->
            when (entry) {
                is TagEntry.Single -> GroupEntry.Single(entry.item)
                is TagEntry.Bundle -> GroupEntry.Bundle(entry.key, entry.name, entry.items)
            }
        }
        pinnedGroup + pastGroups(entries, { it.activeKey(zone) }, nowMillis, zone)
    }
    StatusFilter.DONE -> pastGroups(sorted.map { GroupEntry.Single(it) }, { it.ownKey() }, nowMillis, zone)
}
