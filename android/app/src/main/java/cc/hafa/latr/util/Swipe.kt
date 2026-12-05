package cc.hafa.latr.util

// Row swipe rules, ported from inbox's android/core mail/Swipe.kt. Web utils/swipe.ts is the same;
// both run testdata/swipe-fixtures.json. Android's rows let Material's SwipeToDismissBox decide when
// letting go acts (ui/SwipeFrame.kt): past commitThreshold, or on its own fixed 125 dp/s fling, so
// committedSide is what web runs and the fixtures check, not what an Android row calls.

import kotlin.math.abs

/** The share of a row's width a swipe crosses before letting go acts. */
const val SWIPE_COMMIT_FRACTION = 0.4f

/** How fast a swipe flung in its own direction acts wherever it is let go, as web measures it. */
const val SWIPE_FLING_SPEED = 125f

/** The side a swipe moves toward: start is rightward, end leftward. */
enum class SwipeSide {
    /** rightward */
    START,

    /** leftward */
    END,
}

/** How far a swipe on a row this wide goes before letting go acts. */
fun commitThreshold(rowWidth: Float): Float = rowWidth * SWIPE_COMMIT_FRACTION

/** How far a swipe has come toward letting go acting, from 0 to 1. */
fun swipeProgress(dx: Float, rowWidth: Float): Float {
    val threshold = commitThreshold(rowWidth)
    return if (threshold <= 0f) 0f else minOf(1f, abs(dx) / threshold)
}

/**
 * Which side acts when a swipe is let go [dx] from rest, moving at [velocity] (rightward positive).
 *
 * A fling at least [SWIPE_FLING_SPEED] acts when it moves the way the row already went, and puts
 * the row back when it moves the other way; slower, the row must be past [commitThreshold].
 */
fun committedSide(dx: Float, rowWidth: Float, velocity: Float): SwipeSide? {
    if (dx == 0f) return null
    val side = if (dx > 0f) SwipeSide.START else SwipeSide.END
    return if (abs(velocity) >= SWIPE_FLING_SPEED) {
        if ((velocity > 0f) == (dx > 0f)) side else null
    } else {
        if (abs(dx) >= commitThreshold(rowWidth)) side else null
    }
}

/** What a swipe on a todo does. */
enum class TodoSwipeAction {
    /** open the snooze sheet */
    SNOOZE,

    /** make a done or snoozed todo active */
    REACTIVATE,

    /** mark it done */
    DONE,

    /** delete a done todo */
    DELETE,
}

/** What a swipe toward [side] on a todo does: rightward snoozes, or makes a done or snoozed todo active; leftward marks it done, or deletes a done one. */
fun todoSwipeAction(side: SwipeSide, done: Boolean, snoozed: Boolean): TodoSwipeAction = when {
    side == SwipeSide.START -> if (done || snoozed) TodoSwipeAction.REACTIVATE else TodoSwipeAction.SNOOZE
    else -> if (done) TodoSwipeAction.DELETE else TodoSwipeAction.DONE
}

/** What a swipe on a bundle's row does. */
enum class BundleSwipeAction {
    /** open the snooze sheet for every todo in it */
    SNOOZE,

    /** mark every todo in it done */
    DONE,
}

/**
 * What a swipe toward [side] on a bundle's row does, or null where it doesn't move.
 *
 * Only a closed bundle swipes, as a todo's row does: rightward snoozes every todo in it, leftward
 * marks them all done. An [open] bundle's header doesn't swipe.
 */
fun bundleSwipeAction(side: SwipeSide, open: Boolean): BundleSwipeAction? = when {
    open -> null
    side == SwipeSide.START -> BundleSwipeAction.SNOOZE
    else -> BundleSwipeAction.DONE
}

/** The name shown under a swiped bundle: its [action] with how many [todos] it acts on, as "Done · 14". */
fun bundleSwipeLabel(action: BundleSwipeAction, todos: String): String =
    "${if (action == BundleSwipeAction.DONE) "Done" else "Snooze"} · $todos"
