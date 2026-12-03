package cc.hafa.latr.util

import cc.hafa.latr.testing.Fixtures
import org.junit.Assert.assertEquals
import org.junit.Test

@Suppress("UNCHECKED_CAST")
class WebLinksFixturesTest {
    private val fixtures = Fixtures.load("web-link-fixtures.json")

    private fun cases(section: String) = fixtures[section] as List<Map<String, Any?>>

    @Test
    fun `findWebLinks matches the shared fixture`() {
        for (case in cases("find")) {
            val text = case["text"] as String
            val found = findWebLinks(text).map { mapOf("text" to text.substring(it.start, it.end), "href" to it.href) }
            assertEquals(case["name"] as String, case["links"], found)
        }
    }

    @Test
    fun `safeHref matches the shared fixture`() {
        for (case in cases("safe")) {
            assertEquals("${case["href"]}", case["expect"], safeHref(case["href"] as String))
        }
    }
}
