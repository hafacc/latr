import { afterAll, beforeEach, describe, expect, test } from "bun:test";
import type { Repeat } from "./repeat";
import { newTodo, type Todo, withDone } from "./todo";
import { LocalTodoStore, upsert } from "./todo-store";

const DAILY: Repeat = {
  every: 1,
  unit: "day",
  weekday: 1,
  monthDay: 1,
  at: "09:00",
  anchor: "2026-10-20",
};

const STORAGE_KEY = "latr:todos:v1";
const saved = new Map<string, string>();
let storageFails = false;

function checkStorage(): void {
  if (storageFails) throw new Error("storage is off");
}

beforeEach(() => {
  saved.clear();
  storageFails = false;
  Object.assign(globalThis, {
    window: globalThis,
    localStorage: {
      getItem: (key: string) => {
        checkStorage();
        return saved.get(key) ?? null;
      },
      setItem: (key: string, value: string) => {
        checkStorage();
        saved.set(key, value);
      },
      removeItem: (key: string) => saved.delete(key),
    },
  });
});

afterAll(() => {
  Reflect.deleteProperty(globalThis, "window");
  Reflect.deleteProperty(globalThis, "localStorage");
});

function reload(): LocalTodoStore {
  const store = new LocalTodoStore();
  store.hydrate();
  return store;
}

describe("LocalTodoStore", () => {
  test("keeps the repeat fields across a reload", async () => {
    const store = reload();
    const todo: Todo = {
      ...newTodo("Water the plants"),
      repeat: DAILY,
      repeatSpawned: true,
      occurrence: "2026-10-21T09:00:00",
    };
    await store.insert(todo);
    const [back] = reload().getTodos();
    expect(back.repeat).toEqual(DAILY);
    expect(back.repeatSpawned).toBe(true);
    expect(back.occurrence).toBe("2026-10-21T09:00:00");
  });

  test("a row saved by an older build reads as a one-off", () => {
    saved.set(
      STORAGE_KEY,
      JSON.stringify([{ id: "a", text: "x", state: "ACTIVE", deleted: false }]),
    );
    const [back] = reload().getTodos();
    expect(back.repeat).toBeNull();
    expect(back.repeatSpawned).toBe(false);
    expect(back.occurrence).toBeNull();
  });

  test("completing and undoing a repeating todo", async () => {
    const store = reload();
    const todo: Todo = { ...newTodo("Water the plants"), repeat: DAILY };
    await store.insert(todo);
    const { done, spawned } = withDone(todo, Date.now(), "copy");
    if (!spawned) throw new Error("expected a copy");
    await store.apply([done, spawned], []);
    expect(store.getTodos().map((t) => t.id)).toEqual(["copy", todo.id]);
    await store.apply([todo], [spawned]);
    expect(store.getTodos()).toEqual([todo]);
    expect(
      store.getWithTombstones().find((t) => t.id === "copy")?.deleted,
    ).toBe(true);
  });
});

describe("LocalTodoStore in two tabs", () => {
  const texts = (store: LocalTodoStore): string[] =>
    store
      .getTodos()
      .map((todo) => todo.text)
      .sort();

  // Browsers send this only to the tabs that didn't make the change.
  function notify(): void {
    window.dispatchEvent(
      Object.assign(new Event("storage"), { key: STORAGE_KEY }),
    );
  }

  test("both keep what the other adds", async () => {
    const [one, two] = [reload(), reload()];
    await one.insert(newTodo("one"));
    await two.insert(newTodo("two"));
    expect(texts(reload())).toEqual(["one", "two"]);
  });

  test("typing in one keeps the other's change to another todo", async () => {
    const [typed, other] = [newTodo("typed"), newTodo("other")];
    await reload().apply([typed, other], []);
    const [one, two] = [reload(), reload()];
    await one.update({ ...typed, text: "typed m" });
    await two.update({ ...other, text: "changed" });
    await one.update({ ...typed, text: "typed more" });
    expect(texts(reload())).toEqual(["changed", "typed more"]);
  });

  test("a delete outlives the other's later changes", async () => {
    const [gone, kept] = [newTodo("gone"), newTodo("kept")];
    await reload().apply([gone, kept], []);
    const [one, two] = [reload(), reload()];
    await one.delete(gone);
    await two.update({ ...kept, text: "edited" });
    await two.update({ ...gone, text: "typed late" });
    const after = reload();
    expect(texts(after)).toEqual(["edited"]);
    expect(
      after.getWithTombstones().find((todo) => todo.id === gone.id)?.deleted,
    ).toBe(true);
  });

  test("one shows the other's changes, until disposed", async () => {
    const [one, two] = [reload(), reload()];
    let changes = 0;
    one.subscribe(() => changes++);
    await two.insert(newTodo("two"));
    notify();
    expect(texts(one)).toEqual(["two"]);
    expect(changes).toBe(1);
    one.dispose();
    await two.insert(newTodo("three"));
    notify();
    expect(texts(one)).toEqual(["two"]);
  });

  test("changes storage refuses stay, and join the latest copy once it works", async () => {
    const [one, two] = [reload(), reload()];
    const removed = newTodo("removed");
    await one.insert(removed);
    storageFails = true;
    await one.insert(newTodo("offline"));
    await one.delete(removed);
    expect(texts(one)).toEqual(["offline"]);
    storageFails = false;
    await two.insert(newTodo("two"));
    await one.insert(newTodo("later"));
    expect(texts(reload())).toEqual(["later", "offline", "two"]);
  });

  test("forgetting moved rows keeps those changed or added since", async () => {
    const [moved, edited] = [newTodo("moved"), newTodo("edited")];
    await reload().apply([moved, edited], []);
    const [one, two] = [reload(), reload()];
    const read = one.getWithTombstones();
    await two.update({ ...edited, text: "edited since" });
    await two.insert(newTodo("added"));
    one.forget(read);
    expect(texts(reload())).toEqual(["added", "edited since"]);
  });
});

describe("upsert", () => {
  test("replaces known rows and puts new ones on top", () => {
    const first = newTodo("a");
    const second = newTodo("b");
    const changed = { ...first, text: "A" };
    expect(upsert([first], [changed, second])).toEqual([second, changed]);
  });
});
