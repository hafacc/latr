package cc.hafa.latr.data

import org.junit.Assert.assertEquals
import org.junit.Test

class UndoTest {
    private val saved = Todo(id = "a", text = "M", modifiedAt = 1, pinned = true)

    @Test
    fun `an erased todo comes back with the text its edit began with`() {
        assertEquals(saved.copy(text = "Milk"), saved.beforeErased("Milk"))
    }

    @Test
    fun `a todo new in the edit comes back as saved`() {
        assertEquals(saved, saved.beforeErased(null))
        assertEquals(saved, saved.beforeErased(" "))
    }

    @Test
    fun `undo leaves out a todo deleted since`() {
        val gone = Todo(id = "b", text = "Bread")
        val done = saved.copy(state = TodoState.DONE, modifiedAt = 9)
        assertEquals(listOf(saved), listOf(saved, gone).undone(now = 10) { id -> done.takeIf { it.id == id } })
    }

    @Test
    fun `a todo saved blank can still be deleted, but not acted on otherwise`() {
        val blank = Todo(id = "b", text = "")
        val live = mapOf("a" to saved.copy(text = "Milk"), "b" to blank)
        val shown = listOf(saved, blank, Todo(id = "c", text = "Gone"))
        assertEquals(listOf(saved.copy(text = "Milk"), blank), shown.asNow(withBlank = true, live::get))
        assertEquals(listOf(saved.copy(text = "Milk")), shown.asNow(withBlank = false, live::get))
    }
}
