package cc.hafa.latr.testing

import cc.hafa.latr.util.LastCustom
import cc.hafa.latr.util.SetStat
import cc.hafa.latr.util.SnoozeStatsSnapshot
import org.json.JSONArray
import org.json.JSONObject

/** Cross-platform fixtures in `testdata/`, shared with web's specs. */
object Fixtures {
    fun load(name: String): Map<String, Any?> {
        val text = requireNotNull(javaClass.classLoader?.getResourceAsStream(name)) {
            "testdata/$name missing from test resources"
        }.bufferedReader().use { it.readText() }
        @Suppress("UNCHECKED_CAST")
        return plain(JSONObject(text)) as Map<String, Any?>
    }

    val snooze: Map<String, Any?> by lazy { load("snooze-fixtures.json") }

    private fun plain(value: Any?): Any? = when (value) {
        is JSONObject -> value.keys().asSequence().associateWith { plain(value.get(it)) }
        is JSONArray -> (0 until value.length()).map { plain(value.get(it)) }
        JSONObject.NULL -> null
        else -> value
    }

    @Suppress("UNCHECKED_CAST")
    fun cases(section: String): List<Map<String, Any?>> = snooze[section] as List<Map<String, Any?>>

    /** A fixture's snooze partition: its sets, tod and lastCustom as saved, missing ones empty. */
    fun partition(raw: Any?): SnoozeStatsSnapshot {
        val fields = raw as Map<*, *>
        val custom = fields["lastCustom"] as Map<*, *>?
        return SnoozeStatsSnapshot(
            sets = counters(fields["sets"]),
            tod = counters(fields["tod"]),
            lastCustom = custom?.let { LastCustom((it["target"] as Number).toLong(), (it["at"] as Number).toLong()) },
        )
    }

    private fun counters(raw: Any?): Map<String, SetStat> =
        (raw as Map<*, *>? ?: emptyMap<String, Any?>()).entries.associate { (id, value) ->
            val entry = value as Map<*, *>
            id as String to SetStat((entry["c"] as Number).toDouble(), (entry["t"] as Number).toLong())
        }
}
