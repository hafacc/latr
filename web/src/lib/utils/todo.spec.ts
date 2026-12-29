import { describe, expect, test } from "bun:test";
import { Timestamp } from "firebase/firestore";
import { timeKey } from "./position";
import type { Repeat } from "./repeat";
import {
  epochToIso,
  fromFirestore,
  heldInPlace,
  isEmailTodo,
  isoToEpoch,
  matchesFilter,
  rankBySearch,
  readState,
  reuseTodos,
  sortForFilter,
  type Todo,
  todosFromDocs,
  toFirestoreFields,
  withDone,
  withPinToggled,
  withReactivated,
  withRepeat,
} from "./todo";

function todo(overrides: Partial<Todo> = {}): Todo {
  const now = 1_700_000_000_000;
  return {
    id: overrides.id ?? "id",
    text: overrides.text ?? "",
    state: overrides.state ?? "ACTIVE",
    createdAt: overrides.createdAt ?? now,
    modifiedAt: overrides.modifiedAt ?? now,
    serverModifiedAt: overrides.serverModifiedAt ?? null,
    snoozeUntil: overrides.snoozeUntil ?? null,
    pinned: overrides.pinned ?? false,
    position: overrides.position ?? null,
    deleted: overrides.deleted ?? false,
    repeat: overrides.repeat ?? null,
    repeatSpawned: overrides.repeatSpawned ?? false,
    occurrence: overrides.occurrence ?? null,
  };
}

describe("epochToIso / isoToEpoch", () => {
  test("roundtrips a specific local time", () => {
    // epochToIso formats in the machine's local tz; round-tripping back
    // through isoToEpoch (which uses `new Date(iso)`) should return the
    // same millis as long as we start from a whole second.
    const epoch = new Date(2026, 2, 15, 9, 30, 0).getTime();
    expect(isoToEpoch(epochToIso(epoch))).toBe(epoch);
  });

  test("drops sub-second precision", () => {
    const epoch = new Date(2026, 2, 15, 9, 30, 7, 823).getTime();
    const rounded = new Date(2026, 2, 15, 9, 30, 7).getTime();
    expect(isoToEpoch(epochToIso(epoch))).toBe(rounded);
  });
});

describe("toFirestoreFields", () => {
  test("strips id and serverModifiedAt", () => {
    const t = todo({ id: "abc", serverModifiedAt: Timestamp.fromMillis(999) });
    const fields = toFirestoreFields(t);
    expect(fields).not.toHaveProperty("id");
    expect(fields).not.toHaveProperty("serverModifiedAt");
    expect(fields).toHaveProperty("text");
    expect(fields).toHaveProperty("state");
    expect(fields).toHaveProperty("modifiedAt");
    expect(fields).toHaveProperty("deleted");
  });
});

describe("fromFirestore", () => {
  test("fills defaults for missing fields", () => {
    const t = fromFirestore("id", {});
    expect(t.id).toBe("id");
    expect(t.text).toBe("");
    expect(t.state).toBe("ACTIVE");
    expect(t.snoozeUntil).toBeNull();
    expect(t.pinned).toBe(false);
    expect(t.deleted).toBe(false);
  });

  test("coerces unknown state to ACTIVE", () => {
    expect(fromFirestore("id", { state: "BOGUS" }).state).toBe("ACTIVE");
  });

  test("serverModifiedAt is null when the field is missing", () => {
    const t = fromFirestore("id", { modifiedAt: 42 });
    expect(t.serverModifiedAt).toBeNull();
  });

  test("reads a Firestore Timestamp losslessly", () => {
    const ts = new Timestamp(12, 345_678_000);
    const t = fromFirestore("id", { serverModifiedAt: ts, modifiedAt: 1 });
    expect(t.serverModifiedAt).toBe(ts);
    expect(t.serverModifiedAt?.seconds).toBe(12);
    expect(t.serverModifiedAt?.nanoseconds).toBe(345_678_000);
  });

  test("logs and nulls a non-Timestamp serverModifiedAt (schema drift)", () => {
    const calls: unknown[][] = [];
    const original = console.error;
    console.error = (...args: unknown[]) => {
      calls.push(args);
    };
    try {
      // A number is schema drift (older client) — should log.
      const drifted = fromFirestore("id", {
        serverModifiedAt: 99,
        modifiedAt: 1,
      });
      expect(drifted.serverModifiedAt).toBeNull();
      expect(calls.length).toBe(1);
      // null is the SDK's pending-write echo — should NOT log.
      const pending = fromFirestore("id", {
        serverModifiedAt: null,
        modifiedAt: 1,
      });
      expect(pending.serverModifiedAt).toBeNull();
      expect(calls.length).toBe(1);
    } finally {
      console.error = original;
    }
  });

  test("deleted flag reads strictly true", () => {
    expect(fromFirestore("id", { deleted: true }).deleted).toBe(true);
    expect(fromFirestore("id", { deleted: 1 }).deleted).toBe(false);
    expect(fromFirestore("id", { deleted: "true" }).deleted).toBe(false);
  });
});

describe("matchesFilter", () => {
  const NOW = 1_700_000_000_000;
  const FUTURE = epochToIso(NOW + 60_000);
  const PAST = epochToIso(NOW - 60_000);

  test("ALL matches everything", () => {
    expect(matchesFilter(todo({ state: "DONE" }), "ALL", NOW)).toBe(true);
    expect(matchesFilter(todo({ snoozeUntil: FUTURE }), "ALL", NOW)).toBe(true);
    expect(matchesFilter(todo({ state: "ACTIVE" }), "ALL", NOW)).toBe(true);
  });

  test("DONE only matches DONE todos", () => {
    expect(matchesFilter(todo({ state: "DONE" }), "DONE", NOW)).toBe(true);
    expect(matchesFilter(todo({ state: "ACTIVE" }), "DONE", NOW)).toBe(false);
    expect(matchesFilter(todo({ snoozeUntil: FUTURE }), "DONE", NOW)).toBe(
      false,
    );
  });

  test("SNOOZED is a future snoozeUntil — state plays no part", () => {
    expect(matchesFilter(todo({ snoozeUntil: FUTURE }), "SNOOZED", NOW)).toBe(
      true,
    );
    expect(matchesFilter(todo({ snoozeUntil: PAST }), "SNOOZED", NOW)).toBe(
      false,
    );
  });

  test("a done todo is never snoozed, however far out its snoozeUntil", () => {
    const doneWithSnooze = todo({ state: "DONE", snoozeUntil: FUTURE });
    expect(matchesFilter(doneWithSnooze, "SNOOZED", NOW)).toBe(false);
    expect(matchesFilter(doneWithSnooze, "DONE", NOW)).toBe(true);
  });

  test("ACTIVE includes expired-snoozed but not active-snoozed", () => {
    expect(matchesFilter(todo({ snoozeUntil: PAST }), "ACTIVE", NOW)).toBe(
      true,
    );
    expect(matchesFilter(todo({ snoozeUntil: FUTURE }), "ACTIVE", NOW)).toBe(
      false,
    );
    expect(matchesFilter(todo({ state: "DONE" }), "ACTIVE", NOW)).toBe(false);
  });

  test("a legacy row corrupted to ACTIVE with a future snooze reads as snoozed", () => {
    const corrupted = todo({ state: "ACTIVE", snoozeUntil: FUTURE });
    expect(matchesFilter(corrupted, "SNOOZED", NOW)).toBe(true);
    expect(matchesFilter(corrupted, "ACTIVE", NOW)).toBe(false);
  });
});

describe("readState", () => {
  test("legacy SNOOZED reads as ACTIVE — snoozeUntil carries the snooze", () => {
    expect(readState("SNOOZED")).toBe("ACTIVE");
  });

  test("DONE survives; anything unrecognized falls back to ACTIVE", () => {
    expect(readState("DONE")).toBe("DONE");
    expect(readState("ACTIVE")).toBe("ACTIVE");
    expect(readState(undefined)).toBe("ACTIVE");
    expect(readState("nonsense")).toBe("ACTIVE");
  });
});

describe("sortForFilter", () => {
  test("ACTIVE: orders by unsnooze-else-modified key descending", () => {
    const a = todo({ id: "a", modifiedAt: 100 });
    const b = todo({ id: "b", modifiedAt: 300 });
    const c = todo({ id: "c", modifiedAt: 200 });
    const sorted = sortForFilter([a, b, c], "ACTIVE").map((t) => t.id);
    expect(sorted).toEqual(["b", "c", "a"]);
  });

  test("ACTIVE: ignores pinned (pinning floats via the grouping bucket, not the sort)", () => {
    const pinnedStale = todo({ id: "pinned", modifiedAt: 100, pinned: true });
    const unsnoozed = todo({
      id: "unsnoozed",
      modifiedAt: 50,
      snoozeUntil: epochToIso(9_999_999_999_999),
    });
    const fresh = todo({ id: "fresh", modifiedAt: 500 });
    const sorted = sortForFilter([pinnedStale, unsnoozed, fresh], "ACTIVE").map(
      (t) => t.id,
    );
    expect(sorted).toEqual(["unsnoozed", "fresh", "pinned"]);
  });

  test("SNOOZED / DONE / ALL ignore pinned", () => {
    const pinnedOld = todo({ id: "pinned", modifiedAt: 100, pinned: true });
    const fresh = todo({ id: "fresh", modifiedAt: 900 });
    expect(sortForFilter([pinnedOld, fresh], "DONE").map((t) => t.id)).toEqual([
      "fresh",
      "pinned",
    ]);
    expect(sortForFilter([pinnedOld, fresh], "ALL").map((t) => t.id)).toEqual([
      "fresh",
      "pinned",
    ]);
    const laterPinned = todo({
      id: "later",
      snoozeUntil: epochToIso(3000),
      pinned: true,
    });
    const sooner = todo({ id: "sooner", snoozeUntil: epochToIso(1000) });
    expect(
      sortForFilter([laterPinned, sooner], "SNOOZED").map((t) => t.id),
    ).toEqual(["sooner", "later"]);
  });

  test("ACTIVE: snoozeUntil (when present) overrides modifiedAt as the sort key", () => {
    const a = todo({ id: "a", modifiedAt: 1000 });
    const b = todo({
      id: "b",
      modifiedAt: 500,
      snoozeUntil: epochToIso(2000),
    });
    const sorted = sortForFilter([a, b], "ACTIVE").map((t) => t.id);
    expect(sorted).toEqual(["b", "a"]);
  });

  test("ACTIVE: ties on unsnooze time break by modifiedAt desc", () => {
    const sameUnsnooze = epochToIso(5000);
    const older = todo({
      id: "older",
      modifiedAt: 100,
      snoozeUntil: sameUnsnooze,
    });
    const newer = todo({
      id: "newer",
      modifiedAt: 200,
      snoozeUntil: sameUnsnooze,
    });
    expect(sortForFilter([older, newer], "ACTIVE").map((t) => t.id)).toEqual([
      "newer",
      "older",
    ]);
  });

  test("a moved row orders by its position, not its modify time", () => {
    const top = todo({ id: "top", modifiedAt: 300 });
    const bottom = todo({ id: "bottom", modifiedAt: 100 });
    const moved = todo({
      id: "moved",
      modifiedAt: 900,
      position: `${timeKey(200)}movedz`,
    });
    for (const filter of ["ACTIVE", "DONE", "ALL"] as const) {
      expect(
        sortForFilter([moved, bottom, top], filter).map((t) => t.id),
      ).toEqual(["top", "moved", "bottom"]);
    }
  });

  test("ACTIVE: an unsnoozed row sits at its unsnooze time whatever its position", () => {
    const woke = todo({
      id: "woke",
      snoozeUntil: epochToIso(5000),
      position: `${timeKey(10)}wokez`,
    });
    const plain = todo({ id: "plain", modifiedAt: 1000 });
    expect(sortForFilter([plain, woke], "ACTIVE").map((t) => t.id)).toEqual([
      "woke",
      "plain",
    ]);
    expect(sortForFilter([plain, woke], "ALL").map((t) => t.id)).toEqual([
      "plain",
      "woke",
    ]);
  });

  test("SNOOZED: rows snoozed to one time order by position, then modify time", () => {
    const sameTime = epochToIso(5000);
    const older = todo({ id: "older", modifiedAt: 100, snoozeUntil: sameTime });
    const newer = todo({ id: "newer", modifiedAt: 200, snoozeUntil: sameTime });
    const moved = todo({
      id: "moved",
      modifiedAt: 50,
      snoozeUntil: sameTime,
      position: `${timeKey(150)}movedz`,
    });
    const sooner = todo({ id: "sooner", snoozeUntil: epochToIso(1000) });
    expect(
      sortForFilter([older, moved, sooner, newer], "SNOOZED").map((t) => t.id),
    ).toEqual(["sooner", "newer", "moved", "older"]);
  });

  test("SNOOZED: earliest snoozeUntil first", () => {
    const later = todo({ id: "later", snoozeUntil: epochToIso(3000) });
    const sooner = todo({ id: "sooner", snoozeUntil: epochToIso(1000) });
    const sorted = sortForFilter([later, sooner], "SNOOZED").map((t) => t.id);
    expect(sorted).toEqual(["sooner", "later"]);
  });

  test("DONE/ALL: most-recent modifiedAt first", () => {
    const old = todo({ id: "old", modifiedAt: 100 });
    const fresh = todo({ id: "fresh", modifiedAt: 900 });
    expect(sortForFilter([old, fresh], "DONE").map((t) => t.id)).toEqual([
      "fresh",
      "old",
    ]);
    expect(sortForFilter([old, fresh], "ALL").map((t) => t.id)).toEqual([
      "fresh",
      "old",
    ]);
  });

  test("does not mutate input", () => {
    const input = [
      todo({ id: "a", modifiedAt: 100 }),
      todo({ id: "b", modifiedAt: 200 }),
    ];
    const snapshot = input.slice();
    sortForFilter(input, "ACTIVE");
    expect(input).toEqual(snapshot);
  });
});

describe("heldInPlace", () => {
  const wokeAt = "2026-03-01T09:00";

  test("a text edit keeps the held text and place", () => {
    const before = todo({ text: "a", modifiedAt: 100, snoozeUntil: wokeAt });
    const after = {
      ...before,
      text: "ab",
      snoozeUntil: null,
      modifiedAt: isoToEpoch(wokeAt),
    };
    expect(heldInPlace(before, before, after)).toEqual({ ...after, ...before });
  });

  test("a change that isn't to the text is taken, text aside", () => {
    const held = todo({ text: "a", modifiedAt: 100 });
    const previous = { ...held, text: "ab" };
    const pinned = { ...previous, pinned: true, modifiedAt: 900 };
    expect(heldInPlace(held, previous, pinned)).toEqual({
      ...pinned,
      text: "a",
    });
  });
});

describe("withPinToggled", () => {
  const now = 5000;

  test("an active row is promoted: pinned, marker cleared, modifiedAt bumped", () => {
    const active = todo({ state: "ACTIVE", modifiedAt: 100 });
    expect(withPinToggled(active, now)).toMatchObject({
      pinned: true,
      state: "ACTIVE",
      snoozeUntil: null,
      modifiedAt: now,
    });
  });

  test("an unsnoozed row drops its expired marker", () => {
    const unsnoozed = todo({
      snoozeUntil: epochToIso(now - 1000),
      modifiedAt: 100,
    });
    expect(withPinToggled(unsnoozed, now)).toMatchObject({
      pinned: true,
      snoozeUntil: null,
      modifiedAt: now,
    });
  });

  test("a still-snoozed row keeps its snooze time, but is touched", () => {
    const snoozed = todo({
      snoozeUntil: epochToIso(now + 1000),
      modifiedAt: 100,
    });
    expect(withPinToggled(snoozed, now)).toEqual({
      ...snoozed,
      pinned: true,
      modifiedAt: now,
    });
  });

  test("a done row keeps its state, but is touched", () => {
    const done = todo({ state: "DONE", modifiedAt: 100 });
    expect(withPinToggled(done, now)).toEqual({
      ...done,
      pinned: true,
      modifiedAt: now,
    });
  });

  test("unpinning a snoozed row likewise leaves it snoozed", () => {
    const snoozed = todo({
      snoozeUntil: epochToIso(now + 1000),
      modifiedAt: 100,
      pinned: true,
    });
    expect(withPinToggled(snoozed, now)).toEqual({
      ...snoozed,
      pinned: false,
      modifiedAt: now,
    });
  });

  test("the snooze-ordered list is unmoved by the touch", () => {
    const early = todo({
      id: "early",
      snoozeUntil: epochToIso(now + 1000),
      modifiedAt: 100,
    });
    const late = todo({
      id: "late",
      snoozeUntil: epochToIso(now + 2000),
      modifiedAt: 200,
    });
    const sorted = sortForFilter(
      [withPinToggled(late, now), early],
      "SNOOZED",
    ).map((t) => t.id);
    expect(sorted).toEqual(["early", "late"]);
  });
});

describe("rankBySearch", () => {
  test("empty query returns all items unchanged", () => {
    const items = [todo({ id: "a" }), todo({ id: "b" })];
    expect(rankBySearch(items, "").map((t) => t.id)).toEqual(["a", "b"]);
    expect(rankBySearch(items, "   ").map((t) => t.id)).toEqual(["a", "b"]);
  });

  test("matches prefix on word boundary, ignores mid-word", () => {
    const hit = todo({ id: "hit", text: "email reply" });
    const miss = todo({ id: "miss", text: "female review" });
    expect(rankBySearch([hit, miss], "mail").map((t) => t.id)).toEqual([]);
    expect(rankBySearch([hit, miss], "em").map((t) => t.id)).toEqual(["hit"]);
  });

  test("higher word-match count ranks higher", () => {
    const two = todo({ id: "two", text: "buy milk and bread" });
    const one = todo({ id: "one", text: "buy coffee" });
    expect(rankBySearch([one, two], "buy milk").map((t) => t.id)).toEqual([
      "two",
      "one",
    ]);
  });

  test("escapes regex metacharacters in the query", () => {
    // The word-boundary anchor only starts at a word char, so we test the
    // escape with a digit-leading query; an unescaped `.` would otherwise
    // match any char and pull in unrelated rows.
    const hit = todo({ id: "hit", text: "price is $5.99 today" });
    const miss = todo({ id: "miss", text: "code 5x99" });
    expect(rankBySearch([hit, miss], "5.99").map((x) => x.id)).toEqual(["hit"]);
  });

  test("matches a word starting with a symbol, only at a word start", () => {
    const tagged = todo({ id: "tagged", text: "fix the build #work" });
    const inside = todo({ id: "inside", text: "learn C#work" });
    expect(rankBySearch([tagged, inside], "#work").map((x) => x.id)).toEqual([
      "tagged",
    ]);
  });

  test("matches words inside inline-style markers", () => {
    const italic = todo({ id: "italic", text: "buy _milk_" });
    const bold = todo({ id: "bold", text: "buy *milk*" });
    expect(rankBySearch([italic, bold], "milk").map((x) => x.id)).toEqual([
      "italic",
      "bold",
    ]);
  });
});

const MONDAYS: Repeat = {
  every: 1,
  unit: "week",
  weekday: 1,
  monthDay: 1,
  at: "07:00",
  anchor: "2026-10-19",
};

describe("repeat fields on the wire", () => {
  test("round trip through Firestore fields", () => {
    const t = todo({
      repeat: MONDAYS,
      repeatSpawned: true,
      occurrence: "2026-10-19T07:00:00",
    });
    const back = fromFirestore(t.id, toFirestoreFields(t));
    expect(back.repeat).toEqual(MONDAYS);
    expect(back.repeatSpawned).toBe(true);
    expect(back.occurrence).toBe("2026-10-19T07:00:00");
  });

  test("missing or malformed fields read as a one-off", () => {
    const back = fromFirestore("x", {
      repeat: { every: 9 },
      repeatSpawned: "yes",
      occurrence: 12,
    });
    expect(back.repeat).toBeNull();
    expect(back.repeatSpawned).toBe(false);
    expect(back.occurrence).toBeNull();
    expect(fromFirestore("y", {}).repeat).toBeNull();
  });
});

describe("withDone", () => {
  // Wednesday 2026-10-21 10:00 local.
  const now = new Date(2026, 9, 21, 10, 0, 0).getTime();

  test("a one-off makes nothing", () => {
    const { done, spawned } = withDone(todo({ id: "a" }), now, "b");
    expect(done.state).toBe("DONE");
    expect(done.modifiedAt).toBe(now);
    expect(done.repeatSpawned).toBe(false);
    expect(spawned).toBeNull();
  });

  test("a repeating todo makes its next copy", () => {
    const original = todo({
      id: "a",
      text: "Take out recycling",
      pinned: true,
      repeat: MONDAYS,
      snoozeUntil: "2026-10-19T07:00:00",
      occurrence: "2026-10-19T07:00:00",
      position: "abc",
      createdAt: 1,
    });
    const { done, spawned } = withDone(original, now, "b");
    expect(done).toEqual({
      ...original,
      state: "DONE",
      snoozeUntil: null,
      position: null,
      modifiedAt: now,
      repeatSpawned: true,
    });
    expect(spawned).toEqual({
      id: "b",
      text: "Take out recycling",
      state: "ACTIVE",
      createdAt: now,
      modifiedAt: now,
      serverModifiedAt: null,
      snoozeUntil: "2026-10-26T07:00:00",
      pinned: true,
      position: null,
      deleted: false,
      repeat: MONDAYS,
      repeatSpawned: false,
      occurrence: "2026-10-26T07:00:00",
    });
  });

  test("done early counts from the occurrence, not now", () => {
    const original = todo({
      repeat: MONDAYS,
      occurrence: "2026-10-26T07:00:00",
      snoozeUntil: "2026-10-26T07:00:00",
    });
    const { spawned } = withDone(original, now, "b");
    expect(spawned?.occurrence).toBe("2026-11-02T07:00:00");
  });

  test("a todo that already made its copy makes nothing", () => {
    const original = todo({ repeat: MONDAYS, repeatSpawned: true });
    const { done, spawned } = withDone(original, now, "b");
    expect(spawned).toBeNull();
    expect(done.repeatSpawned).toBe(true);
    expect(done.repeat).toEqual(MONDAYS);
  });
});

describe("withReactivated", () => {
  const now = new Date(2026, 9, 21, 10, 0, 0).getTime();

  test("unsnoozing stops the repeat", () => {
    const snoozed = todo({
      repeat: MONDAYS,
      snoozeUntil: "2026-10-26T07:00:00",
      occurrence: "2026-10-26T07:00:00",
    });
    const back = withReactivated(snoozed, now);
    expect(back.snoozeUntil).toBeNull();
    expect(back.repeat).toBeNull();
    expect(back.repeatSpawned).toBe(false);
    expect(back.occurrence).toBeNull();
  });

  test("restoring a done todo keeps the repeat and its spawned bit", () => {
    const done = todo({ state: "DONE", repeat: MONDAYS, repeatSpawned: true });
    const back = withReactivated(done, now);
    expect(back.state).toBe("ACTIVE");
    expect(back.repeat).toEqual(MONDAYS);
    expect(back.repeatSpawned).toBe(true);
  });
});

describe("withRepeat", () => {
  test("anchors the rule and leaves snooze, place and modify time alone", () => {
    const now = new Date(2026, 9, 21, 10, 0, 0).getTime();
    const original = todo({
      snoozeUntil: "2026-10-22T09:00:00",
      position: "abc",
      occurrence: "2026-10-20T07:00:00",
      repeatSpawned: true,
    });
    const { anchor: _anchor, ...draft } = MONDAYS;
    const updated = withRepeat(original, draft, now);
    expect(updated).toEqual({
      ...original,
      repeat: { ...MONDAYS, anchor: "2026-10-26" },
    });
  });
});

describe("todos on an email", () => {
  const latrDoc = {
    id: "latr-1",
    data: () => ({ text: "milk", state: "ACTIVE", deleted: false }),
  };
  const emailDoc = {
    id: "thread1",
    data: () => ({ threadId: "thread1", text: "reply", deleted: false }),
  };

  test("a doc with a threadId is an email's todo", () => {
    expect(isEmailTodo(emailDoc.data())).toBe(true);
    expect(isEmailTodo(latrDoc.data())).toBe(false);
    expect(isEmailTodo({ threadId: null })).toBe(false);
  });

  test("reading docs leaves out todos on an email", () => {
    expect(todosFromDocs([latrDoc, emailDoc]).map((t) => t.id)).toEqual([
      "latr-1",
    ]);
  });
});

describe("reuseTodos", () => {
  const rule: Repeat = {
    every: 1,
    unit: "day",
    weekday: 1,
    monthDay: 1,
    at: "09:00",
    anchor: "2026-10-20",
  };
  const read = (seconds: number | null): Todo[] => [
    {
      ...todo({ id: "a" }),
      serverModifiedAt: seconds === null ? null : new Timestamp(seconds, 5),
      repeat: { ...rule },
    },
    todo({ id: "b", text: "two" }),
  ];

  test("the same todos read again are the same array", () => {
    const before = read(1);
    expect(reuseTodos(before, read(1))).toBe(before);
  });

  test("only a changed todo is a new object, its server time included", () => {
    const before = read(null);
    const after = reuseTodos(before, read(2));
    expect(after).not.toBe(before);
    expect(after[0]).not.toBe(before[0]);
    expect(after[0]?.serverModifiedAt?.seconds).toBe(2);
    expect(after[1]).toBe(before[1]);
  });

  test("a changed rule, a new order and a removal all show", () => {
    const before = read(1);
    const [first, second] = read(1);
    if (!first || !second) throw new Error("expected two todos");
    const changed = { ...first, repeat: { ...rule, every: 2 } };
    expect(reuseTodos(before, [changed, second])[0]).toBe(changed);
    expect(reuseTodos(before, [second, first])).toEqual([second, first]);
    expect(reuseTodos(before, [first])).toEqual([first]);
  });
});

test("local times are written with seconds, whatever an older build saved", () => {
  const written = (value: string | null) => {
    const fields = toFirestoreFields({
      ...todo({ snoozeUntil: value }),
      occurrence: value,
    });
    expect(fields.occurrence).toBe(fields.snoozeUntil);
    return fields.snoozeUntil;
  };
  expect(written("2026-11-19T09:00")).toBe("2026-11-19T09:00:00");
  expect(written("2026-11-19T09:00:05.123")).toBe("2026-11-19T09:00:05");
  // A time the clocks skip stays as saved.
  expect(written("2026-03-08T02:30:00")).toBe("2026-03-08T02:30:00");
  expect(written("soon")).toBeNull();
  expect(written(null)).toBeNull();
});
