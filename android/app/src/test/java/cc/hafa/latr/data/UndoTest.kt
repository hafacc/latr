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
}
