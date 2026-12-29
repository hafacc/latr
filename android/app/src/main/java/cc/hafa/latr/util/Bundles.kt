package cc.hafa.latr.util

// Folding the Active list's todos that share a #tag into one bundle, ported from inbox's label
// bundles (android/core mail/LabelGroups.kt, Bundles.kt). Web utils/bundles.ts is the same; both
// run testdata/bundle-fixtures.json.

/** Fewest items sharing a tag before they fold into one bundle. */
const val MIN_BUNDLE_SIZE = 2

/** How many todo texts a closed bundle's line names. */
const val BUNDLE_LINE_ITEMS = 3

/** A list entry: one item on its own row, or the items sharing a tag folded into a bundle. */
sealed interface TagEntry<out Item> {
    /** One item on its own row. */
    data class Single<Item>(
        /** the item */
        val item: Item,
    ) : TagEntry<Item>

    /** Items sharing a tag, folded into one row. */
    data class Bundle<Item>(
        /** the tag's key (see [Tags.key]) */
        val key: String,
        /** the tag as most of its items spell it, without `#` */
        val name: String,
        /** its items, in list order */
        val items: List<Item>,
    ) : TagEntry<Item>
}

/**
 * Folds items, in list order (newest first), into tag bundles.
 *
 * Each item's tags count by [Tags.key]. A tag on at least [minSize] items becomes one bundle,
 * placed where its first item was. An item with several such tags joins the tag on the most items
 * (ties: the lower key, by code unit). A tag left with fewer than [minSize] items after that gives
 * them back as single rows, and the choice is redone without it. A bundle's name is the spelling
 * most of its items use (ties: the first item's).
 */
fun <Item> bundleByTag(
    items: List<Item>,
    textOf: (Item) -> String,
    minSize: Int = MIN_BUNDLE_SIZE,
): List<TagEntry<Item>> {
    val spellings = items.map { Tags.spellings(textOf(it)) }
    var candidates = spellings.flatMap { it.keys }.toSet()
    var assignment: List<String?>
    while (true) {
        val counts = mutableMapOf<String, Int>()
        for (tags in spellings) {
            for (key in tags.keys) {
                if (key in candidates) counts[key] = (counts[key] ?: 0) + 1
            }
        }
        val eligible = counts.filter { (_, count) -> count >= minSize }.keys
        val sizes = mutableMapOf<String, Int>()
        assignment = spellings.map { tags ->
            var best: String? = null
            for (key in tags.keys) {
                if (key !in eligible) continue
                val current = best
                if (current == null || ranksAbove(key, current, counts)) best = key
            }
            best?.let { sizes[it] = (sizes[it] ?: 0) + 1 }
            best
        }
        val tooSmall = sizes.filter { (_, size) -> size < minSize }.keys
        if (tooSmall.isEmpty()) break
        candidates = eligible - tooSmall
    }

    val out = mutableListOf<TagEntry<Item>>()
    val members = mutableMapOf<String, MutableList<Item>>()
    val names = mutableMapOf<String, MutableList<String>>()
    val positions = mutableMapOf<String, Int>()
    items.forEachIndexed { index, item ->
        val key = assignment[index]
        if (key == null) {
            out += TagEntry.Single(item)
        } else {
            members.getOrPut(key) {
                positions[key] = out.size
                out += TagEntry.Bundle(key, "", emptyList())
                mutableListOf()
            } += item
            names.getOrPut(key) { mutableListOf() } += spellings[index][key] ?: key
        }
    }
    for ((key, position) in positions) {
        out[position] = TagEntry.Bundle(key, commonest(names.getValue(key)), members.getValue(key).toList())
    }
    return out
}

private fun ranksAbove(key: String, other: String, counts: Map<String, Int>): Boolean {
    val count = counts.getValue(key)
    val otherCount = counts.getValue(other)
    return if (count != otherCount) count > otherCount else key < other
}

// The most frequent of [names], the first of those tied.
private fun commonest(names: List<String>): String {
    val counts = LinkedHashMap<String, Int>()
    for (name in names) counts[name] = (counts[name] ?: 0) + 1
    var best = names.first()
    for ((name, count) in counts) {
        if (count > counts.getValue(best)) best = name
    }
    return best
}

/**
 * A closed bundle's line: [texts] (its todos' texts, in the bundle's order) with style markers
 * removed and trimmed, blank and repeated ones left out, the first [BUNDLE_LINE_ITEMS] joined by
 * " · ".
 */
fun bundleLine(texts: List<String>): String =
    texts.map { InlineStyle.plain(it).trim() }.filter { it.isNotEmpty() }.distinct().take(BUNDLE_LINE_ITEMS).joinToString(" · ")
