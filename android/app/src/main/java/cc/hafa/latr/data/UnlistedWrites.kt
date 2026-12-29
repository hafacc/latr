package cc.hafa.latr.data

/**
 * Todos as last written here, until the store lists them so: an action right after a write builds
 * on it, not on the older copy still listed. One not listed within [waitMillis] is dropped.
 */
class UnlistedWrites(private val waitMillis: Long) {
    private data class Write(val todo: Todo, val at: Long)

    private val writes = mutableMapOf<String, Write>()

    /** Note [todos] as written at [now]. */
    fun wrote(todos: List<Todo>, now: Long) {
        for (todo in todos) writes[todo.id] = Write(todo, now)
    }

    /** Drop the writes the store lists now, in [stored], and those waited for too long. */
    fun listed(stored: List<Todo>, now: Long) {
        if (writes.isEmpty()) return
        val storedById = stored.filter { it.id in writes }.associateBy { it.id }
        writes.entries.removeAll { (id, write) -> now - write.at > waitMillis || storedById[id]?.sameContent(write.todo) == true }
    }

    /** The newer of [stored] and what was written over it since. */
    fun latest(stored: Todo, now: Long): Todo =
        writes[stored.id]?.takeIf { now - it.at <= waitMillis }?.todo ?: stored

    private fun Todo.sameContent(other: Todo): Boolean = copy(serverModifiedAt = null) == other.copy(serverModifiedAt = null)
}
