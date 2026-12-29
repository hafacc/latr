package cc.hafa.latr.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CornerTest {
    @Test
    fun `a drag down past the threshold lifts the button`() {
        assertFalse(cornerDragStarts(100f, 100f + CORNER_DRAG_DOWN))
        assertTrue(cornerDragStarts(100f, 101f + CORNER_DRAG_DOWN))
        assertFalse(cornerDragStarts(100f, 0f))
    }

    @Test
    fun `the nearer corner is taken, the middle going right`() {
        assertEquals(CornerSide.LEFT, cornerSide(10f, 400f))
        assertEquals(CornerSide.RIGHT, cornerSide(200f, 400f))
        assertEquals(CornerSide.RIGHT, cornerSide(390f, 400f))
    }
}
