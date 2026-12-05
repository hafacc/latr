package cc.hafa.latr.ui

import cc.hafa.latr.data.Todo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ListItemsTest {
    private fun todo(id: String, pinned: Boolean = false) = Todo(id = id, text = id, pinned = pinned)

    private val bundle = GroupEntry.Bundle("work", "work", (1..7).map { todo("w$it") })
    private val groups = listOf(
        TodoGroup("pinned", "Pinned", listOf(GroupEntry.Single(todo("p", pinned = true)))),
        TodoGroup("today", "Today", listOf(GroupEntry.Single(todo("a")), bundle, GroupEntry.Single(todo("b")))),
    )

    @Test
    fun `closed bundles sit in their card with headings`() {
        val items = listItems(groups, openBundle = null, showAll = false, doneAll = true)
        assertEquals(
            listOf("head:pinned", "p", "head:today", "a", "bundle:work", "b"),
            items.map { it.key },
        )
        val pinnedHead = items[0] as ListItem.Heading
        val todayHead = items[2] as ListItem.Heading
        assertEquals(emptyList<Todo>(), pinnedHead.doneAll)
        assertEquals(9, todayHead.doneAll.size)
        val a = items[3] as ListItem.Row
        val b = items[5] as ListItem.Row
        assertEquals(true to false, a.first to a.last)
        assertEquals(false to true, b.first to b.last)
    }

    @Test
    fun `an open bundle is lifted out with its first five, Show more, footer and stop`() {
        val items = listItems(groups, openBundle = "work", showAll = false, headed = false)
        assertEquals(
            listOf("p", "a", "bundle:work", "w1", "w2", "w3", "w4", "w5", "bundle-more:work", "bundle-end:work", "bundle-stop:work", "b"),
            items.map { it.key },
        )
        val a = items[1] as ListItem.Row
        val b = items.last() as ListItem.Row
        assertEquals(true to true, a.first to a.last)
        assertEquals(true to true, b.first to b.last)
        assertEquals(2, (items[8] as ListItem.More).hidden)
        assertEquals(7, (items[9] as ListItem.End).todos.size)
    }

    @Test
    fun `show all lists every todo of the open bundle`() {
        val keys = listItems(groups, openBundle = "work", showAll = true, headed = false).map { it.key }
        assertEquals(7, keys.count { it.startsWith("w") })
        assertEquals(false, keys.any { it.startsWith("bundle-more") })
    }

    @Test
    fun `the open bundle and a todo's bundle are found`() {
        assertEquals(bundle, openBundleIn(groups, "work"))
        assertNull(openBundleIn(groups, "home"))
        assertEquals(bundle, bundleHolding(groups, "w6"))
        assertNull(bundleHolding(groups, "a"))
    }

    @Test
    fun `withTodos swaps todos in place`() {
        val swapped = groups[1].withTodos { it.copy(text = it.text.uppercase()) }
        assertEquals(listOf("A", "W1", "W2", "W3", "W4", "W5", "W6", "W7", "B"), swapped.todos.map { it.text })
        assertEquals(listOf("a", "w1", "w2", "w3", "w4", "w5", "w6", "w7", "b"), swapped.todos.map { it.id })
    }
}
