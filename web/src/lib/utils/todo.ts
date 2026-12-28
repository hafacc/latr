import { Timestamp } from "firebase/firestore";
import { plainText } from "./inline-style";
import { idKey, readPosition, timeKey } from "./position";
import {
  anchorRepeat,
  nextOccurrence,
  type Repeat,
  type RepeatDraft,
  readRepeat,
} from "./repeat";

export type TodoState = "ACTIVE" | "DONE";

export type Todo = {
  id: string;
  text: string;
  state: TodoState;
  createdAt: number;
  modifiedAt: number;
  serverModifiedAt: Timestamp | null;
  snoozeUntil: string | null;
  pinned: boolean;
  /** Where a move put the row; null orders it by its time. */
  position: string | null;
  deleted: boolean;
  /** How the todo comes back once done; null for a one-off. */
  repeat: Repeat | null;
  /** True once marking this one done has made its next copy. */
  repeatSpawned: boolean;
  /** The scheduled local time this copy of a repeating todo stands for. */
  occurrence: string | null;
};

export const FILTERS = ["ACTIVE", "SNOOZED", "DONE", "ALL"] as const;
export type Filter = (typeof FILTERS)[number];

/** The lists the app shows; `ALL` is only for reordering, and search covers everything. */
export type View = Exclude<Filter, "ALL">;

export function newTodo(text = ""): Todo {
  const now = Date.now();
  return {
    id: crypto.randomUUID(),
    text,
    state: "ACTIVE",
    createdAt: now,
    modifiedAt: now,
    serverModifiedAt: null,
    snoozeUntil: null,
    pinned: false,
    position: null,
    deleted: false,
    repeat: null,
    repeatSpawned: false,
    occurrence: null,
  };
}

/** A local time as inbox's rules take it, `YYYY-MM-DDTHH:mm:ss`; older builds saved some without seconds or with fractions. Null when it isn't a time. */
function storedLocalTime(value: string | null): string | null {
  if (value === null || readOccurrence(value) !== null) return value;
  const epoch = isoToEpoch(value);
  return Number.isNaN(epoch) ? null : epochToIso(epoch);
}

export function toFirestoreFields(t: Todo): Record<string, unknown> {
  return {
    text: t.text,
    createdAt: t.createdAt,
    modifiedAt: t.modifiedAt,
    state: t.state,
    snoozeUntil: storedLocalTime(t.snoozeUntil),
    pinned: t.pinned,
    position: t.position,
    deleted: t.deleted,
    repeat: t.repeat,
    repeatSpawned: t.repeatSpawned,
    occurrence: storedLocalTime(t.occurrence),
  };
}

function readServerTimestamp(val: unknown): Timestamp | null {
  // null is the SDK's representation of an unresolved serverTimestamp() (the
  // local-cache tick before the server acks); treat it the same as missing.
  if (val === undefined || val === null) return null;
  else if (val instanceof Timestamp) return val;
  else {
    console.error("serverModifiedAt is not a Timestamp", val);
    return null;
  }
}

/** A Firestore document as the SDK hands it over. */
export type TodoDoc = { id: string; data(): Record<string, unknown> };

/** Whether a stored doc is inbox's todo on an email, which latr leaves out (its state lives on the email). */
export function isEmailTodo(data: Record<string, unknown>): boolean {
  return data.threadId !== undefined && data.threadId !== null;
}

/** The todos among `docs`, leaving out todos on an email. */
export function todosFromDocs(docs: readonly TodoDoc[]): Todo[] {
  const todos: Todo[] = [];
  for (const document of docs) {
    const data = document.data();
    if (!isEmailTodo(data)) todos.push(fromFirestore(document.id, data));
  }
  return todos;
}

export function fromFirestore(id: string, data: Record<string, unknown>): Todo {
  const modifiedAt =
    typeof data.modifiedAt === "number" ? data.modifiedAt : Date.now();
  return {
    id,
    text: typeof data.text === "string" ? data.text : "",
    state: readState(data.state),
    createdAt: typeof data.createdAt === "number" ? data.createdAt : Date.now(),
    modifiedAt,
    serverModifiedAt: readServerTimestamp(data.serverModifiedAt),
    snoozeUntil: typeof data.snoozeUntil === "string" ? data.snoozeUntil : null,
    pinned: data.pinned === true,
    position: readPosition(data.position),
    deleted: data.deleted === true,
    repeat: readRepeat(data.repeat),
    repeatSpawned: data.repeatSpawned === true,
    occurrence: readOccurrence(data.occurrence),
  };
}

/** Whether two readings of a todo hold the same fields. */
export function sameTodo(a: Todo, b: Todo): boolean {
  const { serverModifiedAt: aServer, repeat: aRepeat, ...aRest } = a;
  const { serverModifiedAt: bServer, repeat: bRepeat, ...bRest } = b;
  return (
    sameFields(aRest, bRest) &&
    (aServer === bServer ||
      (aServer !== null && bServer !== null && aServer.isEqual(bServer))) &&
    (aRepeat === bRepeat ||
      (aRepeat !== null && bRepeat !== null && sameFields(aRepeat, bRepeat)))
  );
}

function sameFields<Fields extends object>(a: Fields, b: Fields): boolean {
  return (Object.keys(a) as (keyof Fields)[]).every(
    (field) => a[field] === b[field],
  );
}

/** `next`, newly read, keeping the object of each todo in `previous` that hasn't changed, so only changed rows redraw; `previous` itself when nothing has. */
export function reuseTodos(previous: Todo[], next: readonly Todo[]): Todo[] {
  const previousById = new Map(previous.map((todo) => [todo.id, todo]));
  const reused = next.map((todo) => {
    const before = previousById.get(todo.id);
    return before && sameTodo(before, todo) ? before : todo;
  });
  const unchanged =
    reused.length === previous.length &&
    reused.every((todo, index) => todo === previous[index]);
  return unchanged ? previous : reused;
}

/** A saved occurrence, or null when it isn't a local `YYYY-MM-DDTHH:mm:ss`. */
export function readOccurrence(value: unknown): string | null {
  return typeof value === "string" &&
    /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}$/.test(value)
    ? value
    : null;
}

/** Legacy rows carry state "SNOOZED"; snoozeUntil is the only snooze marker now. */
export function readState(v: unknown): TodoState {
  return v === "DONE" ? "DONE" : "ACTIVE";
}

export function isoToEpoch(iso: string): number {
  return new Date(iso).getTime();
}

export function epochToIso(epoch: number): string {
  const d = new Date(epoch);
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`;
}

/** Snoozed-ness is derived, not stored: a live todo whose snooze time is still ahead. */
export function isSnoozed(t: Todo, now: number): boolean {
  return (
    t.state !== "DONE" &&
    t.snoozeUntil !== null &&
    isoToEpoch(t.snoozeUntil) > now
  );
}

export function matchesFilter(t: Todo, filter: Filter, now: number): boolean {
  switch (filter) {
    case "ALL":
      return true;
    case "DONE":
      return t.state === "DONE";
    case "SNOOZED":
      return isSnoozed(t, now);
    case "ACTIVE":
      return t.state !== "DONE" && !isSnoozed(t, now);
  }
}

/** A row's own place: where a move put it, else its modify time. */
export function ownKey(t: Todo): string {
  return t.position ?? timeKey(t.modifiedAt) + idKey(t.id);
}

/** A row's place in Active: an unsnoozed row sits at its unsnooze time. */
export function activeKey(t: Todo): string {
  if (t.snoozeUntil) return timeKey(isoToEpoch(t.snoozeUntil)) + ownKey(t);
  else return ownKey(t);
}

/** The key a filter's list orders by, newest first (Snoozed orders by snooze time before it). */
export function listKey(t: Todo, filter: Filter): string {
  return filter === "ACTIVE" ? activeKey(t) : ownKey(t);
}

/**
 * The copy of a todo being edited that the list places it by, so its row stays put until it loses focus.
 *
 * `held` is the copy so far, `previous` and `live` the stored todo before and after a change. A
 * text change keeps the held text and place; any other change (a pin, say) is taken, text aside.
 */
export function heldInPlace(held: Todo, previous: Todo, live: Todo): Todo {
  if (live.text !== previous.text) {
    return {
      ...live,
      text: held.text,
      snoozeUntil: held.snoozeUntil,
      position: held.position,
      modifiedAt: held.modifiedAt,
    };
  } else {
    return { ...live, text: held.text };
  }
}

/**
 * A todo given new text while it is edited. A row woken from a snooze drops its snooze and any
 * place a move gave it, keeping where it sits (`modifiedAt` becomes its wake time); any other
 * row changes only its text.
 */
export function withText(t: Todo, text: string, now: number): Todo {
  if (matchesFilter(t, "ACTIVE", now) && t.snoozeUntil !== null) {
    return {
      ...t,
      text,
      snoozeUntil: null,
      position: null,
      modifiedAt: isoToEpoch(t.snoozeUntil),
    };
  } else {
    return { ...t, text };
  }
}

/** Flips `pinned`; only an active row also drops its was-snoozed marker. */
export function withPinToggled(t: Todo, now: number): Todo {
  const pinned = !t.pinned;
  if (!matchesFilter(t, "ACTIVE", now)) {
    return { ...t, pinned, position: null, modifiedAt: now };
  } else {
    return { ...t, pinned, position: null, snoozeUntil: null, modifiedAt: now };
  }
}

/** A todo marked done at `now`, and the next copy it makes if it repeats and hasn't made one yet. */
export function withDone(
  t: Todo,
  now: number,
  newId: string,
): { done: Todo; spawned: Todo | null } {
  const done: Todo = {
    ...t,
    state: "DONE",
    snoozeUntil: null,
    position: null,
    modifiedAt: now,
  };
  if (t.repeat === null || t.repeatSpawned) {
    return { done, spawned: null };
  } else {
    const nowIso = epochToIso(now);
    const after =
      t.occurrence !== null && t.occurrence > nowIso ? t.occurrence : nowIso;
    const next = nextOccurrence(t.repeat, after);
    return {
      done: { ...done, repeatSpawned: true },
      spawned: {
        id: newId,
        text: t.text,
        state: "ACTIVE",
        createdAt: now,
        modifiedAt: now,
        serverModifiedAt: null,
        snoozeUntil: next,
        pinned: t.pinned,
        position: null,
        deleted: false,
        repeat: t.repeat,
        repeatSpawned: false,
        occurrence: next,
      },
    };
  }
}

/** A todo given the rule `draft` at `now`; its snooze, place and copies are left alone. */
export function withRepeat(t: Todo, draft: RepeatDraft, now: number): Todo {
  return { ...t, repeat: anchorRepeat(draft, epochToIso(now)) };
}

/** A done or snoozed todo made active at `now`; unsnoozing one also stops it repeating. */
export function withReactivated(t: Todo, now: number): Todo {
  const reactivated: Todo = {
    ...t,
    state: "ACTIVE",
    snoozeUntil: null,
    position: null,
    modifiedAt: now,
  };
  if (isSnoozed(t, now)) {
    return {
      ...reactivated,
      repeat: null,
      repeatSpawned: false,
      occurrence: null,
    };
  } else {
    return reactivated;
  }
}

function compareText(a: string, b: string): number {
  if (a < b) return -1;
  else if (a > b) return 1;
  else return 0;
}

export function sortForFilter(todos: readonly Todo[], filter: Filter): Todo[] {
  const keyed = todos.map((todo) => ({
    todo,
    key: listKey(todo, filter),
    snoozeAt:
      filter === "SNOOZED" && todo.snoozeUntil
        ? isoToEpoch(todo.snoozeUntil)
        : 0,
  }));
  keyed.sort(
    (a, b) =>
      a.snoozeAt - b.snoozeAt ||
      compareText(b.key, a.key) ||
      compareText(a.todo.id, b.todo.id),
  );
  return keyed.map((entry) => entry.todo);
}

export function rankBySearch(todos: readonly Todo[], query: string): Todo[] {
  const words = query
    .trim()
    .toLowerCase()
    .split(/\s+/)
    .filter((w) => w.length > 0);
  if (words.length === 0) return todos.slice();
  // `\b` only sits before a word char, so a word like `#work` anchors on "no word char before".
  const patterns = words.map(
    (w) => new RegExp(`${/^\w/.test(w) ? "\\b" : "(?<!\\w)"}${escapeRegex(w)}`),
  );
  const scored: { t: Todo; score: number }[] = [];
  for (const t of todos) {
    const hay = plainText(t.text).toLowerCase();
    let score = 0;
    for (const p of patterns) {
      if (p.test(hay)) score++;
    }
    if (score > 0) scored.push({ t, score });
  }
  scored.sort((a, b) => b.score - a.score);
  return scored.map((s) => s.t);
}

function escapeRegex(s: string): string {
  return s.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
}
