package cc.hafa.latr.ui

// The round corner button, ported from inbox's android ui/CornerButton.kt without its round menu:
// latr's only corner button is New todo, which a tap runs.

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import cc.hafa.latr.ui.theme.paper
import cc.hafa.latr.util.CORNER_TAP
import cc.hafa.latr.util.CornerSide
import cc.hafa.latr.util.cornerDragStarts
import cc.hafa.latr.util.cornerSide
import kotlinx.coroutines.launch

/** A round corner button's size. */
internal val CORNER_BUTTON = 56.dp

// How the button grows while lifted, and over how long; how long it takes to snap into its corner.
private const val LIFTED_SCALE = 1.1f
private const val LIFT_MS = 150
private const val SNAP_MS = 200

/** The alignment of a round button in [side]. */
internal fun cornerAlignment(side: CornerSide): Alignment =
    if (side == CornerSide.LEFT) Alignment.BottomStart else Alignment.BottomEnd

/**
 * A round 56 dp button in the accent for a bottom corner ([side]): a tap runs [onTap]. A press
 * dragged down from it ([cornerDragStarts]) lifts the button to follow the finger, and letting go
 * snaps it to the nearer bottom corner, which [onSide] saves; TalkBack offers the move as an action.
 * Place it with [cornerAlignment].
 */
@Composable
internal fun CornerButton(
    label: String,
    icon: ImageVector,
    side: CornerSide,
    onSide: (CornerSide) -> Unit,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    // Where the button is laid out, and where it is drawn instead (in the root) while dragged and as it
    // snaps from there into its corner: the corner it lands in is wherever the layout puts it.
    var laidAt by remember { mutableStateOf(Offset.Zero) }
    var heldAt by remember { mutableStateOf<Offset?>(null) }
    val snap = remember { Animatable(0f) }
    var lifted by remember { mutableStateOf(false) }
    val liftScale by animateFloatAsState(if (lifted) LIFTED_SCALE else 1f, tween(LIFT_MS), label = "liftScale")
    val liftShadow by animateDpAsState(if (lifted) 12.dp else 6.dp, tween(LIFT_MS), label = "liftShadow")
    var button by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val currentSide by rememberUpdatedState(side)
    val moveTo by rememberUpdatedState(onSide)
    val tap by rememberUpdatedState(onTap)

    // Where the button is drawn now.
    fun drawnAt(): Offset = heldAt?.let { held -> lerp(held, laidAt, snap.value) } ?: laidAt

    fun settle(at: Offset?) {
        val rootWidth = button?.takeIf { it.isAttached }?.findRootCoordinates()?.size?.width?.div(density)
        val landed = if (at != null && rootWidth != null) cornerSide(at.x / density, rootWidth) else currentSide
        if (landed != currentSide) moveTo(landed)
        lifted = false
        scope.launch {
            snap.animateTo(1f, tween(SNAP_MS))
            heldAt = null
            snap.snapTo(0f)
        }
    }

    val moveLabel = if (side == CornerSide.RIGHT) "Move to the left corner" else "Move to the right corner"
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .onGloballyPositioned { laidAt = it.positionInRoot() }
            .graphicsLayer {
                val offset = drawnAt() - laidAt
                translationX = offset.x
                translationY = offset.y
            }
            .onGloballyPositioned { button = it }
            .scale(liftScale)
            .shadow(liftShadow, CircleShape)
            .size(CORNER_BUTTON)
            .background(paper.accent, CircleShape)
            .focusProperties { canFocus = false }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    val placed = button?.takeIf { it.isAttached } ?: return@awaitEachGesture
                    val pressedAt = placed.localToRoot(down.position)
                    var slid = false
                    var dragging = false
                    var dragFrom = Offset.Zero
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                        if (change == null || !placed.isAttached) {
                            if (dragging) settle(null)
                            break
                        }
                        val at = placed.localToRoot(change.position)
                        if (!slid && (at - pressedAt).getDistance() >= CORNER_TAP * density) slid = true
                        change.consume()
                        if (change.pressed) {
                            if (!dragging && cornerDragStarts(pressedAt.y / density, at.y / density)) {
                                dragging = true
                                lifted = true
                                dragFrom = drawnAt()
                                scope.launch { snap.snapTo(0f) }
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                            if (dragging) heldAt = dragFrom + (at - pressedAt)
                        } else {
                            if (dragging) {
                                settle(at)
                            } else if (!slid) {
                                tap()
                            }
                            break
                        }
                    }
                }
            }
            .semantics {
                role = Role.Button
                contentDescription = label
                onClick {
                    tap()
                    true
                }
                customActions = listOf(
                    CustomAccessibilityAction(moveLabel) {
                        moveTo(if (currentSide == CornerSide.RIGHT) CornerSide.LEFT else CornerSide.RIGHT)
                        true
                    },
                )
            },
    ) {
        Icon(icon, contentDescription = null, tint = paper.onAccent)
    }
}
