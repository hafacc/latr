import { describe, expect, test } from "bun:test";
import { readFileSync } from "node:fs";
import {
  type BundleSwipeAction,
  barSwipeStep,
  bundleSwipeAction,
  bundleSwipeLabel,
  CLICK_GUARD_MS,
  ClickGuard,
  committedSide,
  lockDirection,
  SwipeVelocity,
  slideOffTo,
  startsAtEdge,
  swipeProgress,
  type TodoSwipeAction,
  todoSwipeAction,
} from "./swipe";

type Sides<Action> = { start: Action; end: Action };

const fixtures = JSON.parse(
  readFileSync(
    new URL("../../../../testdata/swipe-fixtures.json", import.meta.url),
    "utf8",
  ),
) as {
  todos: {
    name: string;
    row: { done: boolean; snoozed: boolean };
    expect: Sides<TodoSwipeAction>;
  }[];
  commit: {
    name: string;
    dx: number;
    width: number;
    velocity: number;
    expect: "start" | "end" | null;
  }[];
  progress: { name: string; dx: number; width: number; expect: number }[];
  bundles: {
    name: string;
    open: boolean;
    todos: string;
    expect: Sides<BundleSwipeAction | null>;
    labels: Record<BundleSwipeAction, string>;
  }[];
};

describe("shared swipe fixtures (must match Android)", () => {
  for (const c of fixtures.todos) {
    test(`todo: ${c.name}`, () => {
      expect({
        start: todoSwipeAction("start", c.row),
        end: todoSwipeAction("end", c.row),
      }).toEqual(c.expect);
    });
  }
  for (const c of fixtures.commit) {
    test(`commit: ${c.name}`, () => {
      expect(committedSide(c.dx, c.width, c.velocity)).toBe(c.expect);
    });
  }
  for (const c of fixtures.progress) {
    test(`progress: ${c.name}`, () => {
      expect(swipeProgress(c.dx, c.width)).toBe(c.expect);
    });
  }
  for (const c of fixtures.bundles) {
    test(`bundle: ${c.name}`, () => {
      expect({
        start: bundleSwipeAction("start", c.open),
        end: bundleSwipeAction("end", c.open),
      }).toEqual(c.expect);
      expect({
        snooze: bundleSwipeLabel("snooze", c.todos),
        done: bundleSwipeLabel("done", c.todos),
      }).toEqual(c.labels);
    });
  }
});

describe("lockDirection", () => {
  test("stays pending inside the slop", () => {
    expect(lockDirection(5, 3)).toBe("pending");
  });
  test("claims horizontal only when |dx| > 2|dy|", () => {
    expect(lockDirection(30, 10)).toBe("horizontal");
    expect(lockDirection(20, 10)).toBe("vertical");
  });
  test("a mostly vertical drag is a scroll", () => {
    expect(lockDirection(4, 30)).toBe("vertical");
  });
});

test("edge starts are ignored so the browser's back swipe wins", () => {
  expect(startsAtEdge(10, 390)).toBe(true);
  expect(startsAtEdge(380, 390)).toBe(true);
  expect(startsAtEdge(200, 390)).toBe(false);
});

describe("slideOffTo", () => {
  test("a row let go past where it acts slides its whole width off its own side", () => {
    expect(slideOffTo("start", 360)).toBe(360);
    expect(slideOffTo("end", 360)).toBe(-360);
  });
});

describe("barSwipeStep", () => {
  test("a leftward drag past a third of the bar moves to the next list, rightward to the previous", () => {
    expect(barSwipeStep(-110, 300, 0)).toBe(1);
    expect(barSwipeStep(110, 300, 0)).toBe(-1);
  });
  test("short of a third, only a fling moves", () => {
    expect(barSwipeStep(-40, 300, 0)).toBe(0);
    expect(barSwipeStep(-40, 300, -400)).toBe(1);
    expect(barSwipeStep(40, 300, 400)).toBe(-1);
  });
  test("past a third, the distance decides over a fling back", () => {
    expect(barSwipeStep(-110, 300, 400)).toBe(1);
  });
});

describe("SwipeVelocity", () => {
  test("measures the last 100ms in px per second", () => {
    const tracker = new SwipeVelocity();
    tracker.add(0, 0);
    tracker.add(100, 10);
    tracker.add(150, 30);
    tracker.add(200, 50);
    expect(tracker.velocity(200)).toBe(400);
  });
  test("a touch that rested before letting go has no speed", () => {
    const tracker = new SwipeVelocity();
    tracker.add(0, 0);
    tracker.add(20, 40);
    expect(tracker.velocity(100)).toBe(0);
  });
  test("one sample has no speed, and reset forgets", () => {
    const tracker = new SwipeVelocity();
    tracker.add(0, 0);
    expect(tracker.velocity(0)).toBe(0);
    tracker.add(10, 20);
    tracker.reset();
    expect(tracker.velocity(10)).toBe(0);
  });
});

describe("ClickGuard", () => {
  test("swallows a click that arrives late after the gesture ends", () => {
    const guard = new ClickGuard();
    guard.hold();
    expect(guard.active(5000)).toBe(true);
    guard.release(1000);
    expect(guard.consume(1600)).toBe(true);
  });
  test("swallows only one click", () => {
    const guard = new ClickGuard();
    guard.hold();
    guard.release(1000);
    expect(guard.consume(1100)).toBe(true);
    expect(guard.consume(1200)).toBe(false);
  });
  test("lets a click through once the window passes", () => {
    const guard = new ClickGuard();
    guard.hold();
    guard.release(1000);
    expect(guard.consume(1000 + CLICK_GUARD_MS)).toBe(false);
  });
  test("lets the next gesture's click through once cleared", () => {
    const guard = new ClickGuard();
    guard.hold();
    guard.release(1000);
    guard.clear();
    expect(guard.consume(1100)).toBe(false);
  });
  test("does nothing when no gesture held it", () => {
    const guard = new ClickGuard();
    guard.release(1000);
    expect(guard.consume(1100)).toBe(false);
  });
});
