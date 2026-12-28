import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { newTodo, type Todo } from "./todo";

type Fields = Record<string, unknown>;
type Write = { id: string; fields: Fields };

const account = new Map<string, Fields>();
const batches: Write[][] = [];
let commitBatch: (writes: Write[]) => Promise<void>;
let deleteOnServer: () => Promise<void> = async () => {};
let tellAuth: (user: { uid: string } | null) => void = () => {};
let offline = false;
let sendSnapshot: ((snap: unknown) => void) | null = null;

function land(writes: Write[]): void {
  for (const { id, fields } of writes) {
    account.set(id, { ...account.get(id), ...fields });
  }
}

function docs(): { id: string; data: () => Fields }[] {
  return [...account].map(([id, fields]) => ({ id, data: () => fields }));
}

// bun:test module mocks are process-wide, so keep every real export for other spec files.
const realFirestore = await import("firebase/firestore");
const realAuth = await import("firebase/auth");
const realFunctions = await import("firebase/functions");
const realFirebase = await import("./firebase");
mock.module("firebase/firestore", () => ({
  ...realFirestore,
  collection: () => ({}),
  query: () => ({}),
  where: () => ({}),
  doc: (_parent: unknown, ...path: string[]) => ({ id: path.at(-1) }),
  serverTimestamp: () => null,
  setDoc: async () => {},
  getDocs: async () => ({ docs: docs() }),
  getDocsFromServer: async () => {
    if (offline) throw new Error("offline");
    return { docs: docs() };
  },
  terminate: async () => {},
  clearIndexedDbPersistence: async () => {},
  onSnapshot: (target: { id?: string }, ...rest: unknown[]) => {
    // Only the todos' listener, a query's; the snooze counts' is on one doc.
    if (target.id !== undefined) return () => {};
    sendSnapshot = rest.find((arg) => typeof arg === "function") as (
      snap: unknown,
    ) => void;
    return () => {};
  },
  writeBatch: () => {
    const writes: Write[] = [];
    return {
      set: (ref: { id: string }, fields: Fields) =>
        writes.push({ id: ref.id, fields }),
      commit: () => {
        batches.push(writes);
        return commitBatch(writes);
      },
    };
  },
}));
mock.module("firebase/auth", () => ({
  ...realAuth,
  onAuthStateChanged: (_auth: unknown, listener: typeof tellAuth) => {
    tellAuth = listener;
    return () => {};
  },
  signInWithCredential: async () => ({ user: { uid: "me" } }),
}));
mock.module("firebase/functions", () => ({
  ...realFunctions,
  httpsCallable: () => () => deleteOnServer(),
}));
mock.module("./firebase", () => ({
  ...realFirebase,
  auth: () => ({ signOut: async () => {} }),
  functions: () => ({}),
  clearDbCache: async () => {},
  db: () => ({}),
  usesEmulators: () => true,
}));

const { TodoStoreHolder } = await import("./store-holder");
const { BATCH_WRITES } = await import("./batches");
const { FirestoreTodoStore, LocalTodoStore } = await import("./todo-store");

const saved = new Map<string, string>();
const originalStorage = Object.getOwnPropertyDescriptor(
  globalThis,
  "localStorage",
);
const originalConsoleError = console.error;

beforeEach(() => {
  saved.clear();
  account.clear();
  batches.length = 0;
  offline = false;
  commitBatch = async (writes) => land(writes);
  Object.assign(globalThis, { window: globalThis });
  Object.defineProperty(globalThis, "localStorage", {
    configurable: true,
    writable: true,
    value: {
      getItem: (key: string) => saved.get(key) ?? null,
      setItem: (key: string, value: string) => saved.set(key, value),
      removeItem: (key: string) => saved.delete(key),
    },
  });
});

afterAll(() => {
  console.error = originalConsoleError;
  Reflect.deleteProperty(globalThis, "window");
  if (originalStorage) {
    Object.defineProperty(globalThis, "localStorage", originalStorage);
  } else {
    Reflect.deleteProperty(globalThis, "localStorage");
  }
});

function openTab(): InstanceType<typeof LocalTodoStore> {
  const store = new LocalTodoStore();
  store.hydrate();
  return store;
}

function accountStore(todos: Todo[]): InstanceType<typeof FirestoreTodoStore> {
  for (const todo of todos) account.set(todo.id, { ...todo });
  const store = new FirestoreTodoStore("me");
  sendSnapshot?.({ docs: docs(), metadata: { fromCache: false } });
  return store;
}

test("the todos are known only once a saved sign-in is confirmed and the account is read", () => {
  const holder = new TodoStoreHolder();
  const heard: boolean[] = [];
  holder.subscribe(() => heard.push(holder.isLoaded()));
  holder.hydrate();
  expect(holder.isLoaded()).toBe(false);
  tellAuth({ uid: "me" });
  expect(holder.isLoaded()).toBe(false);
  sendSnapshot?.({ docs: [], metadata: { fromCache: true } });
  expect(holder.isLoaded()).toBe(true);
  expect(heard.at(-1)).toBe(true);
  expect(heard.filter((loaded) => loaded)).toHaveLength(1);
});

test("signed out, this device's todos are known once Firebase says nobody is signed in", () => {
  const holder = new TodoStoreHolder();
  holder.hydrate();
  let heard = false;
  holder.subscribe(() => {
    heard = holder.isLoaded();
  });
  expect(holder.isLoaded()).toBe(false);
  tellAuth(null);
  expect(heard).toBe(true);
});

test("clearing done todos returns them before the server answers, and undo wins", async () => {
  const done: Todo = { ...newTodo("done"), state: "DONE" };
  const active = newTodo("active");
  const store = accountStore([done, active]);
  const answers: (() => void)[] = [];
  commitBatch = (writes) =>
    new Promise((resolve) => {
      answers.push(() => {
        land(writes);
        resolve();
      });
    });
  const cleared = store.clearAllDone();
  expect(cleared).toEqual([done]);
  expect(store.getTodos()).toEqual([active]);

  const restoring = store.restoreMany(cleared);
  expect(store.getTodos().map((todo) => todo.id)).toContain(done.id);
  for (const answer of answers) answer();
  await restoring;
  expect(account.get(done.id)).toMatchObject({ text: "done", deleted: false });
});

test("a rejected clear is logged", async () => {
  const logged = mock(() => {});
  console.error = logged;
  commitBatch = async () => {
    throw new Error("rejected");
  };
  accountStore([{ ...newTodo("done"), state: "DONE" }]).clearAllDone();
  await Bun.sleep(0);
  expect(logged).toHaveBeenCalledTimes(1);
});

function snapshotNow(): void {
  const live = docs().filter((entry) => entry.data().deleted !== true);
  sendSnapshot?.({ docs: live, metadata: { fromCache: false } });
}

test("a change saved in several batches shows whole while part of it has landed", async () => {
  const done = Array.from({ length: BATCH_WRITES * 2 + 1 }, (_, index) => ({
    ...newTodo(`done ${index}`),
    state: "DONE" as const,
  }));
  const active = newTodo("active");
  const store = accountStore([...done, active]);
  const answers: (() => void)[] = [];
  commitBatch = (writes) =>
    new Promise((resolve) => {
      answers.push(() => {
        land(writes);
        snapshotNow();
        resolve();
      });
    });
  store.clearAllDone();
  expect(batches.map((batch) => batch.length)).toEqual([50, 50, 1]);
  const seen: number[] = [];
  store.subscribe(() => seen.push(store.getTodos().length));
  answers[0]?.();
  expect(store.getTodos()).toEqual([active]);
  expect(seen).toEqual([]);

  // An edit made meanwhile stays, and a restore takes the clear back.
  const edited = { ...active, text: "edited" };
  void store.update(edited);
  account.set(active.id, { ...edited });
  void store.restoreMany(done);
  for (const answer of answers.slice(1)) answer();
  await Bun.sleep(0);
  expect(store.getTodos()).toHaveLength(done.length + 1);
  expect(store.getTodos().find((todo) => todo.id === active.id)?.text).toBe(
    "edited",
  );
});

test("undoing a big clear before it has landed never hides a row again", async () => {
  const done = Array.from({ length: BATCH_WRITES * 2 + 20 }, (_, index) => ({
    ...newTodo(`done ${index}`),
    state: "DONE" as const,
  }));
  const store = accountStore(done);
  let landed = Promise.resolve();
  commitBatch = (writes) => {
    landed = landed
      .then(() => Bun.sleep(1))
      .then(() => {
        land(writes);
        snapshotNow();
      });
    return landed;
  };
  const cleared = store.clearAllDone();
  const seen = new Set<number>();
  store.subscribe(() => seen.add(store.getTodos().length));
  await store.restoreMany(cleared);
  expect([...seen]).toEqual([done.length]);

  // Once all is saved, another device's changes show again.
  account.set(done[0]?.id ?? "", { ...done[0], text: "from elsewhere" });
  snapshotNow();
  expect(store.getTodos().map((todo) => todo.text)).toContain("from elsewhere");
});

test("a refused change in several batches shows the account's todos again", async () => {
  console.error = mock(() => {});
  const done = Array.from({ length: BATCH_WRITES + 1 }, (_, index) => ({
    ...newTodo(`done ${index}`),
    state: "DONE" as const,
  }));
  const store = accountStore(done);
  commitBatch = async () => {
    throw new Error("rejected");
  };
  store.clearAllDone();
  expect(store.getTodos()).toEqual([]);
  await Bun.sleep(0);
  expect(store.getTodos()).toHaveLength(done.length);
});

function signedIn(): InstanceType<typeof TodoStoreHolder> {
  const holder = new TodoStoreHolder();
  tellAuth(null);
  holder.hydrate();
  tellAuth({ uid: "me" });
  return holder;
}

function onDevice(): string[] {
  return openTab()
    .getTodos()
    .map((todo) => todo.text)
    .sort();
}

describe("deleting the account but keeping its todos", () => {
  test("a retry keeps them when the first try deleted everything but its answer was lost", async () => {
    for (const todo of [newTodo("one"), newTodo("two")]) {
      account.set(todo.id, { ...todo });
    }
    const holder = signedIn();
    deleteOnServer = async () => {
      account.clear();
      throw new Error("deadline-exceeded");
    };
    await expect(holder.deleteAccount(true)).rejects.toThrow("deadline");
    expect(onDevice()).toEqual([]);
    deleteOnServer = async () => {};
    await holder.deleteAccount(true);
    expect(onDevice()).toEqual(["one", "two"]);
  });

  test("an unreachable server stops the delete before it is asked for", async () => {
    const holder = signedIn();
    offline = true;
    let asked = false;
    deleteOnServer = async () => {
      asked = true;
    };
    await expect(holder.deleteAccount(true)).rejects.toThrow("offline");
    expect(asked).toBe(false);
  });

  test("todos of a failed try are forgotten on sign-out", async () => {
    const todo = newTodo("mine");
    account.set(todo.id, { ...todo });
    const holder = signedIn();
    deleteOnServer = async () => {
      account.clear();
      throw new Error("lost");
    };
    await expect(holder.deleteAccount(true)).rejects.toThrow("lost");
    await holder.signOut(true);
    tellAuth({ uid: "me" });
    deleteOnServer = async () => {};
    await holder.deleteAccount(true);
    expect(onDevice()).toEqual([]);
  });
});
