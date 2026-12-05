package cc.hafa.latr.ui

// A list's items in the LazyColumn, ported from inbox's android ui/ThreadList.kt (listRows).

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import cc.hafa.latr.data.Todo
import cc.hafa.latr.ui.theme.paper
import cc.hafa.latr.util.Tags

private val LIST_FADE = tween<Float>(LIST_MS)

// Rows slide on a spring, so a slide whose end moves again on the way carries on rather than starting over.
private val ROW_MOVE = spring(stiffness = Spring.StiffnessMedium, visibilityThreshold = IntOffset.VisibilityThreshold)

/** What the rows of one list need beyond their items. */
@Immutable
internal data class RowFrame(
    /** the ticking clock snoozes are read against */
    val nowMillis: Long,
    /** the todo being edited */
    val focusId: String?,
    /** the todo lit up for a moment */
    val highlightedId: String?,
    /** the todo New todo or Next started, whose Enter starts another */
    val composingId: String?,
    /** faded behind an open bundle, and how a tap closes it */
    val dim: Dim,
    /** every tag in use, read only by the todo being edited */
    val tagCounts: () -> Map<String, Tags.Known>,
    /** what a todo's row asks for */
    val todoActions: TodoRowActions,
    /** what a bundle's row asks for */
    val bundleActions: BundleActions,
    /** show every todo of the open bundle */
    val showAll: () -> Unit,
)

// Whether open bundle header [key] is held at the top of the list with rows scrolled under it.
private fun headerHeld(state: LazyListState, key: String): Boolean {
    val items = state.layoutInfo.visibleItemsInfo
    val head = items.firstOrNull { it.key == key } ?: return false
    return items.any { it.index > head.index && it.offset < head.offset + head.size }
}

/** [items] as the list's LazyColumn items, each piece in its section card. */
@OptIn(ExperimentalFoundationApi::class)
internal fun LazyListScope.listRows(items: List<ListItem>, frame: RowFrame, listState: LazyListState) {
    val dim = frame.dim
    for (item in items) {
        when (item) {
            is ListItem.Heading -> item(key = item.key, contentType = "head") {
                Box(Modifier.animateItem(LIST_FADE, ROW_MOVE, LIST_FADE)) {
                    SectionHeader(
                        title = "${item.title} · ${item.count}",
                        onDoneAll = if (item.doneAll.isEmpty()) null else ({ frame.bundleActions.doneAll(item.doneAll) }),
                        dim = dim,
                    )
                }
            }
            is ListItem.Row -> item(key = item.key, contentType = "todo") {
                val todo = item.todo
                val row = @Composable {
                    val snoozed = todo.isSnoozed(frame.nowMillis)
                    TodoRow(
                        todo = todo,
                        shouldRequestFocus = todo.id == frame.focusId,
                        nowMillis = frame.nowMillis,
                        snoozed = snoozed,
                        actions = frame.todoActions,
                        continues = todo.id == frame.composingId,
                        highlighted = todo.id == frame.highlightedId,
                        tagCounts = frame.tagCounts,
                    )
                }
                Box(Modifier.animateItem(LIST_FADE, ROW_MOVE, LIST_FADE)) {
                    if (item.raised) {
                        Piece(first = false, last = false, dim = dim, raised = true, part = RaisedPart.MIDDLE) {
                            BundleMember(row)
                        }
                    } else {
                        Piece(item.first, item.last, dim, content = row)
                    }
                }
            }
            is ListItem.Bundle -> {
                val head = @Composable {
                    BundleRow(item.bundle, item.open, frame.nowMillis, frame.bundleActions)
                }
                // An open bundle's header stays at the top of the list while its todos scroll under it.
                if (item.open) {
                    stickyHeader(key = item.key, contentType = "bundle") {
                        val held by remember(listState, item.key) { derivedStateOf { headerHeld(listState, item.key) } }
                        val shadow by animateDpAsState(if (held) RAISED_SHADOW else 0.dp, tween(DIM_MS), label = "heldShadow")
                        Box(Modifier.zIndex(1f).then(if (held) Modifier.background(paper.page) else Modifier)) {
                            Piece(item.first, item.last, dim, raised = true, part = RaisedPart.TOP, shadow = shadow, content = head)
                        }
                    }
                } else {
                    item(key = item.key, contentType = "bundle") {
                        Box(Modifier.animateItem(LIST_FADE, ROW_MOVE, LIST_FADE)) { Piece(item.first, item.last, dim, content = head) }
                    }
                }
            }
            is ListItem.More -> item(key = item.key, contentType = "bundleMore") {
                Box(Modifier.animateItem(LIST_FADE, ROW_MOVE, LIST_FADE)) {
                    Piece(first = false, last = false, dim = dim, raised = true, part = RaisedPart.MIDDLE) {
                        BundleMore(item.hidden, frame.showAll)
                    }
                }
            }
            is ListItem.End -> item(key = item.key, contentType = "bundleEnd") {
                Box(Modifier.animateItem(LIST_FADE, ROW_MOVE, LIST_FADE)) {
                    Piece(first = false, last = true, dim = dim, raised = true, part = RaisedPart.BOTTOM) {
                        BundleFooter { frame.bundleActions.doneAll(item.todos) }
                    }
                }
            }
            // The next header up pushes the open one off; this empty one ends the bundle for it.
            is ListItem.Stop -> stickyHeader(key = item.key, contentType = "bundleStop") { Spacer(Modifier.fillMaxWidth()) }
        }
    }
}

/** The todo with [id]'s index among [items], or -1. */
internal fun List<ListItem>.indexOfTodo(id: String): Int = indexOfFirst { it is ListItem.Row && it.todo.id == id }

/** Whether [items] show the todo [todo] would be (a row, or inside a closed bundle). */
internal fun List<ListItem>.holds(todo: Todo): Boolean = any { item ->
    (item is ListItem.Row && item.todo.id == todo.id) || (item is ListItem.Bundle && item.bundle.todos.any { it.id == todo.id })
}
