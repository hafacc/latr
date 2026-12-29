import { describe, expect, test } from "bun:test";
import {
  fromWire,
  globalPickCounts,
  SHARED_SETS_FIELD,
  sharedFromWire,
  toWire,
  voteDeltas,
} from "./snooze-stats-wire";
import { commit, emptyPartition, rankDeep } from "./snooze-suggest";

const t = 1790092800000;

describe("snooze stats saved on this device", () => {
  test("a partition round-trips", () => {
    const saved = {
      v: 2,
      sets: { "D1@0900__Wd4@0900": { c: 1.5, t } },
      tod: { "0900": { c: 2, t } },
      lastCustom: { target: 1790190000000, at: t },
      picks: { "1": 3 },
    };
    expect(toWire(fromWire("device-a", saved))).toEqual(saved);
  });

  test("missing fields default and unknown fields are ignored", () => {
    expect(toWire(fromWire("device-a", { deviceId: "abc" }))).toEqual({
      v: 2,
      sets: {},
      tod: {},
      lastCustom: null,
      picks: {},
    });
  });

  test("sets saved without a version are read as saved", () => {
    const sets = { "D1@0800__Wd4@0800": { c: 3, t } };
    expect(fromWire("device-a", { sets }).sets).toEqual(sets);
  });

  test("malformed entries and old key shapes are dropped", () => {
    const parsed = fromWire("device-a", {
      v: 2,
      sets: {
        "D1@0900": { c: "1", t },
        "D2@0900": { c: null, t },
        "D3@0900": { c: 2, t },
        D1_morning: { c: 1, t },
        "D4@0907": { c: 1, t },
        "D07@0900": { c: 1, t },
        D0_h13: { c: 1, t },
        "Dom31@0900": { c: 1, t },
        "Dom32@0900": { c: 1, t },
        "DomL3@0900": { c: 1, t },
        "DomL4@0900": { c: 1, t },
      },
      tod: {
        morning: { c: 1, t },
        "2400": { c: 1, t },
        "0900": { c: "1", t },
        "1000": { c: 1 },
        "2130": { c: 1, t },
      },
      lastCustom: { target: 1790190000000 },
      picks: { "1": 3, none: 7, "21": 1, "01": 1, "2": 1.5, "3": -1, "5": "2" },
    });
    expect(Object.keys(parsed.sets).sort()).toEqual([
      "D3@0900",
      "Dom31@0900",
      "DomL3@0900",
    ]);
    expect(Object.keys(parsed.tod)).toEqual(["2130"]);
    expect(parsed.lastCustom).toBeNull();
    expect(parsed.picks).toEqual({ "1": 3, none: 7 });
  });

  test("the device id is the path, not a field", () => {
    const wire = toWire(emptyPartition("device-a"));
    expect(Object.keys(wire).sort()).toEqual([
      "lastCustom",
      "picks",
      "sets",
      "tod",
      "v",
    ]);
    expect(wire.lastCustom).toBeNull();
  });

  test("garbage input parses to an empty partition", () => {
    expect(fromWire("device-a", null)).toEqual(emptyPartition("device-a"));
    expect(fromWire("device-a", "x")).toEqual(emptyPartition("device-a"));
  });
});

describe("globalPickCounts", () => {
  test("none first, then ranks 1..20, missing as 0", () => {
    const counts = globalPickCounts({ none: 4, "1": 7, "20": 2, key: "1" });
    expect(counts).toHaveLength(21);
    expect(counts[0]).toBe(4);
    expect(counts[1]).toBe(7);
    expect(counts[2]).toBe(0);
    expect(counts[20]).toBe(2);
  });

  test("a missing doc is all zeros", () => {
    expect(globalPickCounts(undefined)).toEqual(Array(21).fill(0));
  });
});

describe("shared counts", () => {
  const at = new Date(2026, 8, 22, 10, 0).getTime();
  const day = 24 * 60 * 60 * 1000;
  let block = emptyPartition("d");
  block = commit(block, at, at + day, "custom").next;
  block = commit(block, at + day, at + 3 * day, "custom").next;
  block = commit(block, at + 2 * day, at + 40 * day, "custom").next;

  test("counts saved scaled rank the same as the block they came from", () => {
    const deltas = voteDeltas(emptyPartition("d"), block);
    const shared = sharedFromWire({
      [SHARED_SETS_FIELD]: deltas.sets,
      tod: deltas.tod,
    });
    const now = at + 30 * day;
    const strip = (rows: ReturnType<typeof rankDeep>) =>
      rows.map((row) => [row.keyId, row.time, row.score.toFixed(9)]);
    expect(strip(rankDeep([shared], now))).toEqual(
      strip(rankDeep([block], now)),
    );
  });

  test("counts at or below zero and malformed ids are dropped", () => {
    const shared = sharedFromWire({
      [SHARED_SETS_FIELD]: {
        "D0@0900": 2,
        "D0@1000": 0,
        "D0@1100": -1,
        bogus: 3,
      },
      tod: { "0900": 1, "0901": 1 },
    });
    expect(Object.keys(shared.sets)).toEqual(["D0@0900"]);
    expect(Object.keys(shared.tod)).toEqual(["0900"]);
  });

  test("set counts under sets are not read", () => {
    const shared = sharedFromWire({ sets: { "D0@0900": 2 } });
    expect(shared.sets).toEqual({});
  });
});
