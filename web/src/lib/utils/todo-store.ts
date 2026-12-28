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

export class LocalTodoStore extends BaseTodoStore {
  private persistTimer: ReturnType<typeof setTimeout> | null = null;
  // Deletes made while signed out; the sign-in merge pushes them up, then clears them.
  private tombstones: Todo[] = [];

  isSyncing(): boolean {
    return false;
  }

  isLoaded(): boolean {
    return true;
  }

  /** Read from localStorage. Not called from the constructor so SSR and first client render agree (hydration). */
  hydrate(): void {
    try {
      const raw =
        typeof window !== "undefined"
          ? localStorage.getItem(STORAGE_KEY)
          : null;
      const parsed: Todo[] = raw ? JSON.parse(raw) : [];
      const normalized = parsed.map((t) => ({
        ...t,
        state: readState(t.state),
        // A missing `deleted` would reach Firestore as undefined, which it rejects.
        deleted: t.deleted === true,
        position: readPosition(t.position),
        repeat: readRepeat(t.repeat),
        repeatSpawned: t.repeatSpawned === true,
        occurrence: readOccurrence(t.occurrence),
        // JSON.parse leaves serverModifiedAt as a {seconds, nanoseconds}
        // plain object; rehydrate it so the type signature isn't a lie.
        serverModifiedAt: rehydrateTimestamp(t.serverModifiedAt),
      }));
      this.todos = normalized.filter((t) => !t.deleted);
      this.tombstones = normalized.filter((t) => t.deleted);
    } catch {
      this.todos = [];
      this.tombstones = [];
    }
    this.emit();
  }

  /** Live rows plus pending deletes — only the sign-in merge wants both. */
  getWithTombstones(): Todo[] {
    return [...this.todos, ...this.tombstones];
  }

  replaceAll(todos: Todo[]): void {
    this.tombstones = [];
    this.commit(todos);
  }

  /** Empties the store and its saved copy at once, so a later [hydrate] can't bring rows back. */
  clear(): void {
    this.replaceAll([]);
    try {
      localStorage.removeItem(STORAGE_KEY);
    } catch {
      // best-effort
    }
  }

  async insert(todo: Todo): Promise<void> {
    this.commit([todo, ...this.todos]);
  }

  async update(todo: Todo): Promise<void> {
    this.commit(this.todos.map((t) => (t.id === todo.id ? todo : t)));
  }

  async delete(todo: Todo): Promise<void> {
    this.tombstone([todo]);
    this.commit(this.todos.filter((t) => t.id !== todo.id));
  }

  async apply(put: Todo[], remove: Todo[]): Promise<void> {
    const removedIds = new Set(remove.map((t) => t.id));
    this.tombstone(remove);
    this.commit(upsert(this.todos, put).filter((t) => !removedIds.has(t.id)));
  }

  clearAllDone(): Todo[] {
    const done = this.todos.filter((t) => t.state === "DONE");
    if (done.length === 0) return [];
    this.tombstone(done);
    this.commit(this.todos.filter((t) => t.state !== "DONE"));
    return done;
  }

  async restoreMany(todos: Todo[]): Promise<void> {
    if (todos.length === 0) return;
    const restoredIds = new Set(todos.map((t) => t.id));
    const existing = new Set(this.todos.map((t) => t.id));
    const restored = todos
      .filter((t) => !existing.has(t.id))
      .map((t) => ({ ...t, deleted: false }));
    // Commit unconditionally: dropping the tombstones has to reach localStorage
    // even when the rows are somehow still live and there's nothing to re-add.
    this.tombstones = this.tombstones.filter((t) => !restoredIds.has(t.id));
    this.commit([...restored, ...this.todos]);
  }

  dispose(): void {
    if (this.persistTimer) {
      clearTimeout(this.persistTimer);
      this.persistTimer = null;
      // Flush the pending write so we don't lose the latest state.
      if (typeof window !== "undefined") {
        localStorage.setItem(STORAGE_KEY, this.persisted());
      }
    }
    this.clearListeners();
  }

  // modifiedAt so the merge can last-write-wins this against a remote edit.
  private tombstone(todos: Todo[]): void {
    const ids = new Set(todos.map((t) => t.id));
    this.tombstones = [
      ...this.tombstones.filter((t) => !ids.has(t.id)),
      ...todos.map((t) => ({ ...t, deleted: true, modifiedAt: Date.now() })),
    ];
  }

  private commit(next: Todo[]): void {
    this.todos = next;
    this.schedulePersist();
    this.emit();
  }

  private persisted(): string {
    return JSON.stringify([...this.todos, ...this.tombstones]);
  }

  /** Saves now what [schedulePersist] would save shortly. */
  flush(): void {
    if (this.persistTimer) {
      clearTimeout(this.persistTimer);
      this.persistTimer = null;
      localStorage.setItem(STORAGE_KEY, this.persisted());
    }
  }

  private schedulePersist(): void {
    if (typeof window === "undefined") return;
    if (this.persistTimer) clearTimeout(this.persistTimer);
    this.persistTimer = setTimeout(() => {
      localStorage.setItem(STORAGE_KEY, this.persisted());
      this.persistTimer = null;
    }, 100);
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
