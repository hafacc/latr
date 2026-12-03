import { createContext } from "svelte";
import type { TagOffer } from "../components/text-editor";
import type { RepeatDraft } from "./repeat";
import type { DevicePartition, SnoozeSource } from "./snooze-suggest";
import {
  lastRow as computeLastRow,
  quickTimes as computeQuickTimes,
  pickLogKey,
  rankDeep,
  shownRows,
} from "./snooze-suggest";
import {
  initialUi,
  type UiAction,
  type UiState,
  uiReducer,
  undoWrites,
} from "./store";
import { TodoStoreHolder } from "./store-holder";
import { countTags } from "./tags";
import {
  epochToIso,
  type Filter,
  isoToEpoch,
  newTodo,
  type Todo,
  withDone,
  withPinToggled,
  withReactivated,
  withRepeat,
  withText,
} from "./todo";
import { erasedTodo, todoEditEnded, undoneTodo } from "./typing";

const MAX_NOW_STALENESS_MS = 5 * 60 * 1000;

type EditStart = { id: string; text: string | null };

/** The todo list and everything the screens share about it; made once in the root layout. */
export class AppState {
  readonly holder = new TodoStoreHolder();
  hydrated = $state(false);
  // Nothing writes to a todo when its snooze lapses, so this has to advance itself.
  now = $state(Date.now());
  todos = $state.raw<Todo[]>([]);
  syncing = $state(false);
  // The bar above a phone's keyboard shows these while a tag is typed.
  tagOffer = $state.raw<TagOffer | null>(null);

  /** Show an editor's tag offer, or clear it if `previous` (its last one) is still showing. */
  offerTags = (offer: TagOffer | null, previous: TagOffer | null): void => {
    if (offer || this.tagOffer === previous) this.tagOffer = offer;
  };
  // Every tag in use, for completing one as it's typed.
  readonly tagCounts = $derived(countTags(this.todos.map((todo) => todo.text)));
  snoozePickLog = $state(false);
  #ui = $state.raw<UiState>(initialUi);
  // The todo being edited and its text as editing began.
  #editStart: EditStart | null = null;
  // Todos whose editor holds blank text, which is never saved; ending the edit deletes them.
  #blankDrafts = new Set<string>();
  #partitions = $state.raw<DevicePartition[]>([]);
  #deepRows = $derived(rankDeep(this.#partitions, this.now));
  readonly snoozeRows = $derived(shownRows(this.#deepRows));
  readonly snoozeLastRow = $derived(
    computeLastRow(this.#partitions, this.now, this.snoozeRows),
  );
  readonly snoozeQuickTimes = $derived(
    computeQuickTimes(this.#partitions, this.now),
  );

  constructor() {
    const { holder } = this;

    $effect(() => {
      const readTodos = () => {
        this.todos = holder.getStore().getTodos();
        this.syncing = holder.getStore().isSyncing();
      };
      const readStats = () => {
        this.#partitions = holder.snoozeStats.getPartitions();
        this.snoozePickLog = holder.snoozeStats.getPickLog();
      };
      holder.setup();
      const unsubTodos = holder.subscribe(readTodos);
      const unsubStats = holder.snoozeStats.subscribe(readStats);
      holder.hydrate();
      readTodos();
      readStats();
      this.hydrated = true;
      return () => {
        unsubTodos();
        unsubStats();
        holder.dispose();
      };
    });

    // Auto-expire the undo window.
    $effect(() => {
      const expiresAt = this.undoExpiresAt;
      if (!expiresAt) return;
      const id = setTimeout(
        () => this.#dispatch({ type: "clearUndo" }),
        Math.max(0, expiresAt - Date.now()),
      );
      return () => clearTimeout(id);
    });

    // Wake at the soonest snooze so its row moves itself out of Snoozed.
    $effect(() => {
      let nextExpiry = Number.POSITIVE_INFINITY;
      for (const t of this.todos) {
        if (t.state === "DONE" || !t.snoozeUntil) continue;
        const at = isoToEpoch(t.snoozeUntil);
        if (at > this.now && at < nextExpiry) nextExpiry = at;
      }
      const wakeAt = Math.min(nextExpiry, Date.now() + MAX_NOW_STALENESS_MS);
      const id = setTimeout(
        () => this.refreshNow(),
        Math.max(100, wakeAt - Date.now()),
      );
      return () => clearTimeout(id);
    });
  }

  get filter(): Filter {
    return this.#ui.filter;
  }
  get search(): string {
    return this.#ui.search;
  }
  get focusId(): string | null {
    return this.#ui.focusId;
  }
  get lastUndo(): UiState["lastUndo"] {
    return this.#ui.lastUndo;
  }
  get undoExpiresAt(): number | null {
    return this.#ui.undoExpiresAt;
  }

  #dispatch(action: UiAction): void {
    const previous = this.#ui.focusId;
    this.#ui = uiReducer(this.#ui, action);
    const next = this.#ui.focusId;
    if (previous !== next) this.#focusMoved(previous, next);
  }

  /**
   * Every way of leaving a todo's text (a tap away, Enter, Escape, another todo, a filter change)
   * moves focus, so its edit ends here: changed text stamps its time once ({@link todoEditEnded}),
   * and the row moves only now.
   */
  #focusMoved(previous: string | null, next: string | null): void {
    const start = this.#editStart;
    this.#editStart =
      next === null ? null : { id: next, text: this.#find(next)?.text ?? null };
    if (previous === null) return;
    // Its blank text was never saved, so it ends as a delete, as it stands.
    if (this.#blankDrafts.has(previous)) {
      this.#deleteBlank(previous, start);
      return;
    }
    const current = this.#find(previous);
    if (!current) return;
    const startText = start?.id === previous ? start.text : null;
    const ended = todoEditEnded(current, startText, Date.now());
    if (ended !== current) void this.holder.getStore().update(ended);
  }

  #find(id: string): Todo | undefined {
    return this.holder
      .getStore()
      .getTodos()
      .find((t) => t.id === id);
  }

  refreshNow = (): void => {
    this.now = Date.now();
  };

  setSnoozePickLog = (enabled: boolean): void => {
    this.holder.snoozeStats.setPickLog(enabled);
  };

  create = (text = ""): Todo => {
    const todo = { ...newTodo(), text };
    void this.holder.getStore().insert(todo);
    this.#dispatch({ type: "setFocus", id: todo.id });
    this.#dispatch({ type: "clearUndo" });
    return todo;
  };

  /** Saves typed text, unless it is blank; the row keeps its place until the edit ends. */
  edit = (id: string, text: string): void => {
    if (text.trim() === "") this.#blankDrafts.add(id);
    else this.#blankDrafts.delete(id);
    const existing = this.#find(id);
    if (!existing || existing.text === text || text.trim() === "") return;
    void this.holder.getStore().update(withText(existing, text, Date.now()));
  };

  markDone = (id: string): void => {
    const existing = this.#find(id);
    if (!existing) return;
    const { done, spawned } = withDone(
      existing,
      Date.now(),
      crypto.randomUUID(),
    );
    const store = this.holder.getStore();
    if (spawned) void store.apply([done, spawned], []);
    else void store.update(done);
    this.#dispatch({ type: "setFocus", id: null });
    this.#dispatch({
      type: "setUndo",
      entry: {
        kind: "complete",
        todos: [existing],
        ...(spawned ? { spawned } : {}),
      },
    });
  };

  // Clears snoozeUntil too — it's the only marker, so a lingering one re-snoozes the row.
  reactivate = (id: string): void => {
    const existing = this.#find(id);
    if (!existing) return;
    void this.holder.getStore().update(withReactivated(existing, Date.now()));
  };

  setRepeat = (id: string, draft: RepeatDraft): void => {
    const existing = this.#find(id);
    if (!existing) return;
    void this.holder.getStore().update(withRepeat(existing, draft, Date.now()));
  };

  /** False (and nothing written) when `epoch` is no longer in the future. */
  snooze = (
    id: string,
    epoch: number,
    source: SnoozeSource,
    pickedKey?: string,
  ): boolean => {
    const existing = this.#find(id);
    if (!existing) return false;
    // Rows are computed against a `now` that can lag; refresh it so the stale row re-resolves.
    if (epoch <= Date.now()) {
      this.refreshNow();
      return false;
    }
    const deepRows = this.#deepRows;
    void this.holder.getStore().update({
      ...existing,
      snoozeUntil: epochToIso(epoch),
      position: null,
      modifiedAt: Date.now(),
    });
    const snoozeUndo = this.holder.snoozeStats.commit(
      Date.now(),
      epoch,
      source,
      pickedKey ?? null,
      pickLogKey(deepRows, epoch),
    );
    // Buffer the pre-snooze snapshot so undo restores its prior sort position.
    this.#dispatch({
      type: "setUndo",
      entry: { kind: "snooze", todos: [existing], snoozeUndo },
    });
    return true;
  };

  togglePinned = (id: string): void => {
    const existing = this.#find(id);
    if (!existing) return;
    void this.holder.getStore().update(withPinToggled(existing, Date.now()));
  };

  /** Saves a row as [planMove] left it. */
  move = (moved: Todo): void => {
    const existing = this.#find(moved.id);
    if (!existing) return;
    void this.holder.getStore().update(moved);
    this.#dispatch({ type: "setFocus", id: null });
    this.#dispatch({
      type: "setUndo",
      entry: { kind: "move", todos: [existing] },
    });
  };

  remove = (id: string): void => {
    const existing = this.#find(id);
    if (!existing) return;
    void this.holder.getStore().delete(existing);
    this.#dispatch({ type: "setFocus", id: null });
  };

  removeUndoable = (id: string): void => {
    const existing = this.#find(id);
    if (!existing) return;
    void this.holder.getStore().delete(existing);
    this.#dispatch({ type: "setFocus", id: null });
    this.#dispatch({
      type: "setUndo",
      entry: { kind: "delete", todos: [existing] },
    });
  };

  clearAllDone = (): void => {
    void (async () => {
      const cleared = await this.holder.getStore().clearAllDone();
      if (cleared.length > 0) {
        this.#dispatch({
          type: "setUndo",
          entry: { kind: "delete", todos: cleared },
        });
      }
    })();
  };

  undo = (): void => {
    const entry = this.lastUndo;
    if (!entry || entry.todos.length === 0) return;
    const store = this.holder.getStore();
    const now = Date.now();
    const writes = undoWrites(entry);
    const { remove, restore } = writes;
    // Text typed since the action stays.
    const put = writes.put.map((prior) =>
      undoneTodo(prior, this.#find(prior.id), now),
    );
    if (restore.length > 0) void store.restoreMany(restore);
    if (remove.length > 0) void store.apply(put, remove);
    else for (const prior of put) void store.update(prior);
    if (entry.kind === "snooze" && entry.snoozeUndo) {
      this.holder.snoozeStats.undo(entry.snoozeUndo);
    }
    this.#dispatch({ type: "clearUndo" });
  };

  setFilter = (filter: Filter): void => {
    this.#dispatch({ type: "setFilter", filter });
  };

  setSearch = (search: string): void => {
    this.#dispatch({ type: "setSearch", search });
  };

  setFocus = (id: string | null): void => {
    this.caretHint = null;
    this.#dispatch({ type: "setFocus", id });
  };

  /** Where the caret goes in a row focused by the up/down arrows; read once by that row. */
  caretHint: { id: string; x: number; edge: "first" | "last" } | null = null;

  /** Focus a row from the up/down arrows, its caret at viewport x on its first or last line. */
  focusFromArrow = (id: string, x: number, edge: "first" | "last"): void => {
    this.setFocus(id);
    this.caretHint = { id, x, edge };
  };

  /** Delete a todo whose editor closed blank, leaving focus alone: with undo to its text from before the edit, unless that and its saved text are blank. */
  closeBlank = (id: string): void => {
    this.#deleteBlank(id, this.#editStart);
  };

  #deleteBlank(id: string, start: EditStart | null): void {
    this.#blankDrafts.delete(id);
    const existing = this.#find(id);
    if (!existing) return;
    void this.holder.getStore().delete(existing);
    const erased = erasedTodo(existing, start?.id === id ? start.text : null);
    if (erased.text.trim() !== "") {
      this.#dispatch({
        type: "setUndo",
        entry: { kind: "delete", todos: [erased] },
      });
    }
  }
}

export const [getAppState, setAppState] = createContext<AppState>();
