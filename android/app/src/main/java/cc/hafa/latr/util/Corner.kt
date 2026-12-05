package cc.hafa.latr.util

// Where the round corner button sits, ported from inbox's android/core menu/HoldMenu.kt.

/** A bottom corner of the screen, where the round button sits. */
enum class CornerSide {
    /** the bottom left */
    LEFT,

    /** the bottom right, the default */
    RIGHT,
}

/** How far down (dp) a press on the corner button must drag before it lifts the button to move it. */
const val CORNER_DRAG_DOWN = 24f

/** How far (dp) a press may move and still count as a tap. */
const val CORNER_TAP = 14f

/** Whether a press on the corner button that went down at [pressY] and is now at [y] (dp) lifts it to move. */
fun cornerDragStarts(pressY: Float, y: Float): Boolean = y - pressY > CORNER_DRAG_DOWN

/** The bottom corner nearer to [x] on a screen [width] wide; the middle goes right. */
fun cornerSide(x: Float, width: Float): CornerSide = if (x < width / 2f) CornerSide.LEFT else CornerSide.RIGHT
