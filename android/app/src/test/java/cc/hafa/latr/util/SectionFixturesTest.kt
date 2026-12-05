package cc.hafa.latr.util

import cc.hafa.latr.testing.Fixtures
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class SectionFixturesTest {
    private val zone = ZoneId.of("America/New_York")
    private val fixtures = Fixtures.load("section-fixtures.json")

    @Suppress("UNCHECKED_CAST")
    private fun cases(kind: String) = fixtures[kind] as List<Map<String, Any?>>

    private fun epoch(local: Any?) = LocalDateTimeUtil.toEpochMillis(local as String, zone)

    private fun check(kind: String, section: (Long, Long, ZoneId) -> SectionHead) {
        for (case in cases(kind)) {
            val name = case["name"] ?: "${case["date"]} from ${case["now"]}"
            assertEquals(
                "$kind: $name",
                SectionHead(case["key"] as String, case["title"] as String),
                section(epoch(case["date"]), epoch(case["now"]), zone),
            )
        }
    }

    @Test
    fun `past sections match the shared fixture`() = check("past", ::pastSection)

    @Test
    fun `future sections match the shared fixture`() = check("future", ::futureSection)
}
