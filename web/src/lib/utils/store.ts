import type { SnoozeUndo } from "./snooze-stats-store";
import type { Todo, View } from "./todo";

// Most-recent-wins undo: "delete" restores via re-insert, the others via update.
export const UNDO_MS = 5000;

export type UndoKind = "delete" | "snooze" | "complete" | "pin";
export type UndoEntry = {
  kind: UndoKind;
  todos: Todo[];
  // Only set for "snooze": the learned-suggestion credit this pick added, so undo can retract it.
  snoozeUndo?: SnoozeUndo;
  // Only set for "complete" of repeating todos: the next copies it made, which undo deletes.
  spawned?: Todo[];
};

/** What undoing `entry` writes: rows saved back as they were, unless deleted since (`isLive` says), copies deleted, deleted rows re-inserted. */
export function undoWrites(
  entry: UndoEntry,
  isLive: (id: string) => boolean,
): {
  put: Todo[];
  remove: Todo[];
  restore: Todo[];
} {
  if (entry.kind === "delete") {
    return { put: [], remove: [], restore: entry.todos };
  } else {
    return {
      put: entry.todos.filter((todo) => isLive(todo.id)),
      remove: entry.spawned ?? [],
      restore: [],
    };
  }
}

export type UiState = {
  filter: View;
  search: string;
  focusId: string | null;
  lastUndo: UndoEntry | null;
  undoExpiresAt: number | null;
};

export type UiAction =
  | { type: "setFilter"; filter: View }
  | { type: "setSearch"; search: string }
  | { type: "setFocus"; id: string | null }
  | { type: "setUndo"; entry: UndoEntry }
  | { type: "clearUndo" };

export const initialUi: UiState = {
  filter: "ACTIVE",
  search: "",
  focusId: null,
  lastUndo: null,
  undoExpiresAt: null,
};

export function uiReducer(state: UiState, action: UiAction): UiState {
  switch (action.type) {
    case "setFilter":
      if (state.filter === action.filter) return state;
      return {
        ...state,
        filter: action.filter,
        focusId: null,
        lastUndo: null,
        undoExpiresAt: null,
      };
    case "setSearch":
      if (state.search === action.search) return state;
      return { ...state, search: action.search };
    case "setFocus":
      if (state.focusId === action.id) return state;
      return { ...state, focusId: action.id };
    case "setUndo":
      return {
        ...state,
        lastUndo: action.entry,
        undoExpiresAt: Date.now() + UNDO_MS,
      };
    case "clearUndo":
      if (state.lastUndo === null && state.undoExpiresAt === null) return state;
      return { ...state, lastUndo: null, undoExpiresAt: null };
  }
}
