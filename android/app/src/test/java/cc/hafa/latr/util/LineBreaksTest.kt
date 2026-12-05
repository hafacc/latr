package cc.hafa.latr.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LineBreaksTest {
    private fun isEnter(old: String, new: String, start: Int, end: Int = start) = isEnterAsText(old, start, end, new)

    @Test
    fun `typing in a multi-line todo is an edit`() {
        assertFalse(isEnter("milk\neggs", "milk\neggs!", start = 9))
        assertFalse(isEnter("milk\neggs", "milks\neggs", start = 4))
        assertFalse(isEnter("milk\neggs", "milk\n eggs", start = 5))
    }

    @Test
    fun `correcting a word before a line break is an edit`() {
        assertFalse(isEnter("mlik\neggs", "milk\neggs", start = 4))
    }

    @Test
    fun `pasting several lines is an edit`() {
        assertFalse(isEnter("", "milk\neggs", start = 0))
        assertFalse(isEnter("buy ", "buy milk\n", start = 4))
        assertFalse(isEnter("milk\neggs", "milk\n\n\neggs", start = 4))
    }

    @Test
    fun `pasting several lines over the same words is an edit`() {
        assertFalse(isEnter("milk eggs", "milk\neggs", start = 0, end = 9))
    }

    @Test
    fun `a lone typed line break is Enter`() {
        assertTrue(isEnter("", "\n", start = 0))
        assertTrue(isEnter("milk", "milk\n", start = 4))
        assertTrue(isEnter("milk", "mi\nlk", start = 2))
        assertTrue(isEnter("milk\neggs", "milk\n\neggs", start = 4))
        assertTrue(isEnter("milk\neggs", "milk\n\neggs", start = 5))
    }

    @Test
    fun `a line break typed with a correction is Enter`() {
        assertTrue(isEnter("mlik", "milk\n", start = 4))
    }

    @Test
    fun `replacing a selection with a line break is Enter`() {
        assertTrue(isEnter("milk eggs", "milk\neggs", start = 4, end = 5))
        assertTrue(isEnter("milk eggs", "\n", start = 9, end = 0))
    }

    @Test
    fun `deleting is an edit`() {
        assertFalse(isEnter("milk\neggs", "milkeggs", start = 5))
        assertFalse(isEnter("milk\neggs", "milkeggs", start = 4, end = 5))
        assertFalse(isEnter("milk\n\neggs", "milk\neggs", start = 6))
        assertFalse(isEnter("milk\neggs", "milk\negg", start = 9))
        assertFalse(isEnter("milk\neggs", "", start = 0, end = 9))
    }

    @Test
    fun `moving the caret is an edit`() {
        assertFalse(isEnter("milk\n", "milk\n", start = 5))
        assertFalse(isEnter("milk\n", "milk\n", start = 0))
    }
}
