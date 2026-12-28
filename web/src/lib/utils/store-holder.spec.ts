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
let signOutOfFirebase: () => Promise<void> = async () => {};
let writesSent: () => Promise<void> = async () => {};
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
  waitForPendingWrites: () => writesSent(),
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
  auth: () => ({ signOut: () => signOutOfFirebase() }),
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
  writesSent = async () => {};
  signOutOfFirebase = async () => {};
  deleteOnServer = async () => {};
  commitBatch = async (writes) => land(writes);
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

function accountTexts(): unknown[] {
  return [...account.values()].map((fields) => fields.text).sort();
}

test("sign-in moves what another tab saved since this one read it", async () => {
  const holder = new TodoStoreHolder();
  holder.hydrate();
  await openTab().insert(newTodo("from the other tab"));
  await holder.signIn();
  expect(accountTexts()).toEqual(["from the other tab"]);
  expect(openTab().getWithTombstones()).toEqual([]);
});

test("sign-in also moves what another tab saves during the push", async () => {
  const typed = newTodo("typed");
  const otherTab = openTab();
  await otherTab.insert(typed);
  const holder = new TodoStoreHolder();
  holder.hydrate();
  commitBatch = async (writes) => {
    land(writes);
    if (batches.length === 1) {
      await otherTab.update({ ...typed, text: "typed more" });
      await otherTab.insert(newTodo("added"));
    }
  };
  await holder.signIn();
  expect(accountTexts()).toEqual(["added", "typed more"]);
  expect(openTab().getWithTombstones()).toEqual([]);
});

test("a failed push keeps the saved todos", async () => {
  await openTab().insert(newTodo("kept"));
  const holder = new TodoStoreHolder();
  holder.hydrate();
  commitBatch = async () => {
    throw new Error("rejected");
  };
  await expect(holder.signIn()).rejects.toThrow("rejected");
  expect(
    openTab()
      .getTodos()
      .map((todo) => todo.text),
  ).toEqual(["kept"]);
});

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

  /** Two todos in the account, and a delete that ends when `answer` is called. */
  function slowDelete(): { answer: () => void } {
    for (const todo of [newTodo("one"), newTodo("two")]) {
      account.set(todo.id, { ...todo });
    }
    const call = { answer: () => {} };
    deleteOnServer = () =>
      new Promise((resolve) => {
        call.answer = () => {
          account.clear();
          resolve();
        };
      });
    return call;
  }

  test("a sign-out or second delete is refused while it runs, and costs nothing", async () => {
    const call = slowDelete();
    const holder = signedIn();
    const deleting = holder.deleteAccount(true);
    await Bun.sleep(5);
    expect(holder.isDeletingAccount()).toBe(true);
    await expect(holder.signOut(true)).rejects.toThrow("being deleted");
    await expect(holder.deleteAccount(true)).rejects.toThrow("being deleted");
    await expect(holder.deleteAccount(false)).rejects.toThrow("being deleted");
    await expect(holder.signIn()).rejects.toThrow("being deleted");
    call.answer();
    await deleting;
    expect(holder.isDeletingAccount()).toBe(false);
    expect(onDevice()).toEqual(["one", "two"]);
  });

  test("the user going away while it runs, as when another tab signs out, still keeps them", async () => {
    const call = slowDelete();
    const holder = signedIn();
    const deleting = holder.deleteAccount(true);
    await Bun.sleep(5);
    tellAuth(null);
    await Bun.sleep(1);
    call.answer();
    await deleting;
    expect(onDevice()).toEqual(["one", "two"]);
  });

  test("todos of a failed try go on the device when Firebase then signs the user out", async () => {
    slowDelete();
    const holder = signedIn();
    deleteOnServer = async () => {
      account.clear();
      throw new Error("lost");
    };
    await expect(holder.deleteAccount(true)).rejects.toThrow("lost");
    expect(onDevice()).toEqual([]);
    tellAuth(null);
    expect(onDevice()).toEqual(["one", "two"]);
  });

  test("so do those of a try that fails after the user is gone", async () => {
    let fail = () => {};
    const todo = newTodo("one");
    account.set(todo.id, { ...todo });
    deleteOnServer = () =>
      new Promise((_, reject) => {
        fail = () => reject(new Error("lost"));
      });
    const holder = signedIn();
    const deleting = holder.deleteAccount(true);
    await Bun.sleep(5);
    tellAuth(null);
    expect(onDevice()).toEqual([]);
    fail();
    await expect(deleting).rejects.toThrow("lost");
    expect(onDevice()).toEqual(["one"]);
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
    signOutOfFirebase = async () => tellAuth(null);
    await holder.signOut(true);
    expect(onDevice()).toEqual([]);
    tellAuth({ uid: "me" });
    deleteOnServer = async () => {};
    await holder.deleteAccount(true);
    expect(onDevice()).toEqual([]);
  });
});

describe("todos a sign-in cut short left on the device", () => {
  const until = async (met: () => boolean) => {
    for (let turn = 0; turn < 50 && !met(); turn++) await Bun.sleep(1);
  };

  test("move into the account at the next start", async () => {
    await openTab().insert(newTodo("left behind"));
    signedIn();
    await until(() => accountTexts().length > 0 && onDevice().length === 0);
    expect(accountTexts()).toEqual(["left behind"]);
    expect(onDevice()).toEqual([]);
  });

  test("wait on the device while the server can't be reached, then move on reconnect", async () => {
    console.error = mock(() => {});
    offline = true;
    await openTab().insert(newTodo("left behind"));
    const holder = signedIn();
    await Bun.sleep(5);
    expect(onDevice()).toEqual(["left behind"]);
    expect(batches).toEqual([]);
    offline = false;
    holder.reattach();
    await until(() => onDevice().length === 0);
    expect(accountTexts()).toEqual(["left behind"]);
  });

  test("stay on the device when deleting the account kept them, until a new sign-in", async () => {
    const todo = newTodo("kept");
    account.set(todo.id, { ...todo });
    const holder = signedIn();
    deleteOnServer = async () => account.clear();
    await holder.deleteAccount(true);
    // Another tab still signed in to the deleted account.
    const other = signedIn();
    other.reattach();
    await Bun.sleep(5);
    expect(accountTexts()).toEqual([]);
    expect(onDevice()).toEqual(["kept"]);
    await other.signIn();
    expect(accountTexts()).toEqual(["kept"]);
    expect(onDevice()).toEqual([]);
  });

  test("a sign-out while they are pushed doesn't leave them on the device too", async () => {
    await openTab().insert(newTodo("mine"));
    let answer = () => {};
    commitBatch = (writes) =>
      new Promise((resolve) => {
        answer = () => {
          land(writes);
          resolve();
        };
      });
    writesSent = async () => {
      answer();
      await Bun.sleep(2);
    };
    const holder = signedIn();
    await until(() => batches.length > 0);
    expect(await holder.signOut()).toBe("done");
    expect(accountTexts()).toEqual(["mine"]);
    expect(onDevice()).toEqual([]);
  });

  test("a sign-out stops the move, leaving them on the device", async () => {
    await openTab().insert(newTodo("left behind"));
    commitBatch = () => new Promise(() => {});
    const holder = signedIn();
    await until(() => batches.length > 0);
    await holder.signOut(true);
    expect(onDevice()).toEqual(["left behind"]);
    commitBatch = async (writes) => land(writes);
    await holder.signIn();
    expect(onDevice()).toEqual([]);
  });
});
