package cc.hafa.latr.util

import org.junit.Assert.assertEquals
import org.junit.Test

class TextMemoTest {
    @Test
    fun `computes each text once and drops the one used longest ago`() {
        val computed = mutableListOf<String>()
        val memo = TextMemo(size = 2) { text ->
            computed += text
            text.length
        }
        assertEquals(1, memo["a"])
        assertEquals(2, memo["bb"])
        assertEquals(1, memo["a"])
        assertEquals(3, memo["ccc"])
        assertEquals(listOf("a", "bb", "ccc"), computed)
        memo["a"]
        assertEquals(listOf("a", "bb", "ccc"), computed)
        memo["bb"]
        assertEquals(listOf("a", "bb", "ccc", "bb"), computed)
    }
}
