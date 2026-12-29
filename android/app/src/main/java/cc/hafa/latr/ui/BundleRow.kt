package cc.hafa.latr.ui

// A tag bundle's rows, ported from inbox's android ui/ThreadList.kt (LabelGroupHead, BundleSwipe,
// BundleMore, BundleFooter), with a todo's #tag in place of a Gmail label.

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.hafa.latr.data.Todo
import cc.hafa.latr.ui.theme.paper
import cc.hafa.latr.util.BundleSwipeAction
import cc.hafa.latr.util.Position
import cc.hafa.latr.util.SwipeSide
import cc.hafa.latr.util.Tags
import cc.hafa.latr.util.bundleLine
import cc.hafa.latr.util.bundleSwipeAction
import cc.hafa.latr.util.bundleSwipeLabel
import cc.hafa.latr.util.formatListDate
import cc.hafa.latr.util.maskWebLinks

// The size of a bundle's mark, and how strong its tint is.
private val MARK_SIZE = 36.dp
private const val MARK_TINT = 0.18f

/** What a bundle's row can ask for, each on every todo in it. */
class BundleActions(
    /** open it, or close it when open */
    val toggle: (String) -> Unit,
    /** mark them all done */
    val doneAll: (List<Todo>) -> Unit,
    /** open the snooze sheet for them all, headed by the bundle's name */
    val snoozeAll: (List<Todo>, String) -> Unit,
    /** pin them all */
    val pinAll: (List<Todo>) -> Unit,
)

/**
 * A bundle's row, as inbox draws a label's bundle: the tag's mark, its name, how many todos and the
 * newest one's date, and closed, a line naming its first todos ([bundleLine]). A tap opens it, or
 * closes it when open; a long press pins them all (pinned todos never bundle). Closed, it swipes as a todo's row
 * does on every todo in it ([bundleSwipeAction]): leftward marks them all done, rightward opens the
 * snooze sheet for them all, the strip under it saying how many ("Done · 14").
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BundleRow(bundle: GroupEntry.Bundle, open: Boolean, nowMillis: Long, actions: BundleActions, modifier: Modifier = Modifier) {
    val todos = bundle.todos
    val count = todos.size.toString()
    val currentTodos by rememberUpdatedState(todos)
    val currentActions by rememberUpdatedState(actions)
    val haptics = LocalHapticFeedback.current
    val run: (BundleSwipeAction?) -> Unit = { action ->
        when (action) {
            BundleSwipeAction.DONE -> currentActions.doneAll(currentTodos)
            BundleSwipeAction.SNOOZE -> currentActions.snoozeAll(currentTodos, bundle.name)
            null -> Unit
        }
    }
    val pinAll = {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        currentActions.pinAll(currentTodos)
    }
    val rightAction = bundleSwipeAction(SwipeSide.START, open)
    val leftAction = bundleSwipeAction(SwipeSide.END, open)
    // TalkBack can't swipe or hold; it offers the same as actions on the row.
    val talkBackActions = listOfNotNull(
        CustomAccessibilityAction("Done all") {
            currentActions.doneAll(currentTodos)
            true
        },
        CustomAccessibilityAction("Snooze all") {
            run(BundleSwipeAction.SNOOZE)
            true
        }.takeIf { !open },
        CustomAccessibilityAction("Pin all") {
            pinAll()
            true
        },
    )
    val colors = MaterialTheme.colorScheme
    // The strip keeps the count it was let go with while the row settles, though the todos go at once.
    SwipeFrame(
        under = count,
        startEnabled = rightAction != null,
        endEnabled = leftAction != null,
        onSwipe = { side -> run(if (side == SwipeSide.START) rightAction else leftAction) },
        modifier = modifier,
        background = { state, shownCount ->
            SwipeBackground(
                state,
                SwipeLook(
                    colors.tertiaryContainer, colors.onTertiaryContainer, colors.tertiary, colors.onTertiary,
                    Icons.Rounded.Schedule, bundleSwipeLabel(BundleSwipeAction.SNOOZE, shownCount),
                ),
                SwipeLook(
                    colors.primaryContainer, colors.onPrimaryContainer, colors.primary, colors.onPrimary,
                    Icons.Rounded.Check, bundleSwipeLabel(BundleSwipeAction.DONE, shownCount),
                ),
            )
        },
    ) { swiping ->
        BundleHead(bundle, open, nowMillis, swiping, talkBackActions, onTap = { currentActions.toggle(bundle.key) }, onHold = pinAll)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BundleHead(
    bundle: GroupEntry.Bundle,
    open: Boolean,
    nowMillis: Long,
    swiping: Boolean,
    talkBackActions: List<CustomAccessibilityAction>,
    onTap: () -> Unit,
    onHold: () -> Unit,
) {
    val colors = paper
    // The bundle's own tag says nothing its name doesn't, so the line leaves it out.
    val texts = remember(bundle.todos, bundle.key) { bundleLine(bundle.todos.map { withoutTag(it.text, bundle.key) }).replace('\n', ' ') }
    // A bundle always holds at least two todos, the newest first.
    val newest = Position.keyTime(bundle.todos.first().activeKey())
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .swipeRaised(swiping)
            .then(if (swiping) Modifier.background(colors.raised) else Modifier)
            .combinedClickable(
                onClickLabel = if (open) "Close" else "Open",
                onClick = onTap,
                onLongClickLabel = "Pin all",
                onLongClick = onHold,
            )
            .semantics { customActions = talkBackActions }
            .padding(start = 20.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
    ) {
        TagMark()
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        bundle.name,
                        fontWeight = FontWeight.Medium,
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Text(bundle.todos.size.toString(), style = MaterialTheme.typography.bodyMedium, color = colors.faint)
                }
                Text(
                    remember(newest, nowMillis) { formatListDate(newest, nowMillis) },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.faint,
                )
            }
            // Open, its todos below already show what this line sums up.
            AnimatedVisibility(
                visible = !open,
                enter = expandVertically(tween(DIM_MS)) + fadeIn(tween(DIM_MS)),
                exit = shrinkVertically(tween(DIM_MS)) + fadeOut(tween(DIM_MS)),
            ) {
                Text(
                    texts,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

/** A tag bundle's mark: `#` in the accent on its soft tint, in place of a label's color. */
@Composable
private fun TagMark() {
    val colors = paper
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(MARK_SIZE)
            .background(colors.accent.copy(alpha = MARK_TINT).compositeOver(colors.card), CircleShape),
    ) {
        Text("#", color = colors.accent, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
    }
}

/** The row under the open bundle's first todos: "Show N more". */
@Composable
internal fun BundleMore(hidden: Int, onShowAll: () -> Unit) {
    val colors = paper
    Column {
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.separator))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clickable(role = Role.Button, onClick = onShowAll),
        ) {
            Text("Show $hidden more", color = colors.accent, fontWeight = FontWeight.Medium)
        }
    }
}

/** The open bundle's footer: Done all on its todos. */
@Composable
internal fun BundleFooter(onDoneAll: () -> Unit) {
    Column {
        Box(Modifier.fillMaxWidth().height(1.dp).background(paper.separator))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            Spacer(Modifier.weight(1f))
            DoneAllButton(onDoneAll)
        }
    }
}

/** A row inside the open bundle: a separator above it, as between its todos. */
@Composable
internal fun BundleMember(content: @Composable () -> Unit) {
    Column {
        Box(Modifier.fillMaxWidth().height(1.dp).background(paper.separator))
        content()
    }
}

private val SPACES = Regex("\\s+")

/** [text] without its `#tag`s whose key is [key], runs of whitespace made one space. */
private fun withoutTag(text: String, key: String): String {
    val kept = StringBuilder()
    var from = 0
    for (span in Tags.parse(maskWebLinks(text))) {
        if (Tags.key(text.substring(span.start + 1, span.end)) != key) continue
        kept.append(text, from, span.start)
        from = span.end
    }
    kept.append(text, from, text.length)
    return kept.toString().replace(SPACES, " ")
}
