import { describe, expect, test } from "bun:test";
import { readFileSync } from "node:fs";
import type { Todo } from "./todo";
import { erasedTodo, todoEditEnded, undoneTodo } from "./typing";

type Stored = Readonly<Record<string, unknown>>;

const fixtures = JSON.parse(
  readFileSync(
    new URL("../../../../testdata/todo-typing-fixtures.json", import.meta.url),
    "utf8",
  ),
) as {
  zone: string;
  base: Stored;
  undo: {
    name: string;
    before: Stored;
    current: Stored | null;
    now: number;
    out: Stored;
  }[];
  ended: {
    name: string;
    todo: Stored;
    startText: string | null;
    now: number;
    out: Stored;
  }[];
};

function todo(fields: Stored): Todo {
  return { ...fixtures.base, serverModifiedAt: null, ...fields } as Todo;
}

test("runs in the fixtures' zone", () => {
  expect(Intl.DateTimeFormat().resolvedOptions().timeZone).toBe(fixtures.zone);
});

describe("undoneTodo", () => {
  for (const fixture of fixtures.undo) {
    test(fixture.name, () => {
      const current =
        fixture.current === null ? undefined : todo(fixture.current);
      expect(undoneTodo(todo(fixture.before), current, fixture.now)).toEqual(
        todo(fixture.out),
      );
    });
  }
});

describe("todoEditEnded", () => {
  for (const fixture of fixtures.ended) {
    test(fixture.name, () => {
      expect(
        todoEditEnded(todo(fixture.todo), fixture.startText, fixture.now),
      ).toEqual(todo(fixture.out));
    });
  }
});

test("undo of erasing a todo brings back its text from before the edit", () => {
  const saved = todo({ text: "B" });
  expect(erasedTodo(saved, "Buy milk")).toEqual(todo({ text: "Buy milk" }));
  expect(erasedTodo(saved, null)).toBe(saved);
  expect(erasedTodo(saved, " ")).toBe(saved);
});
