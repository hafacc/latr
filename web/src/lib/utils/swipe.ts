// Row swipes; the commit rule and actions are ported from inbox's shared/src/swipe.ts. Android
// util/Swipe.kt is the same; both run testdata/swipe-fixtures.json.

/** How far (CSS px) a drag goes before it is claimed by the row or the page. */
export const SWIPE_LOCK_SLOP_PX = 10;
/** Distance (CSS px) from either screen edge where a swipe is left to the browser's back gesture. */
export const SWIPE_EDGE_PX = 24;
/** The share of a row's width a swipe crosses before letting go acts. */
export const SWIPE_COMMIT_FRACTION = 0.4;
/** How fast (CSS px per second) a swipe flung in its own direction acts wherever it is let go. */
export const SWIPE_FLING_SPEED = 125;

/** Whether a drag belongs to the row, the page scroll, or neither yet. */
export type SwipeLock = "pending" | "horizontal" | "vertical";

/** Decides whether a drag belongs to the row (horizontal) or the page scroll (vertical). */
export function lockDirection(dx: number, dy: number): SwipeLock {
  const ax = Math.abs(dx);
  const ay = Math.abs(dy);
  if (ax < SWIPE_LOCK_SLOP_PX && ay < SWIPE_LOCK_SLOP_PX) return "pending";
  if (ax > 2 * ay) return "horizontal";
  else if (ay >= SWIPE_LOCK_SLOP_PX) return "vertical";
  else return "pending";
}

/** Whether a touch at `x` starts within the screen-edge band. */
export function startsAtEdge(x: number, viewportWidth: number): boolean {
  return x < SWIPE_EDGE_PX || x > viewportWidth - SWIPE_EDGE_PX;
}

/** The side a swipe moves toward: start is rightward, end leftward. */
export type SwipeSide = "start" | "end";

/** How far a swipe on a row this wide goes before letting go acts. */
export function commitThreshold(rowWidth: number): number {
  return rowWidth * SWIPE_COMMIT_FRACTION;
}

/** How far a swipe has come toward letting go acting, from 0 to 1. */
export function swipeProgress(dx: number, rowWidth: number): number {
  const threshold = commitThreshold(rowWidth);
  if (threshold <= 0) return 0;
  else return Math.min(1, Math.abs(dx) / threshold);
}

/**
 * Which side acts when a swipe is let go `dx` from rest, moving at `velocity` (rightward positive).
 *
 * A fling at least {@link SWIPE_FLING_SPEED} acts when it moves the way the row already went, and
 * puts the row back when it moves the other way; slower, the row must be past
 * {@link commitThreshold}. This is how Android's swipe-to-dismiss settles.
 */
export function committedSide(
  dx: number,
  rowWidth: number,
  velocity: number,
): SwipeSide | null {
  if (dx === 0) return null;
  const side: SwipeSide = dx > 0 ? "start" : "end";
  if (Math.abs(velocity) >= SWIPE_FLING_SPEED) {
    return velocity > 0 === dx > 0 ? side : null;
  } else {
    return Math.abs(dx) >= commitThreshold(rowWidth) ? side : null;
  }
}

/** What a todo swipe looks at. */
export type TodoSwipeRow = {
  /** whether the todo is done */
  done: boolean;
  /** whether the todo is snoozed now */
  snoozed: boolean;
};

/** What a swipe on a todo does. */
export type TodoSwipeAction = "snooze" | "reactivate" | "done" | "delete";

/** What a swipe on a todo does: rightward snoozes, or makes a done or snoozed todo active; leftward marks it done, or deletes a done one. */
export function todoSwipeAction(
  side: SwipeSide,
  row: TodoSwipeRow,
): TodoSwipeAction {
  if (side === "start") {
    return row.done || row.snoozed ? "reactivate" : "snooze";
  } else {
    return row.done ? "delete" : "done";
  }
}

/** What a swipe on a bundle's row does. */
export type BundleSwipeAction = "snooze" | "done";

/**
 * What a swipe on a bundle's row does, or null where it doesn't move.
 *
 * Only a closed bundle swipes, as a todo's row does: rightward snoozes every todo in it, leftward
 * marks them all done. An open bundle's header doesn't swipe.
 */
export function bundleSwipeAction(
  side: SwipeSide,
  open: boolean,
): BundleSwipeAction | null {
  if (open) return null;
  else return side === "start" ? "snooze" : "done";
}

/** The name shown under a swiped bundle: its action with how many todos it acts on, as "Done · 14". */
export function bundleSwipeLabel(
  action: BundleSwipeAction,
  todos: string,
): string {
  return `${action === "done" ? "Done" : "Snooze"} · ${todos}`;
}

/** The share of the phone's tab bar a drag along it crosses before letting go moves to the next list. */
export const BAR_SWIPE_FRACTION = 1 / 3;
/** How fast (CSS px per second) a drag along the tab bar, flung, moves to the next list wherever it is let go. */
export const BAR_FLING_SPEED = 300;

/**
 * How many lists a drag along the phone's tab bar (`barWidth` wide) moves, let go `dx` from where
 * it began at `velocity` (rightward positive): 1 to the next list (a leftward drag, as a page
 * turns), -1 to the previous one, 0 to stay. Past {@link BAR_SWIPE_FRACTION} of the bar the
 * distance decides; short of it, a fling of at least {@link BAR_FLING_SPEED}.
 */
export function barSwipeStep(
  dx: number,
  barWidth: number,
  velocity: number,
): -1 | 0 | 1 {
  let direction = 0;
  if (Math.abs(dx) >= barWidth * BAR_SWIPE_FRACTION) {
    direction = Math.sign(dx);
  } else if (Math.abs(velocity) >= BAR_FLING_SPEED) {
    direction = Math.sign(velocity);
  }
  if (direction > 0) return -1;
  else if (direction < 0) return 1;
  else return 0;
}

/** How long a touch rests on a row before it counts as a long press (inbox's `HOLD_MS`). */
export const HOLD_MS = 450;
/** How far a touch may wander and still become a long press. */
export const HOLD_SLOP_PX = 10;

// How far back a release's speed is measured over, and how long a still touch takes to count as
// stopped, both in milliseconds and as in Compose's velocity tracker.
const VELOCITY_WINDOW_MS = 100;
const VELOCITY_REST_MS = 40;

/** Measures how fast a swipe moves sideways when it is let go. */
export class SwipeVelocity {
  #samples: { time: number; x: number }[] = [];

  /** Start over at a new touch. */
  reset(): void {
    this.#samples = [];
  }

  /** Note the touch at `x` at `time` (milliseconds). */
  add(time: number, x: number): void {
    this.#samples.push({ time, x });
    while (
      this.#samples.length > 2 &&
      time - (this.#samples[0]?.time ?? time) > VELOCITY_WINDOW_MS
    ) {
      this.#samples.shift();
    }
  }

  /** The speed at `time` in px per second, rightward positive; 0 once the touch rested. */
  velocity(time: number): number {
    const first = this.#samples[0];
    const last = this.#samples.at(-1);
    if (!first || !last || time - last.time > VELOCITY_REST_MS) return 0;
    const elapsed = last.time - first.time;
    if (elapsed <= 0) return 0;
    else return ((last.x - first.x) / elapsed) * 1000;
  }
}

/** How long a row let go past where it acts takes to slide off, in milliseconds. */
export const SWIPE_SLIDE_OFF_MS = 200;
/** How long a slid-off row waits before it snaps back, if it is still listed. */
export const SWIPE_SNAP_BACK_MS = 200;

/** Where a row let go on `side` slides to: off that side, `width` across. */
export function slideOffTo(side: SwipeSide, width: number): number {
  return side === "start" ? width : -width;
}

/** How long after a gesture ends its trailing click is still swallowed; some browsers send it late. */
export const CLICK_GUARD_MS = 700;

/** Swallows the click a browser sends after a long press or swipe, however late it comes. */
export class ClickGuard {
  #until = 0;

  /** Swallow clicks until the gesture ends. */
  hold(): void {
    this.#until = Number.POSITIVE_INFINITY;
  }

  /** The gesture ended at `now`; swallow one click for a short while longer. */
  release(now: number): void {
    if (this.#until > now) this.#until = now + CLICK_GUARD_MS;
  }

  /** A new gesture began, so no later click belongs to the old one. */
  clear(): void {
    this.#until = 0;
  }

  /** Whether a click at `now` belongs to the gesture, without using the guard up. */
  active(now: number): boolean {
    return now < this.#until;
  }

  /** Whether a click at `now` belongs to the gesture; the first one found ends the guard. */
  consume(now: number): boolean {
    const swallowed = this.active(now);
    this.#until = 0;
    return swallowed;
  }
}
