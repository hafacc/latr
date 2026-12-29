package cc.hafa.latr.ui

import cc.hafa.latr.data.Todo
import cc.hafa.latr.data.TodoState
import cc.hafa.latr.testing.Fixtures
import cc.hafa.latr.util.LocalDateTimeUtil
import cc.hafa.latr.util.Tags
import cc.hafa.latr.util.bundleLine
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class BundleFixturesTest {
    private val zone = ZoneId.of("America/New_York")
    private val fixtures = Fixtures.load("bundle-fixtures.json")

    @Suppress("UNCHECKED_CAST")
    private fun cases(kind: String) = fixtures[kind] as List<Map<String, Any?>>

    private fun epoch(local: Any?) = LocalDateTimeUtil.toEpochMillis(local as String, zone)

    private fun todo(fields: Map<*, *>) = Todo(
        id = fields["id"] as String,
        text = fields["text"] as String,
        modifiedAt = epoch(fields["modified"]),
        state = if (fields["done"] == true) TodoState.DONE else TodoState.ACTIVE,
        pinned = fields["pinned"] == true,
        snoozeUntil = fields["snoozeUntil"] as String?,
    )

    private fun shown(groups: List<TodoGroup>) = groups.map { group ->
        mapOf(
            "key" to group.key,
            "title" to group.label,
            "entries" to group.entries.map { entry ->
                when (entry) {
                    is GroupEntry.Single -> entry.todo.id
                    is GroupEntry.Bundle -> "${entry.key}=${entry.name}[${entry.todos.joinToString(",") { it.id }}]"
                }
            },
        )
    }

    @Test
    fun `groups match the shared fixture`() {
        val now = epoch(fixtures["now"])
        for (case in cases("groups")) {
            val todos = (case["todos"] as List<*>).map { todo(it as Map<*, *>) }
            // Android has no All list; web's cases for it are skipped.
            val filter = StatusFilter.entries.firstOrNull { it.name == case["filter"] } ?: continue
            assertEquals("${case["name"]}", case["sections"], shown(groupForFilter(todos, filter, now, zone)))
        }
    }

    @Test
    fun `tag keys match the shared fixture`() {
        for (case in cases("keys")) {
            assertEquals("${case["name"]}", case["key"], Tags.key(case["in"] as String))
        }
    }

    @Test
    fun `bundle lines match the shared fixture`() {
        for (case in cases("line")) {
            @Suppress("UNCHECKED_CAST")
            assertEquals("${case["name"]}", case["expect"], bundleLine(case["texts"] as List<String>))
        }
    }
}
