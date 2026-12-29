package cc.hafa.latr.ui

// A list row's swipe, ported from inbox's android ui/ThreadList.kt (SwipeFrame, SwipeBackground)
// and ui/EdgeGuard.kt, its rules from util/Swipe.kt.

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.unit.dp
import cc.hafa.latr.util.SwipeSide
import cc.hafa.latr.util.commitThreshold
import cc.hafa.latr.util.swipeProgress
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How long a row taken out by its swipe takes to fade, before a swiped row still listed snaps back. */
internal const val LIST_MS = 200

/** How far a row lifts while it is swiped, and a held bundle header over the rows scrolled under it. */
internal val RAISED_SHADOW = 10.dp

// A row swipe needs this multiple of the base touch slop, so a drag must be clearly horizontal to beat the list's scroll.
private const val SWIPE_SLOP_MULTIPLIER = 2f

// How much a swipe's icon grows once letting go acts, and how fast its colors change.
private const val ARMED_ICON_SCALE = 1.25f
private const val ICON_GROW_MS = 150

/** [base] with a touch slop [SWIPE_SLOP_MULTIPLIER] times as long, for a swipe that must beat a scroll. */
internal fun inflatedSlop(base: ViewConfiguration): ViewConfiguration =
    object : ViewConfiguration by base {
        override val touchSlop: Float get() = base.touchSlop * SWIPE_SLOP_MULTIPLIER
    }

/** A swipe background's soft and armed (past the threshold) fills, icon and label. */
internal data class SwipeLook(
    /** the fill short of the commit point */
    val soft: Color,
    /** the ink on [soft] */
    val onSoft: Color,
    /** the fill past the commit point */
    val armed: Color,
    /** the ink on [armed] */
    val onArmed: Color,
    /** the icon, or none */
    val icon: ImageVector?,
    /** what letting go does */
    val label: String,
)

/** A row lifted while it is swiped: its shadow shows at the edge it moved off. */
internal fun Modifier.swipeRaised(swiping: Boolean): Modifier = if (swiping) shadow(RAISED_SHADOW) else this

/**
 * Put a swiped row back once a row its action removes has faded out with it; a row the action
 * leaves (Snooze's sheet) jumps back then.
 */
internal suspend fun settleAfterSwipe(state: SwipeToDismissBoxState) {
    delay(LIST_MS.toLong())
    state.snapTo(SwipeToDismissBoxValue.Settled)
}

/**
 * A list row's swipe, for todos and bundles alike: a [SwipeToDismissBox] that takes a longer drag than a scroll to
 * start (so a list scroll wins), leaves the system's edges to Back, acts past [commitThreshold] or on a fling (Material's
 * own fixed 125 dp/s, which can't be set; `committedSide` is web's version, which the fixtures check), gives a
 * Confirm haptic and runs [onSwipe] with the side let go toward, then springs back. [background] draws what is
 * [under] the row while it moves, keeping what it was let go with until it settles; [content] is the row, given
 * whether it is being swiped.
 */
@Composable
internal fun <T> SwipeFrame(
    under: T,
    startEnabled: Boolean,
    endEnabled: Boolean,
    onSwipe: (SwipeSide) -> Unit,
    modifier: Modifier = Modifier,
    background: @Composable (SwipeToDismissBoxState, T) -> Unit,
    content: @Composable (swiping: Boolean) -> Unit,
) {
    var settling by remember { mutableStateOf(false) }
    var letGo by remember { mutableStateOf(under) }
    // Not saved: a row that leaves right after a swipe would come back on Undo still dismissed, and
    // SwipeToDismissBox would run the swipe's action again.
    val dismissState = remember { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled) { distance -> commitThreshold(distance) } }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val baseViewConfig = LocalViewConfiguration.current
    val swipeViewConfig = remember(baseViewConfig) { inflatedSlop(baseViewConfig) }
    CompositionLocalProvider(LocalViewConfiguration provides swipeViewConfig) {
        SwipeToDismissBox(
            state = dismissState,
            modifier = Modifier.systemEdgeGuard().then(modifier),
            enableDismissFromStartToEnd = startEnabled,
            enableDismissFromEndToStart = endEnabled,
            onDismiss = { value ->
                letGo = under
                settling = true
                when (value) {
                    SwipeToDismissBoxValue.StartToEnd -> onSwipe(SwipeSide.START)
                    SwipeToDismissBoxValue.EndToStart -> onSwipe(SwipeSide.END)
                    SwipeToDismissBoxValue.Settled -> Unit
                }
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                scope.launch {
                    settleAfterSwipe(dismissState)
                    settling = false
                }
            },
            backgroundContent = {
                if (dismissState.dismissDirection != SwipeToDismissBoxValue.Settled) background(dismissState, if (settling) letGo else under)
            },
        ) {
            CompositionLocalProvider(LocalViewConfiguration provides baseViewConfig) {
                content(dismissState.dismissDirection != SwipeToDismissBoxValue.Settled)
            }
        }
    }
}

/**
 * What shows under a row being swiped: the action of the side the row moves toward, on its soft color, turning to its
 * strong color with the icon growing and a tick once letting go acts ([swipeProgress] reaches 1). Shown only while the
 * row is off its place ([SwipeFrame]), when its offset is known.
 */
@Composable
internal fun SwipeBackground(dismissState: SwipeToDismissBoxState, startLook: SwipeLook, endLook: SwipeLook) {
    val haptics = LocalHapticFeedback.current
    var width by remember { mutableFloatStateOf(0f) }
    val offset = { dismissState.requireOffset() }
    val armed by remember { derivedStateOf { width > 0f && swipeProgress(offset(), width) >= 1f } }
    val towardEnd by remember { derivedStateOf { offset() >= 0f } }
    LaunchedEffect(armed) {
        if (armed) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
    }
    val look = if (towardEnd) startLook else endLook
    val motion = tween<Color>(ICON_GROW_MS, easing = LinearOutSlowInEasing)
    val fill by animateColorAsState(if (armed) look.armed else look.soft, motion, label = "swipeFill")
    val ink by animateColorAsState(if (armed) look.onArmed else look.onSoft, motion, label = "swipeInk")
    val iconScale by animateFloatAsState(
        if (armed) ARMED_ICON_SCALE else 1f,
        tween(ICON_GROW_MS, easing = LinearOutSlowInEasing),
        label = "swipeIcon",
    )
    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { width = it.width.toFloat() }
            .drawBehind { drawRect(fill) }
            .padding(horizontal = 20.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.align(if (towardEnd) Alignment.CenterStart else Alignment.CenterEnd),
        ) {
            if (towardEnd) {
                look.icon?.let { SwipeIcon(it, ink, iconScale) }
                Text(look.label, color = ink, style = MaterialTheme.typography.labelLarge)
            } else {
                Text(look.label, color = ink, style = MaterialTheme.typography.labelLarge)
                look.icon?.let { SwipeIcon(it, ink, iconScale) }
            }
        }
    }
}

@Composable
private fun SwipeIcon(icon: ImageVector, tint: Color, scale: Float) {
    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp).scale(scale))
}

/**
 * Keep horizontal drags that start inside the system back-gesture area away from the content, so a
 * back swipe doesn't also swipe the row. Taps, long presses and vertical drags always pass through.
 */
@Composable
internal fun Modifier.systemEdgeGuard(): Modifier {
    val insets = WindowInsets.systemGestures
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val leftEdge = insets.getLeft(density, direction).toFloat()
    val rightEdge = insets.getRight(density, direction).toFloat()
    var rowLeft by remember { mutableFloatStateOf(0f) }
    var rootWidth by remember { mutableFloatStateOf(0f) }
    return onGloballyPositioned { coordinates ->
        rowLeft = coordinates.positionInRoot().x
        rootWidth = coordinates.findRootCoordinates().size.width.toFloat()
    }.pointerInput(leftEdge, rightEdge) {
        if (leftEdge <= 0f && rightEdge <= 0f) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val screenX = rowLeft + down.position.x
            if (screenX < leftEdge || screenX > rootWidth - rightEdge) {
                val slop = viewConfiguration.touchSlop
                var horizontal = false
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                    if (change == null || !change.pressed) break
                    val dx = abs(change.position.x - down.position.x)
                    val dy = abs(change.position.y - down.position.y)
                    if (!horizontal && dy > slop && dy >= dx) break
                    if (dx > slop) horizontal = true
                    if (horizontal) change.consume()
                }
            }
        }
    }
}
