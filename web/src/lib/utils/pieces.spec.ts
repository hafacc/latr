import { expect, test } from "bun:test";
import { FIRST_ROWS, IDLE_ROWS, MORE_ROWS, nextLimit } from "./pieces";

function settled(total: number, wanted: boolean, from = FIRST_ROWS): number {
  let limit = from;
  for (;;) {
    const next = nextLimit(limit, total, wanted);
    if (next === null) return limit;
    limit = next;
  }
}

test("a short list is drawn whole, with room for rows that join", () => {
  expect(settled(5, false)).toBe(FIRST_ROWS);
  const limit = settled(150, false);
  expect(limit).toBeGreaterThanOrEqual(150 + MORE_ROWS);
  expect(nextLimit(limit, 150, false)).toBeNull();
});

test("a long list stops until its end is near, then goes on to the last row", () => {
  const idle = settled(1800, false);
  expect(idle).toBeGreaterThanOrEqual(IDLE_ROWS);
  expect(idle).toBeLessThan(IDLE_ROWS + 2 * MORE_ROWS);
  expect(settled(1800, true, idle)).toBeGreaterThanOrEqual(1800);
});

test("a list that grows by many rows after it was drawn goes on in pieces", () => {
  const limit = settled(10, false);
  expect(nextLimit(limit, 400, false)).toBe(limit + MORE_ROWS);
});
