package cc.hafa.latr.util

import cc.hafa.latr.testing.Fixtures
import org.junit.Assert.assertEquals
import org.junit.Test

class SwipeFixturesTest {
    private val fixtures = Fixtures.load("swipe-fixtures.json")

    @Suppress("UNCHECKED_CAST")
    private fun cases(kind: String) = fixtures[kind] as List<Map<String, Any?>>

    private fun Any?.float() = (this as Number).toFloat()

    private fun side(name: Any?): SwipeSide? = (name as String?)?.let { SwipeSide.valueOf(it.uppercase()) }

    @Test
    fun `todo swipes match the shared fixture`() {
        for (case in cases("todos")) {
            val row = case["row"] as Map<*, *>
            val expect = case["expect"] as Map<*, *>
            for (side in SwipeSide.entries) {
                val action = todoSwipeAction(side, row["done"] as Boolean, row["snoozed"] as Boolean)
                assertEquals("${case["name"]} $side", expect[side.name.lowercase()], action.name.lowercase())
            }
        }
    }

    @Test
    fun `commit matches the shared fixture`() {
        for (case in cases("commit")) {
            assertEquals(
                "${case["name"]}",
                side(case["expect"]),
                committedSide(case["dx"].float(), case["width"].float(), case["velocity"].float()),
            )
        }
    }

    @Test
    fun `progress matches the shared fixture`() {
        for (case in cases("progress")) {
            assertEquals("${case["name"]}", case["expect"].float(), swipeProgress(case["dx"].float(), case["width"].float()), 1e-6f)
        }
    }

    @Test
    fun `bundle swipes match the shared fixture`() {
        for (case in cases("bundles")) {
            val expect = case["expect"] as Map<*, *>
            val labels = case["labels"] as Map<*, *>
            for (side in SwipeSide.entries) {
                val action = bundleSwipeAction(side, case["open"] as Boolean)
                assertEquals("${case["name"]} $side", expect[side.name.lowercase()], action?.name?.lowercase())
            }
            for (action in BundleSwipeAction.entries) {
                assertEquals("${case["name"]} $action", labels[action.name.lowercase()], bundleSwipeLabel(action, case["todos"] as String))
            }
        }
    }
}
