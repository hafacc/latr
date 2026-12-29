package cc.hafa.latr.data

import org.junit.Assert.assertEquals
import org.junit.Test

class UnlistedWritesTest {
    private val stored = Todo(id = "a", text = "Milk", modifiedAt = 1)
    private val edited = stored.copy(text = "Oat milk", modifiedAt = 5)

    @Test
    fun `a write stands in for the listed copy until it is listed`() {
        val writes = UnlistedWrites(waitMillis = 100)
        assertEquals(stored, writes.latest(stored, 10))
        writes.wrote(listOf(edited), 10)
        writes.listed(listOf(stored), 11)
        assertEquals(edited, writes.latest(stored, 12))
        writes.listed(listOf(edited), 13)
        val elsewhere = edited.copy(text = "Soy milk")
        assertEquals(elsewhere, writes.latest(elsewhere, 14))
    }

    @Test
    fun `a write never listed is dropped after the wait`() {
        val writes = UnlistedWrites(waitMillis = 100)
        writes.wrote(listOf(edited), 10)
        assertEquals(edited, writes.latest(stored, 110))
        assertEquals(stored, writes.latest(stored, 111))
    }
}
