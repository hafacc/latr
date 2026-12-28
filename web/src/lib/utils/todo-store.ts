import {
  type CollectionReference,
  collection,
  doc,
  getDocsFromServer,
  onSnapshot,
  query,
  serverTimestamp,
  setDoc,
  Timestamp,
  where,
} from "firebase/firestore";
import { BATCH_WRITES, mergeDocs } from "./batches";
import { db } from "./firebase";
import { readPosition } from "./position";
import { readRepeat } from "./repeat";
import {
  readOccurrence,
  readState,
  reuseTodos,
  sameTodo,
  type Todo,
  todosFromDocs,
  toFirestoreFields,
} from "./todo";

const STORAGE_KEY = "latr:todos:v1";

// `== false` does NOT match docs missing the field; every doc is backfilled.
const LIVE_ONLY = where("deleted", "==", false);

const BASE_RETRY_DELAY_MS = 1_000;
const MAX_RETRY_DELAY_MS = 30_000;

function rehydrateTimestamp(v: unknown): Timestamp | null {
  if (v === null || v === undefined) return null;
  else if (v instanceof Timestamp) return v;
  else if (
    typeof v === "object" &&
    typeof (v as { seconds?: unknown }).seconds === "number" &&
    typeof (v as { nanoseconds?: unknown }).nanoseconds === "number"
  ) {
    const obj = v as { seconds: number; nanoseconds: number };
    return new Timestamp(obj.seconds, obj.nanoseconds);
  } else return null;
}

/** `todos` with each of `put` replacing its row, or added on top when new. */
export function upsert(todos: readonly Todo[], put: readonly Todo[]): Todo[] {
  const byId = new Map(put.map((t) => [t.id, t]));
  const updated = todos.map((t) => byId.get(t.id) ?? t);
  const existing = new Set(todos.map((t) => t.id));
  return [...put.filter((t) => !existing.has(t.id)), ...updated];
}

/** `rows` with each change by id made: its row put in place (on top when new), or removed for null. */
function withChanges(
  rows: readonly Todo[],
  changes: ReadonlyMap<string, Todo | null>,
): Todo[] {
  const put = [...changes.values()].filter((row) => row !== null);
  return upsert(rows, put).filter((row) => changes.get(row.id) !== null);
}

export interface TodoStore {
  getTodos(): Todo[];
  isSyncing(): boolean;
  /** Whether its todos have been read; until then it has none to show, which says nothing about how many there are. */
  isLoaded(): boolean;
  subscribe(listener: () => void): () => void;
  insert(todo: Todo): Promise<void>;
  update(todo: Todo): Promise<void>;
  delete(todo: Todo): Promise<void>;
  /** Saves `put` (inserting rows it doesn't have) and deletes `remove`; many at once go in several writes. */
  apply(put: Todo[], remove: Todo[]): Promise<void>;
  /** Deletes every done todo and returns them at once, without waiting for the save. */
  clearAllDone(): Todo[];
  restoreMany(todos: Todo[]): Promise<void>;
  dispose(): void;
}

abstract class BaseTodoStore implements TodoStore {
  protected todos: Todo[] = [];
  private listeners = new Set<() => void>();

  getTodos(): Todo[] {
    return this.todos;
  }

  abstract isSyncing(): boolean;
  abstract isLoaded(): boolean;

  subscribe(listener: () => void): () => void {
    this.listeners.add(listener);
    return () => {
      this.listeners.delete(listener);
    };
  }

  protected emit(): void {
    for (const l of this.listeners) l();
  }

  protected clearListeners(): void {
    this.listeners.clear();
  }

  abstract insert(todo: Todo): Promise<void>;
  abstract update(todo: Todo): Promise<void>;
  abstract delete(todo: Todo): Promise<void>;
  abstract apply(put: Todo[], remove: Todo[]): Promise<void>;
  abstract clearAllDone(): Todo[];
  abstract restoreMany(todos: Todo[]): Promise<void>;
  abstract dispose(): void;
}

/** A saved row with every field present and valid, whatever build wrote it. */
function readSaved(todo: Todo): Todo {
  return {
    ...todo,
    state: readState(todo.state),
    // A missing `deleted` would reach Firestore as undefined, which it rejects.
    deleted: todo.deleted === true,
    position: readPosition(todo.position),
    repeat: readRepeat(todo.repeat),
    repeatSpawned: todo.repeatSpawned === true,
    occurrence: readOccurrence(todo.occurrence),
    // JSON.parse leaves serverModifiedAt as a {seconds, nanoseconds}
    // plain object; rehydrate it so the type signature isn't a lie.
    serverModifiedAt: rehydrateTimestamp(todo.serverModifiedAt),
  };
}

/** The device's own todos: one copy in localStorage shared by every tab, each change saved at once onto its latest version. */
export class LocalTodoStore extends BaseTodoStore {
  // Every row, deletes made while signed out included; `todos` holds the live ones.
  private rows: Todo[] = [];
  // The saved text `rows` was last read from or written as.
  private savedText: string | null = null;
  // Changes localStorage refused, by id (null: row removed), kept over whatever is read later.
  private unsaved = new Map<string, Todo | null>();
  private onStorage: ((event: StorageEvent) => void) | null = null;

  isSyncing(): boolean {
    return false;
  }

  isLoaded(): boolean {
    return true;
  }

  /** Read from localStorage and follow other tabs' changes. Not called from the constructor so SSR and first client render agree (hydration). */
  hydrate(): void {
    if (typeof window !== "undefined" && this.onStorage === null) {
      this.onStorage = (event) => {
        if (event.key === null || event.key === STORAGE_KEY) {
          this.show(this.latest());
        }
      };
      window.addEventListener("storage", this.onStorage);
    }
    this.show(this.latest());
  }

  /** The latest saved live rows plus pending deletes — only the sign-in merge wants both. */
  getWithTombstones(): Todo[] {
    return this.latest();
  }

  /** Removes `moved`, rows now in the account, except any changed since they were read. */
  forget(moved: readonly Todo[]): void {
    const movedById = new Map(
      moved.map((todo) => [todo.id, JSON.stringify(todo)]),
    );
    const unchanged = this.latest().filter(
      (todo) => movedById.get(todo.id) === JSON.stringify(todo),
    );
    this.save(unchanged.map((todo) => [todo.id, null]));
  }

  /** Empties the store and its saved copy. */
  clear(): void {
    this.unsaved.clear();
    this.savedText = null;
    try {
      localStorage.removeItem(STORAGE_KEY);
    } catch {
      // best-effort
    }
    this.show([]);
  }

  async insert(todo: Todo): Promise<void> {
    this.put([todo]);
  }

  /** Saves `todo`, unless another tab has deleted it. */
  async update(todo: Todo): Promise<void> {
    if (this.liveIds().has(todo.id)) this.put([todo]);
  }

  async delete(todo: Todo): Promise<void> {
    this.put(this.tombstones([todo]));
  }

  async apply(put: Todo[], remove: Todo[]): Promise<void> {
    this.put([...put, ...this.tombstones(remove)]);
  }

  clearAllDone(): Todo[] {
    const done = this.latest().filter(
      (todo) => !todo.deleted && todo.state === "DONE",
    );
    if (done.length > 0) this.put(this.tombstones(done));
    return done;
  }

  async restoreMany(todos: Todo[]): Promise<void> {
    const live = this.liveIds();
    this.put(
      todos
        .filter((todo) => !live.has(todo.id))
        .map((todo) => ({ ...todo, deleted: false })),
    );
  }

  dispose(): void {
    if (this.onStorage !== null) {
      window.removeEventListener("storage", this.onStorage);
      this.onStorage = null;
    }
    this.clearListeners();
  }

  // modifiedAt so the merge can last-write-wins this against a remote edit.
  private tombstones(todos: readonly Todo[]): Todo[] {
    const modifiedAt = Date.now();
    return todos.map((todo) => ({ ...todo, deleted: true, modifiedAt }));
  }

  private liveIds(): Set<string> {
    return new Set(
      this.latest()
        .filter((todo) => !todo.deleted)
        .map((todo) => todo.id),
    );
  }

  /** Every row as last saved by any tab, with this tab's unsaved changes; the rows in memory when nothing newer can be read. */
  private latest(): Todo[] {
    try {
      const text = localStorage.getItem(STORAGE_KEY);
      if (text === this.savedText) return this.rows;
      const saved: Todo[] = text ? JSON.parse(text) : [];
      const rows = reuseTodos(
        this.rows,
        withChanges(saved.map(readSaved), this.unsaved),
      );
      this.savedText = text;
      this.rows = rows;
      return rows;
    } catch {
      return this.rows;
    }
  }

  private put(todos: readonly Todo[]): void {
    this.save(todos.map((todo) => [todo.id, todo]));
  }

  private save(changes: readonly (readonly [string, Todo | null])[]): void {
    const rows = withChanges(this.latest(), new Map(changes));
    for (const [id, row] of changes) this.unsaved.set(id, row);
    try {
      const text = JSON.stringify(rows);
      localStorage.setItem(STORAGE_KEY, text);
      this.savedText = text;
      this.unsaved.clear();
    } catch {
      // `unsaved` goes out with the next save that works.
    }
    this.show(rows);
  }

  private show(rows: Todo[]): void {
    this.rows = rows;
    this.todos = rows.filter((todo) => !todo.deleted);
    this.emit();
  }
}

// Written with set/merge (not update) so a missing doc doesn't abort its batch.
function tombstoneFields(): Record<string, unknown> {
  return { deleted: true, text: "", modifiedAt: Date.now() };
}

/** Firestore-backed store; the snapshot listener is the sole source of truth. Deletes write tombstones, filtered out server-side. */
export class FirestoreTodoStore extends BaseTodoStore {
  private readonly col: CollectionReference;
  private unsubscribe: (() => void) | null = null;
  // True until the listener has received a snapshot with a live server
  // connection. Flips back to true if the stream drops (e.g. tab backgrounded
  // long enough for the WebChannel to close) until we reconnect.
  private fromCache = true;
  private loaded = false;
  private retryAttempt = 0;
  private retryTimer: ReturnType<typeof setTimeout> | null = null;
  // The live todos as the last snapshot had them.
  private read: Todo[] = [];
  // What changes saved in several batches make of each todo (null: deleted), shown over snapshots holding only part of them until every one of the todo's `saves` is done.
  private landing = new Map<string, { todo: Todo | null; saves: number }>();

  constructor(uid: string) {
    super();
    this.col = collection(db(), "users", uid, "todos");
    this.attach();
  }

  isSyncing(): boolean {
    return this.fromCache;
  }

  isLoaded(): boolean {
    return this.loaded;
  }

  /** Retry now instead of waiting out backoff — called on tab-wake / online. */
  reattach(): void {
    if (this.retryTimer !== null) {
      clearTimeout(this.retryTimer);
      this.retryTimer = null;
    }
    this.retryAttempt = 0;
    if (!this.unsubscribe) this.attach();
  }

  /** Every todo of the account and its tombstones, read from the server; fails when it can't be reached. */
  async readAccount(): Promise<Todo[]> {
    return todosFromDocs((await getDocsFromServer(this.col)).docs);
  }

  async insert(todo: Todo): Promise<void> {
    this.todos = [todo, ...this.todos];
    this.expect(todo.id, todo);
    this.emit();
    await setDoc(doc(this.col, todo.id), this.withServerTs(todo), {
      merge: true,
    });
  }

  async update(todo: Todo): Promise<void> {
    const idx = this.todos.findIndex((t) => t.id === todo.id);
    if (idx >= 0) {
      const next = this.todos.slice();
      next[idx] = todo;
      this.todos = next;
      this.emit();
    }
    this.expect(todo.id, todo);
    await setDoc(doc(this.col, todo.id), this.withServerTs(todo), {
      merge: true,
    });
  }

  async delete(todo: Todo): Promise<void> {
    this.todos = this.todos.filter((t) => t.id !== todo.id);
    this.expect(todo.id, null);
    this.emit();
    await setDoc(
      doc(this.col, todo.id),
      { ...tombstoneFields(), serverModifiedAt: serverTimestamp() },
      { merge: true },
    );
  }

  async apply(put: Todo[], remove: Todo[]): Promise<void> {
    const removedIds = new Set(remove.map((t) => t.id));
    this.todos = upsert(this.todos, put).filter((t) => !removedIds.has(t.id));
    this.emit();
    await this.saveMany([
      ...put.map((t) => [t.id, t] as const),
      ...remove.map((t) => [t.id, null] as const),
    ]);
  }

  clearAllDone(): Todo[] {
    const done = this.todos.filter((t) => t.state === "DONE");
    if (done.length === 0) return [];
    this.todos = this.todos.filter((t) => t.state !== "DONE");
    this.emit();
    void this.saveMany(done.map((t) => [t.id, null])).catch((error) =>
      console.error("clearing done todos failed", error),
    );
    return done;
  }

  async restoreMany(todos: Todo[]): Promise<void> {
    if (todos.length === 0) return;
    const restored = todos.map((t): Todo => ({ ...t, deleted: false }));
    const existing = new Set(this.todos.map((t) => t.id));
    const additions = restored.filter((t) => !existing.has(t.id));
    if (additions.length > 0) {
      this.todos = [...additions, ...this.todos];
      this.emit();
    }
    await this.saveMany(restored.map((t) => [t.id, t]));
  }

  dispose(): void {
    if (this.retryTimer !== null) {
      clearTimeout(this.retryTimer);
      this.retryTimer = null;
    }
    if (this.unsubscribe) {
      this.unsubscribe();
      this.unsubscribe = null;
    }
    this.clearListeners();
  }

  private attach(): void {
    if (this.unsubscribe) return;
    this.fromCache = true;
    this.unsubscribe = onSnapshot(
      query(this.col, LIVE_ONLY),
      // includeMetadataChanges fires the listener when fromCache flips (e.g.
      // live connection re-established after a backgrounded tab) even if no
      // doc data changed, so the sync indicator can reflect reconnect state.
      { includeMetadataChanges: true },
      (snap) => {
        // A server-confirmed emission means the listener is healthy again.
        if (!snap.metadata.fromCache) this.retryAttempt = 0;
        this.read = todosFromDocs(snap.docs);
        const todos = reuseTodos(this.todos, this.withLanding());
        const { fromCache } = snap.metadata;
        if (
          this.loaded &&
          todos === this.todos &&
          fromCache === this.fromCache
        ) {
          return;
        }
        this.loaded = true;
        this.todos = todos;
        this.fromCache = fromCache;
        this.emit();
      },
      (err) => {
        // A delivered error terminates this listener; re-register with backoff.
        console.error("firestore snapshot", err);
        this.unsubscribe = null;
        this.fromCache = true;
        this.emit();
        this.scheduleReattach();
      },
    );
  }

  /** Saves each todo by id (null: deletes it), in as many batches as it takes. */
  private async saveMany(
    changes: readonly (readonly [string, Todo | null])[],
  ): Promise<void> {
    const several = changes.length > BATCH_WRITES;
    for (const [id, todo] of changes) this.expect(id, todo, several);
    try {
      await mergeDocs(
        changes.map(([id, todo]) => ({
          ref: doc(this.col, id),
          fields: todo ? toFirestoreFields(todo) : tombstoneFields(),
        })),
      );
    } finally {
      if (several) this.settle(changes.map(([id]) => id));
    }
  }

  /** Ends one several-batch save of each todo; those with no other under way show as last read again. */
  private settle(ids: readonly string[]): void {
    for (const id of ids) {
      const entry = this.landing.get(id);
      if (entry === undefined) continue;
      if (entry.saves > 1) {
        this.landing.set(id, { ...entry, saves: entry.saves - 1 });
      } else {
        this.landing.delete(id);
      }
    }
    const todos = reuseTodos(this.todos, this.withLanding());
    if (todos === this.todos) return;
    this.todos = todos;
    this.emit();
  }

  /** Notes what a write makes of a todo while a change in several batches is landing, or when it `starts` one. */
  private expect(id: string, todo: Todo | null, starts = false): void {
    const saves = this.landing.get(id)?.saves ?? 0;
    if (starts || saves > 0) {
      this.landing.set(id, { todo, saves: starts ? saves + 1 : saves });
    }
  }

  /** The todos last read, with what is still landing in place. */
  private withLanding(): Todo[] {
    if (this.landing.size === 0) return this.read;
    const readById = new Map(this.read.map((todo) => [todo.id, todo]));
    for (const [id, { todo: expected }] of this.landing) {
      const found = readById.get(id);
      const landed =
        expected !== null &&
        found !== undefined &&
        sameTodo(found, {
          ...expected,
          serverModifiedAt: found.serverModifiedAt,
        });
      if (expected === null) readById.delete(id);
      else if (!landed) readById.set(id, expected);
    }
    return [...readById.values()];
  }

  private scheduleReattach(): void {
    if (this.retryTimer !== null) return;
    const backoff = Math.min(
      MAX_RETRY_DELAY_MS,
      BASE_RETRY_DELAY_MS * 2 ** this.retryAttempt,
    );
    this.retryAttempt++;
    this.retryTimer = setTimeout(() => {
      this.retryTimer = null;
      this.attach();
    }, backoff);
  }

  private withServerTs(todo: Todo): Record<string, unknown> {
    return {
      ...toFirestoreFields(todo),
      serverModifiedAt: serverTimestamp(),
    };
  }
}
