package cc.hafa.latr.data

import cc.hafa.latr.util.SetStat
import cc.hafa.latr.util.SnoozeStatsSnapshot
import org.junit.Assert.assertEquals
import org.junit.Test

class AccountCopyTest {
    private val counts = SnoozeStatsSnapshot(sets = mapOf("D0@0900" to SetStat(2.0, 0L)))
    private val milk = Todo(id = "a", text = "Milk")
    private val bread = Todo(id = "b", text = "Bread")

    @Test
    fun `a first try keeps the live todos and the counts`() {
        val copy = accountCopy(null, "me", listOf(milk, bread.copy(deleted = true)), counts)
        assertEquals(AccountCopy("me", listOf(milk), counts), copy)
    }

    @Test
    fun `a retry on an account already emptied keeps the first try's copy`() {
        val first = accountCopy(null, "me", listOf(milk, bread), counts)
        assertEquals(first, accountCopy(first, "me", emptyList(), SnoozeStatsSnapshot()))
    }

    @Test
    fun `a retry takes edits and deletes made since the first try`() {
        val first = accountCopy(null, "me", listOf(milk, bread), counts)
        val edited = milk.copy(text = "Oat milk")
        val copy = accountCopy(first, "me", listOf(edited, bread.copy(deleted = true)), counts)
        assertEquals(listOf(edited), copy.todos)
    }

    @Test
    fun `another account's copy is never used`() {
        val first = accountCopy(null, "me", listOf(milk), counts)
        assertEquals(AccountCopy("you", emptyList(), SnoozeStatsSnapshot()), accountCopy(first, "you", emptyList(), SnoozeStatsSnapshot()))
    }
}
