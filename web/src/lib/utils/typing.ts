// Undo and the end of an edit; Android's util/Typing.kt is the same. Both run
// testdata/todo-typing-fixtures.json.

import { matchesFilter, type Todo, withText } from "./todo";

/**
 * What undoing an action writes back for a todo: `before`, as it was, keeping text typed into
 * `current` since unless it is blank; a todo no longer live (deleted) comes back as it was.
 */
export function undoneTodo(
  before: Todo,
  current: Todo | undefined,
  now: number,
): Todo {
  if (
    current === undefined ||
    current.text === before.text ||
    current.text.trim() === ""
  ) {
    return before;
  } else {
    return withText(before, current.text, now);
  }
}

/**
 * What undo brings back for a todo deleted as its edit ended with its text erased: `saved`, the
 * todo as it stands, with the text from when editing began (`startText`; null or blank for one new
 * in this edit, which keeps its last saved text). Backspacing saves ever shorter text on the way.
 */
export function erasedTodo(saved: Todo, startText: string | null): Todo {
  if (startText === null || startText.trim() === "") {
    return saved;
  } else {
    return { ...saved, text: startText };
  }
}

/**
 * The todo as editing it ends at `now`, its text `startText` when editing began (null for one new
 * in this edit). Changed text stamps `modifiedAt` and drops a place set by a move, so the row takes
 * its new place once, as editing ends; a row that woke from a snooze leaves the snooze behind.
 * Saves made while typing change only the text ({@link withText}), so the row holds its place.
 */
export function todoEditEnded(
  todo: Todo,
  startText: string | null,
  now: number,
): Todo {
  if (startText === null || todo.text === startText) {
    return todo;
  } else {
    const woke =
      matchesFilter(todo, "ACTIVE", now) && todo.snoozeUntil !== null;
    return {
      ...todo,
      modifiedAt: now,
      position: null,
      snoozeUntil: woke ? null : todo.snoozeUntil,
    };
  }
}
