package cc.hafa.latr.util

// Well above any list of todos, so one pass over the list can't push out what the next one needs.
private const val MEMO_SIZE = 20_000
private const val MEMO_LOAD = 0.75f

/** Remembers what [compute] gives for a text, for the [size] texts used last; safe on any thread. */
class TextMemo<Value : Any>(private val size: Int = MEMO_SIZE, private val compute: (String) -> Value) {
    private val known = object : LinkedHashMap<String, Value>(16, MEMO_LOAD, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Value>): Boolean = this.size > this@TextMemo.size
    }

    /** What [compute] gives for [text]. */
    operator fun get(text: String): Value =
        synchronized(known) { known[text] } ?: compute(text).also { value -> synchronized(known) { known[text] = value } }
}
