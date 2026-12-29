import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { newTodo } from "./todo";

type Fields = Record<string, unknown>;

const account = new Map<string, Fields>();
let deleteOnServer: () => Promise<void> = async () => {};
let tellAuth: (user: { uid: string } | null) => void = () => {};
let offline = false;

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
  getDocs: async () => ({ docs: docs() }),
  getDocsFromServer: async () => {
    if (offline) throw new Error("offline");
    return { docs: docs() };
  },
  terminate: async () => {},
  clearIndexedDbPersistence: async () => {},
  onSnapshot: () => () => {},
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
const { LocalTodoStore } = await import("./todo-store");

const saved = new Map<string, string>();
const originalStorage = Object.getOwnPropertyDescriptor(
  globalThis,
  "localStorage",
);

beforeEach(() => {
  saved.clear();
  account.clear();
  offline = false;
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
