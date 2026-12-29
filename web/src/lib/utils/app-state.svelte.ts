import { createContext } from "svelte";
import type { TagOffer } from "../components/text-editor";
import { positionAbove } from "./position";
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
  activeKey,
  epochToIso,
  isoToEpoch,
  newTodo,
  type Todo,
  type View,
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
  #loaded = $state(false);
  // Nothing writes to a todo when its snooze lapses, so this has to advance itself.
  now = $state(Date.now());
  #stored = $state.raw<Todo[]>([]);
  /** A new todo not saved yet, shown at the top of Active: saved once it has text, gone if left empty. */
  fresh = $state.raw<Todo | null>(null);
  /** Every todo the lists show: the saved ones, and a new one not saved yet. */
  readonly todos = $derived.by(() => {
    const fresh = this.fresh;
    return fresh && !this.#stored.some((todo) => todo.id === fresh.id)
      ? [fresh, ...this.#stored]
      : this.#stored;
  });
  /** Whether no todos show only because they aren't known yet, so an empty list would be wrong. */
  readonly loading = $derived(!this.#loaded && this.todos.length === 0);
  /** The tag key of the bundle open in Active, if any; one is open at a time. */
  openBundle = $state<string | null>(null);
  /** Whether the open bundle shows all its todos, not just its first few. */
  bundleShowsAll = $state(false);
  syncing = $state(false);
  deletingAccount = $state(false);
  // The bar above a phone's keyboard shows these while a tag is typed.
  tagOffer = $state.raw<TagOffer | null>(null);

  /** Show an editor's tag offer, or clear it if `previous` (its last one) is still showing. */
  offerTags = (offer: TagOffer | null, previous: TagOffer | null): void => {
    if (offer || this.tagOffer === previous) this.tagOffer = offer;
  };
  // Every tag in use, for completing one as it's typed.
  readonly tagCounts = $derived(countTags(this.todos.map((todo) => todo.text)));
  /** The listed todos whose rows aren't drawn yet, which come after the drawn ones; the list sets it. */
  undrawnIds: () => string[] = () => [];
  snoozePickLog = $state(false);
  #ui = $state.raw<UiState>(initialUi);
  // The todo New todo (or Enter in such a todo) started, while that edit lasts: Enter in it starts the next.
  #composing: string | null = null;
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
        this.#stored = holder.getStore().getTodos();
        this.#loaded = holder.isLoaded();
        this.syncing = holder.getStore().isSyncing();
        this.deletingAccount = holder.isDeletingAccount();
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

  get filter(): View {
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
    if (next !== this.#composing) this.#composing = null;
    // A new edit starts from the saved text.
    if (next !== null) this.#blankDrafts.delete(next);
    this.#editStart =
      next === null ? null : { id: next, text: this.#find(next)?.text ?? null };
    if (previous === null) return;
    // A new todo left empty just goes, never saved.
    if (this.fresh?.id === previous && this.#find(previous) === undefined) {
      this.fresh = null;
      return;
    }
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

  #findAll(ids: readonly string[]): Todo[] {
    return ids
      .map((id) => this.#find(id))
      .filter((todo): todo is Todo => todo !== undefined);
  }

  /** Ends any edit before acting on `ids`, then finds them; a todo whose edit ended blank is deleted by that, so it is left out. */
  #settled(ids: readonly string[]): Todo[] {
    const focusId = this.focusId;
    const erased =
      focusId !== null && this.#blankDrafts.has(focusId) ? focusId : null;
    this.#dispatch({ type: "setFocus", id: null });
    return this.#findAll(ids.filter((id) => id !== erased));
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

  /**
   * A new todo at the top of Active (Active shown, search cleared, any bundle closed), open to edit;
   * saved once it has text, gone if left empty. Enter in it starts the next ({@link newTodoAbove}).
   * `options` place it elsewhere, as that does.
   */
  newTodo = (options: { id?: string; position?: string | null } = {}): void => {
    // Older undos go first, so one from the edit this ends stays.
    this.#dispatch({ type: "clearUndo" });
    this.#dispatch({ type: "setFilter", filter: "ACTIVE" });
    this.#dispatch({ type: "setFocus", id: null });
    this.#dispatch({ type: "setSearch", search: "" });
    this.openBundle = null;
    const todo: Todo = {
      ...newTodo(),
      ...(options.id ? { id: options.id } : {}),
      position: options.position ?? null,
    };
    this.fresh = todo;
    this.caretHint = null;
    this.#composing = todo.id;
    this.#dispatch({ type: "setFocus", id: todo.id });
  };

  /** Whether Enter in the todo `id`, once it has text, starts the next one above it: one New todo started, or Enter in such a todo, still in that edit. */
  startsTodoAbove = (id: string): boolean => this.#composing === id;

  /** Enter in a todo with text: its edit ends, and a new todo opens just above where it lands. False when it can't. */
  newTodoAbove = (id: string): boolean => {
    if (!this.startsTodoAbove(id)) return false;
    this.#dispatch({ type: "setFocus", id: null });
    const todo = this.#find(id);
    if (!todo) return false;
    const newId = crypto.randomUUID();
    this.newTodo({
      id: newId,
      position: positionAbove(activeKey(todo), newId),
    });
    return true;
  };

  /** Saves typed text, unless it is blank; the row keeps its place until the edit ends. A new todo is saved once it has text. */
  edit = (id: string, text: string): void => {
    const fresh = this.fresh;
    if (fresh?.id === id && this.#find(id) === undefined) {
      if (text.trim() === "") {
        this.fresh = { ...fresh, text };
      } else {
        this.fresh = null;
        void this.holder.getStore().insert({ ...fresh, text });
      }
      return;
    }
    if (text.trim() === "") this.#blankDrafts.add(id);
    else this.#blankDrafts.delete(id);
    const existing = this.#find(id);
    if (!existing || existing.text === text || text.trim() === "") return;
    void this.holder.getStore().update(withText(existing, text, Date.now()));
  };

  markDone = (id: string): void => {
    this.completeAll([id]);
  };

  /** Marks these todos done (those not done yet), with one undo; repeating ones make their next copies. */
  completeAll = (ids: readonly string[]): void => {
    const before = this.#settled(ids).filter((todo) => todo.state !== "DONE");
    if (before.length === 0) return;
    const now = Date.now();
    const done: Todo[] = [];
    const spawned: Todo[] = [];
    for (const todo of before) {
      const result = withDone(todo, now, crypto.randomUUID());
      done.push(result.done);
      if (result.spawned) spawned.push(result.spawned);
    }
    const store = this.holder.getStore();
    if (done.length === 1 && spawned.length === 0) void store.update(done[0]);
    else void store.apply([...done, ...spawned], []);
    this.#dispatch({
      type: "setUndo",
      entry: {
        kind: "complete",
        todos: before,
        ...(spawned.length > 0 ? { spawned } : {}),
      },
    });
  };

  // Clears snoozeUntil too — it's the only marker, so a lingering one re-snoozes the row.
  reactivate = (id: string): void => {
    const [existing] = this.#settled([id]);
    if (!existing) return;
    void this.holder.getStore().update(withReactivated(existing, Date.now()));
  };

  setRepeat = (id: string, draft: RepeatDraft): void => {
    const [existing] = this.#settled([id]);
    if (!existing) return;
    void this.holder.getStore().update(withRepeat(existing, draft, Date.now()));
  };

  /** False (and nothing written) when `epoch` is no longer in the future. */
  snooze = (
    id: string,
    epoch: number,
    source: SnoozeSource,
    pickedKey?: string,
  ): boolean => this.snoozeAll([id], epoch, source, pickedKey);

  /** Snoozes these todos until `epoch`, as one pick the menu learns from, with one undo; false (nothing written) once `epoch` has passed. */
  snoozeAll = (
    ids: readonly string[],
    epoch: number,
    source: SnoozeSource,
    pickedKey?: string,
  ): boolean => {
    // Rows are computed against a `now` that can lag; refresh it so the stale row re-resolves.
    if (epoch <= Date.now()) {
      this.refreshNow();
      return false;
    }
    const before = this.#settled(ids);
    if (before.length === 0) return false;
    const deepRows = this.#deepRows;
    const now = Date.now();
    const snoozed = before.map((todo) => ({
      ...todo,
      snoozeUntil: epochToIso(epoch),
      position: null,
      modifiedAt: now,
    }));
    const store = this.holder.getStore();
    if (snoozed.length === 1) void store.update(snoozed[0]);
    else void store.apply(snoozed, []);
    const snoozeUndo = this.holder.snoozeStats.commit(
      now,
      epoch,
      source,
      pickedKey ?? null,
      pickLogKey(deepRows, epoch),
    );
    // Buffer the pre-snooze snapshots so undo restores their prior sort positions.
    this.#dispatch({
      type: "setUndo",
      entry: { kind: "snooze", todos: before, snoozeUndo },
    });
    return true;
  };

  /** Pins every one of these todos not pinned yet, with one undo. */
  pinAll = (ids: readonly string[]): void => {
    const before = this.#settled(ids).filter((todo) => !todo.pinned);
    if (before.length === 0) return;
    const now = Date.now();
    const changed = before.map((todo) => withPinToggled(todo, now));
    void this.holder.getStore().apply(changed, []);
    this.#dispatch({
      type: "setUndo",
      entry: { kind: "pin", todos: before },
    });
  };

  togglePinned = (id: string): void => {
    const [existing] = this.#settled([id]);
    if (!existing) return;
    void this.holder.getStore().update(withPinToggled(existing, Date.now()));
  };

  removeUndoable = (id: string): void => {
    const [existing] = this.#settled([id]);
    if (!existing) return;
    void this.holder.getStore().delete(existing);
    this.#dispatch({
      type: "setUndo",
      entry: { kind: "delete", todos: [existing] },
    });
  };

  clearAllDone = (): void => {
    const cleared = this.holder.getStore().clearAllDone();
    if (cleared.length === 0) return;
    this.#dispatch({
      type: "setUndo",
      entry: { kind: "delete", todos: cleared },
    });
  };

  undo = (): void => {
    const entry = this.lastUndo;
    if (!entry || entry.todos.length === 0) return;
    const store = this.holder.getStore();
    const now = Date.now();
    const writes = undoWrites(entry, (id) => this.#find(id) !== undefined);
    const { remove, restore } = writes;
    // Text typed since the action stays.
    const put = writes.put.map((prior) =>
      undoneTodo(prior, this.#find(prior.id), now),
    );
    if (restore.length > 0) void store.restoreMany(restore);
    if (remove.length > 0 || put.length > 1) void store.apply(put, remove);
    else for (const prior of put) void store.update(prior);
    if (entry.kind === "snooze" && entry.snoozeUndo) {
      this.holder.snoozeStats.undo(entry.snoozeUndo);
    }
    this.#dispatch({ type: "clearUndo" });
  };

  setFilter = (filter: View): void => {
    if (filter !== this.filter) this.openBundle = null;
    this.#dispatch({ type: "setFilter", filter });
  };

  setSearch = (search: string): void => {
    if (search.trim() !== "") this.openBundle = null;
    this.#dispatch({ type: "setSearch", search });
  };

  /** Opens the bundle of tag `key` in place (closing any other), or closes the open one with null. */
  setOpenBundle = (key: string | null): void => {
    if (key !== this.openBundle) this.bundleShowsAll = false;
    this.openBundle = key;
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

  /** Ends the edit of `id` if its text is erased, which deletes it with undo; returns whether it did. */
  endErasedEdit = (id: string): boolean => {
    if (this.focusId !== id || !this.#blankDrafts.has(id)) return false;
    this.#dispatch({ type: "setFocus", id: null });
    return true;
  };

  /** Delete a todo whose editor closed blank, leaving focus alone: with undo to its text from before the edit, unless that and its saved text are blank. */
  closeBlank = (id: string): void => {
    this.#deleteBlank(id, this.#editStart);
  };

  #deleteBlank(id: string, start: EditStart | null): void {
    this.#blankDrafts.delete(id);
    if (this.fresh?.id === id && this.#find(id) === undefined) {
      this.fresh = null;
      return;
    }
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
