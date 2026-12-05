package cc.hafa.latr.ui

// Keeping the edited todo in view, and paging between lists along the bottom bar.

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.scrollBy
import androidx.compose.ui.semantics.scrollByOffset
import androidx.compose.ui.semantics.scrollToIndex
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import cc.hafa.latr.ui.theme.paper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// How fast a let-go drag along the bar must be (px/s) to page on its own.
private const val PAGE_FLING = 800f

// How much faster the lists page than the finger drags along the bar, which is narrower than they are.
private const val PAGE_DRAG_SCALE = 1.5f

/** What keeps the todo being edited in view: its index (-1 until listed), its height (null while off screen), and whether the list is scrolling. */
internal data class EditedPlace(val index: Int, val size: Int?, val end: Int, val scrolling: Boolean)

/** Whether the user has scrolled a list by hand: a drag, a mouse wheel or trackpad, the keys, or TalkBack. */
internal class UserScrolls {
    /** Whether the user scrolled since this was last cleared. */
    var scrolled = false

    /** Notices the drags, wheels and keys that scroll the list, which all pass through nested scrolling. */
    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source == NestedScrollSource.UserInput && available != Offset.Zero) scrolled = true
            return Offset.Zero
        }
    }
}

/** Notes the user's scrolls in [scrolls], TalkBack's too, which skip nested scrolling. */
internal fun Modifier.userScrolls(scrolls: UserScrolls, listState: LazyListState, scope: CoroutineScope): Modifier =
    nestedScroll(scrolls.connection).semantics {
        scrollBy { _, by ->
            scrolls.scrolled = true
            scope.launch { listState.animateScrollBy(by) }
            true
        }
        scrollByOffset { offset ->
            scrolls.scrolled = true
            Offset(0f, listState.animateScrollBy(offset.y))
        }
        scrollToIndex { index ->
            scrolls.scrolled = true
            scope.launch { listState.scrollToItem(index) }
            true
        }
    }

/**
 * Scroll item [index] just into view, below the held header [heldOver] (when it shows) and above the
 * list's bottom padding: no move when it is already in full view. Ported from inbox.
 */
internal suspend fun LazyListState.reveal(index: Int, heldOver: String? = null) {
    if (layoutInfo.visibleItemsInfo.none { it.index == index }) scrollToItem(index)
    val info = layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return
    val head = heldOver?.let { key -> info.visibleItemsInfo.firstOrNull { it.key == key && it.index < index } }
    val top = head?.let { maxOf(0, it.offset + it.size) } ?: 0
    val bottom = info.viewportEndOffset - info.afterContentPadding
    val by = when {
        item.offset < top -> item.offset - top
        item.offset + item.size > bottom -> minOf(item.offset - top, item.offset + item.size - bottom)
        else -> 0
    }
    if (by != 0) scrollBy(by.toFloat())
}

/** A horizontal drag on this pages [pagerState] between the lists, one at a time. */
@Composable
internal fun Modifier.pageSwipe(pagerState: PagerState, scope: CoroutineScope): Modifier {
    var dragStartPage by remember { mutableIntStateOf(0) }
    val lastPage = pagerState.pageCount - 1
    return draggable(
        state = rememberDraggableState { delta -> scope.launch { pagerState.scrollBy(-delta * PAGE_DRAG_SCALE) } },
        orientation = Orientation.Horizontal,
        onDragStarted = { dragStartPage = pagerState.currentPage },
        onDragStopped = { velocity ->
            val target = when {
                pagerState.currentPage > dragStartPage -> (dragStartPage + 1).coerceAtMost(lastPage)
                pagerState.currentPage < dragStartPage -> (dragStartPage - 1).coerceAtLeast(0)
                velocity < -PAGE_FLING -> (dragStartPage + 1).coerceAtMost(lastPage)
                velocity > PAGE_FLING -> (dragStartPage - 1).coerceAtLeast(0)
                else -> dragStartPage
            }
            scope.launch { pagerState.animateScrollToPage(target) }
        },
    )
}

/** A strip on top of the keyboard offering known tags, as inbox's. */
@Composable
internal fun TagBar(suggestions: TagSuggestions, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    val tagColor = paper.accent
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(paper.raised)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp),
    ) {
        for (name in suggestions.names) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxHeight()
                    // Taking focus would close the editor being typed in.
                    .focusProperties { canFocus = false }
                    .clickable(onClickLabel = "Add #$name") {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        suggestions.pick(name)
                    }
                    .padding(horizontal = 6.dp),
            ) {
                Text(
                    "#$name",
                    style = MaterialTheme.typography.bodyLarge,
                    color = tagColor,
                    modifier = Modifier
                        .background(tagColor.copy(alpha = TAG_CHIP_ALPHA), RoundedCornerShape(6.dp))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
        }
    }
}
