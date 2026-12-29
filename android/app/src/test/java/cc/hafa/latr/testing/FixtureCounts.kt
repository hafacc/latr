package cc.hafa.latr.testing

import cc.hafa.latr.data.SnoozeStatsStore
import cc.hafa.latr.data.SnoozeStatsWire
import cc.hafa.latr.util.SetStat
import cc.hafa.latr.util.SnoozeStatsSnapshot
import cc.hafa.latr.util.SnoozeSuggestions
import java.time.ZoneId

/** Reads and writes the fixtures' `{v, sets, tod, lastCustom, picks}` counts, with `{c, t}` entries; web saves its signed-out counts in this form. */
object FixtureCounts {

    /** Parses fixture counts, dropping anything malformed and upgrading the sets of counts without a current `v`. */
    fun read(raw: Map<*, *>?, zone: ZoneId = ZoneId.systemDefault()): SnoozeStatsSnapshot {
        if (raw == null) return SnoozeStatsSnapshot()
        val parsed = counters(raw["sets"]) { SnoozeSuggestions.isValidSetId(it) }
        val current = ((raw["v"] as? Number)?.toDouble() ?: 0.0) >= SnoozeStatsStore.SETS_VERSION
        val sets = if (current) parsed else SnoozeSuggestions.upgradeLegacySets(parsed, zone)
        val tod = counters(raw["tod"]) { SnoozeSuggestions.SLOT_RE.matches(it) }
        val rest = SnoozeStatsWire.sharedFromWire(mapOf("lastCustom" to raw["lastCustom"], "picks" to raw["picks"]))
        return SnoozeStatsSnapshot(sets, tod, rest.lastCustom, rest.picks)
    }

    /** The fixture form of [snapshot]. */
    fun write(snapshot: SnoozeStatsSnapshot): Map<String, Any?> = mapOf(
        "v" to SnoozeStatsStore.SETS_VERSION,
        "sets" to snapshot.sets.mapValues { (_, stat) -> entry(stat) },
        "tod" to snapshot.tod.mapValues { (_, stat) -> entry(stat) },
        "lastCustom" to snapshot.lastCustom?.let { mapOf("target" to it.target, "at" to it.at) },
        "picks" to snapshot.picks,
    )

    private fun entry(stat: SetStat): Map<String, Any> = mapOf("c" to stat.c, "t" to stat.t)

    private fun counters(raw: Any?, validKey: (String) -> Boolean): Map<String, SetStat> =
        (raw as? Map<*, *>)?.entries?.mapNotNull { (key, value) ->
            val id = key as? String ?: return@mapNotNull null
            if (!validKey(id)) return@mapNotNull null
            val fields = value as? Map<*, *> ?: return@mapNotNull null
            val count = finite(fields["c"]) ?: return@mapNotNull null
            val time = finite(fields["t"]) ?: return@mapNotNull null
            id to SetStat(count, time.toLong())
        }?.toMap() ?: emptyMap()

    private fun finite(raw: Any?): Double? = (raw as? Number)?.toDouble()?.takeIf { it.isFinite() }
}
