package cc.hafa.latr.ui

import cc.hafa.latr.data.Todo

/** How many of an open bundle's todos show until Show more is pressed, as in inbox. */
const val BUNDLE_PREVIEW = 5

/** The heading key of Active's pinned todos, which has no Done all. */
const val PINNED_GROUP = "pinned"

/** One item of a list as it is drawn, in the section cards inbox draws (its ThreadList's row items). */
sealed interface ListItem {
    /** The item's key in the list. */
    val key: String

    /** A section's heading. */
    data class Heading(
        /** the heading's text */
        val title: String,
        /** how many todos the section holds */
        val count: Int,
        /** the todos its Done all marks done, empty when it has none */
        val doneAll: List<Todo>,
        /** the group's key */
        val group: String,
    ) : ListItem {
        override val key: String get() = "head:$group"
    }

    /** A todo's row; [first] and [last] say where it sits in its card, [raised] that it is in the open bundle. */
    data class Row(
        /** the todo */
        val todo: Todo,
        /** whether it starts a piece of its card */
        val first: Boolean,
        /** whether it ends a piece of its card */
        val last: Boolean,
        /** whether it is part of the open bundle */
        val raised: Boolean,
    ) : ListItem {
        override val key: String get() = todo.id
    }

    /** A bundle's row, closed, or the open bundle's header. */
    data class Bundle(
        /** the bundle */
        val bundle: GroupEntry.Bundle,
        /** whether it is open */
        val open: Boolean,
        /** whether it starts a piece of its card */
        val first: Boolean,
        /** whether it ends a piece of its card */
        val last: Boolean,
    ) : ListItem {
        override val key: String get() = bundleKey(bundle.key)
    }

    /** "Show N more" under the open bundle's first [BUNDLE_PREVIEW] todos. */
    data class More(
        /** the bundle's tag key */
        val tag: String,
        /** how many of its todos aren't shown */
        val hidden: Int,
    ) : ListItem {
        override val key: String get() = "bundle-more:$tag"
    }

    /** The open bundle's footer, with its Done all. */
    data class End(
        /** the bundle's tag key */
        val tag: String,
        /** every todo in it, shown or not */
        val todos: List<Todo>,
    ) : ListItem {
        override val key: String get() = "bundle-end:$tag"
    }

    /** Where the open bundle's sticky header stops sticking. */
    data class Stop(
        /** the bundle's tag key */
        val tag: String,
    ) : ListItem {
        override val key: String get() = "bundle-stop:$tag"
    }
}

/** The list key of the bundle row for tag [tag]. */
fun bundleKey(tag: String): String = "bundle:$tag"

// A piece of a section before it is placed in its card: a todo, or a bundle and what of it shows.
private sealed interface Piece {
    val raised: Boolean

    data class Single(val todo: Todo, override val raised: Boolean) : Piece

    data class Head(val bundle: GroupEntry.Bundle, val open: Boolean) : Piece {
        override val raised: Boolean get() = open
    }

    data class More(val tag: String, val hidden: Int) : Piece {
        override val raised: Boolean get() = true
    }
}

/**
 * [groups] as the list draws them, each under its heading (none when not [headed], as search shows
 * its results), its rows in one card. The bundle whose tag key is [openBundle] shows open, lifted out
 * of its card: its header, its first [BUNDLE_PREVIEW] todos (all when [showAll]) and "Show N more",
 * then its footer and where its header stops sticking. With [doneAll], every heading but Pinned's
 * offers Done all on its unpinned todos.
 */
fun listItems(
    groups: List<TodoGroup>,
    openBundle: String?,
    showAll: Boolean,
    headed: Boolean = true,
    doneAll: Boolean = false,
): List<ListItem> {
    val items = mutableListOf<ListItem>()
    for (group in groups) {
        if (headed) {
            val sweep = if (doneAll && group.key != PINNED_GROUP) group.todos.filterNot { it.pinned } else emptyList()
            items += ListItem.Heading(group.label, group.todos.size, sweep, group.key)
        }
        val pieces = mutableListOf<Piece>()
        for (entry in group.entries) {
            when (entry) {
                is GroupEntry.Single -> pieces += Piece.Single(entry.todo, raised = false)
                is GroupEntry.Bundle -> {
                    val open = entry.key == openBundle
                    pieces += Piece.Head(entry, open)
                    if (open) {
                        val shown = if (showAll) entry.todos else entry.todos.take(BUNDLE_PREVIEW)
                        shown.forEach { pieces += Piece.Single(it, raised = true) }
                        if (shown.size < entry.todos.size) pieces += Piece.More(entry.key, entry.todos.size - shown.size)
                    }
                }
            }
        }
        pieces.forEachIndexed { index, piece ->
            val before = pieces.getOrNull(index - 1)
            val after = pieces.getOrNull(index + 1)
            val first = before == null || before.raised
            val last = after == null || after.raised
            items += when (piece) {
                is Piece.Single -> ListItem.Row(piece.todo, first, last, piece.raised)
                is Piece.Head -> ListItem.Bundle(piece.bundle, piece.open, first, last)
                is Piece.More -> ListItem.More(piece.tag, piece.hidden)
            }
            val openTag = if (piece.raised && after?.raised != true) pieces.openTagBefore(index) else null
            if (openTag != null) {
                val bundle = group.entries.filterIsInstance<GroupEntry.Bundle>().first { it.key == openTag }
                items += ListItem.End(openTag, bundle.todos)
                items += ListItem.Stop(openTag)
            }
        }
    }
    return items
}

// The tag of the open bundle the raised piece at [index] belongs to: the open header at or before it.
private fun List<Piece>.openTagBefore(index: Int): String? {
    for (at in index downTo 0) {
        val piece = this[at]
        if (!piece.raised) return null
        if (piece is Piece.Head) return piece.bundle.key
    }
    return null
}

/** The open bundle among [groups], or null when [openBundle] names none of them (it went). */
fun openBundleIn(groups: List<TodoGroup>, openBundle: String?): GroupEntry.Bundle? =
    openBundle?.let { tag ->
        groups.firstNotNullOfOrNull { group -> group.entries.firstOrNull { it is GroupEntry.Bundle && it.key == tag } as? GroupEntry.Bundle }
    }

/** The bundle among [groups] holding the todo with [id], or null when none does. */
fun bundleHolding(groups: List<TodoGroup>, id: String): GroupEntry.Bundle? =
    groups.firstNotNullOfOrNull { group ->
        group.entries.firstOrNull { entry -> entry is GroupEntry.Bundle && entry.todos.any { it.id == id } } as? GroupEntry.Bundle
    }
