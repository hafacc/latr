package cc.hafa.latr.data

import cc.hafa.latr.testing.Fixtures
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

@Suppress("UNCHECKED_CAST")
class TypingFixturesTest {
    private val fixtures = Fixtures.load("todo-typing-fixtures.json")
    private val zone = ZoneId.of(fixtures["zone"] as String)
    private val base = fixtures["base"] as Map<String, Any?>

    private fun cases(section: String) = fixtures[section] as List<Map<String, Any?>>

    private fun todo(fields: Any?): Todo {
        val data = base + (fields as Map<String, Any?>)
        return Todo.fromMap(data["id"] as String, data)
    }

    private fun now(case: Map<String, Any?>): Long = (case["now"] as Number).toLong()

    @Test
    fun `undone matches the shared fixture`() {
        for (case in cases("undo")) {
            val current = case["current"]?.let(::todo)
            assertEquals(case["name"] as String, todo(case["out"]), todo(case["before"]).undone(current, now(case), zone))
        }
    }

    @Test
    fun `editEnded matches the shared fixture`() {
        for (case in cases("ended")) {
            val ended = todo(case["todo"]).editEnded(case["startText"] as String?, now(case), zone)
            assertEquals(case["name"] as String, todo(case["out"]), ended)
        }
    }
}
