import { describe, expect, test } from "bun:test";
import { readFileSync } from "node:fs";
import {
  futureSection,
  pastSection,
  pastSectionBounds,
  sectionize,
} from "./sections";
import { isoToEpoch } from "./todo";

type Case = {
  name?: string;
  now: string;
  date: string;
  key: string;
  title: string;
};

const fixtures = JSON.parse(
  readFileSync(
    new URL("../../../../testdata/section-fixtures.json", import.meta.url),
    "utf8",
  ),
) as { past: Case[]; future: Case[] };

describe("shared section fixtures (must match Android)", () => {
  for (const [kind, section] of [
    ["past", pastSection],
    ["future", futureSection],
  ] as const) {
    for (const c of fixtures[kind]) {
      test(`${kind}: ${c.name ?? `${c.date} from ${c.now}`}`, () => {
        expect(section(isoToEpoch(c.date), isoToEpoch(c.now))).toEqual({
          key: c.key,
          title: c.title,
        });
      });
    }
  }
});

describe("pastSectionBounds", () => {
  test("every past fixture date lies inside its section's bounds", () => {
    for (const c of fixtures.past) {
      const now = isoToEpoch(c.now);
      const date = isoToEpoch(c.date);
      if (date > now) continue;
      const { floor, ceiling } = pastSectionBounds(c.key, now);
      expect(date).toBeGreaterThanOrEqual(floor);
      if (ceiling !== null) expect(date).toBeLessThan(ceiling);
    }
  });

  test("last month stops where this week starts", () => {
    const now = isoToEpoch("2026-12-02T10:00:00");
    expect(pastSectionBounds("month:2026-11", now)).toEqual({
      floor: isoToEpoch("2026-11-01T00:00:00"),
      ceiling: isoToEpoch("2026-11-29T00:00:00"),
    });
  });
});

test("sectionize keeps order and joins runs under one heading", () => {
  const head = (word: string) => ({ key: word[0] ?? "", title: word[0] ?? "" });
  expect(
    sectionize(["apple", "avocado", "banana"], head).map((section) => [
      section.key,
      section.items,
    ]),
  ).toEqual([
    ["a", ["apple", "avocado"]],
    ["b", ["banana"]],
  ]);
});
