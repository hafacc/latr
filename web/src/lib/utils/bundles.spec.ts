import { describe, expect, test } from "bun:test";
import { readFileSync } from "node:fs";
import { bundleLine } from "./bundles";
import { type Bucket, groupForFilter } from "./group";
import { tagKey } from "./tags";
import { type Filter, isoToEpoch, newTodo, type Todo } from "./todo";

type FixtureTodo = {
  id: string;
  text: string;
  modified: string;
  pinned?: boolean;
  done?: boolean;
  snoozeUntil?: string;
};

const fixtures = JSON.parse(
  readFileSync(
    new URL("../../../../testdata/bundle-fixtures.json", import.meta.url),
    "utf8",
  ),
) as {
  now: string;
  groups: {
    name: string;
    filter: Filter;
    todos: FixtureTodo[];
    sections: { key: string; title: string; entries: string[] }[];
  }[];
  keys: { name: string; in: string; key: string }[];
  line: { name: string; texts: string[]; expect: string }[];
};

function todo(fields: FixtureTodo): Todo {
  return {
    ...newTodo(fields.text),
    id: fields.id,
    modifiedAt: isoToEpoch(fields.modified),
    state: fields.done ? "DONE" : "ACTIVE",
    pinned: fields.pinned ?? false,
    snoozeUntil: fields.snoozeUntil ?? null,
  };
}

function shown(buckets: Bucket[]) {
  return buckets.map((bucket) => ({
    key: bucket.key,
    title: bucket.label,
    entries: bucket.entries.map((entry) =>
      entry.kind === "todo"
        ? entry.todo.id
        : `${entry.key}=${entry.name}[${entry.todos.map((each) => each.id).join(",")}]`,
    ),
  }));
}

describe("shared bundle fixtures (must match Android)", () => {
  const now = isoToEpoch(fixtures.now);
  for (const c of fixtures.groups) {
    test(c.name, () => {
      const buckets = groupForFilter(c.todos.map(todo), c.filter, now);
      expect(shown(buckets)).toEqual(c.sections);
      for (const bucket of buckets) {
        expect(bucket.todos).toEqual(
          bucket.entries.flatMap((entry) =>
            entry.kind === "todo" ? [entry.todo] : entry.todos,
          ),
        );
      }
    });
  }
  for (const c of fixtures.keys) {
    test(`tagKey: ${c.name}`, () => {
      expect(tagKey(c.in)).toBe(c.key);
    });
  }
  for (const c of fixtures.line) {
    test(`bundleLine: ${c.name}`, () => {
      expect(bundleLine(c.texts)).toBe(c.expect);
    });
  }
});
