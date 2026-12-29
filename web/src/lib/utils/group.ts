import { bundleByTag } from "./bundles";
import { keyTime } from "./position";
import {
  futureSection,
  pastSection,
  pastSectionBounds,
  type SectionHead,
  sectionize,
} from "./sections";
import { activeKey, type Filter, isoToEpoch, ownKey, type Todo } from "./todo";

/** An entry of a bucket: a todo on its own row, or the Active todos sharing a tag folded into a bundle. */
export type GroupEntry =
  | {
      /** one todo */
      kind: "todo";
      /** the todo */
      todo: Todo;
    }
  | {
      /** todos sharing a tag */
      kind: "bundle";
      /** the tag's key (see `tagKey`) */
      key: string;
      /** the tag as most of its todos spell it, without `#` */
      name: string;
      /** its todos, in Active order */
      todos: Todo[];
    };

/** One headed run of a list. */
export type Bucket = {
  /** key that identifies the heading */
  key: string;
  /** heading text */
  label: string;
  /** its rows and bundles, in order */
  entries: GroupEntry[];
  /** every todo under the heading, bundles' todos in their place, in order */
  todos: Todo[];
  /** The Pinned bucket, which only pinned rows move within. */
  pinned: boolean;
  /** The earliest time a row under a date heading can have; null when the bucket isn't one. */
  floor: number | null;
  /** The time rows under a date heading are before; null for Today, which runs to now. */
  ceiling: number | null;
};

function entryTodos(entry: GroupEntry): Todo[] {
  return entry.kind === "todo" ? [entry.todo] : entry.todos;
}

function bucket(
  head: SectionHead,
  entries: GroupEntry[],
  bounds: { floor: number | null; ceiling: number | null },
): Bucket {
  return {
    key: head.key,
    label: head.title,
    entries,
    todos: entries.flatMap(entryTodos),
    pinned: false,
    ...bounds,
  };
}

function pastBuckets(
  entries: readonly GroupEntry[],
  keyOf: (todo: Todo) => string,
  now: number,
): Bucket[] {
  return sectionize(entries, (entry) => {
    const [first] = entryTodos(entry);
    return pastSection(first ? keyTime(keyOf(first)) : now, now);
  }).map((section) =>
    bucket(section, section.items, pastSectionBounds(section.key, now)),
  );
}

/** `buckets` cut to their first `limit` entries in all; a bucket's `todos` stay whole, so its count does too. */
export function firstEntries(
  buckets: readonly Bucket[],
  limit: number,
): Bucket[] {
  const kept: Bucket[] = [];
  let left = limit;
  for (const whole of buckets) {
    if (left <= 0) break;
    kept.push(
      whole.entries.length <= left
        ? whole
        : { ...whole, entries: whole.entries.slice(0, left) },
    );
    left -= whole.entries.length;
  }
  return kept;
}

function singles(todos: readonly Todo[]): GroupEntry[] {
  return todos.map((todo) => ({ kind: "todo", todo }));
}

/**
 * Buckets an already-sorted list, preserving its order.
 *
 * Active: Pinned on top, then the rest with todos sharing a tag folded into bundles (see
 * `bundleByTag`), each entry under the `pastSection` of its newest todo's Active key. Done and
 * All: `pastSection` of each row's own key. Snoozed: `futureSection` of each row's snooze time.
 */
export function groupForFilter(
  sorted: readonly Todo[],
  filter: Filter,
  now: number,
): Bucket[] {
  switch (filter) {
    case "SNOOZED": {
      const snoozed = sorted.filter((todo) => todo.snoozeUntil !== null);
      return sectionize(snoozed, (todo) =>
        futureSection(isoToEpoch(todo.snoozeUntil ?? ""), now),
      ).map((section) =>
        bucket(section, singles(section.items), { floor: null, ceiling: null }),
      );
    }
    case "ACTIVE": {
      const pinned = sorted.filter((todo) => todo.pinned);
      const rest = sorted.filter((todo) => !todo.pinned);
      const buckets: Bucket[] = [];
      if (pinned.length > 0) {
        buckets.push({
          ...bucket({ key: "pinned", title: "Pinned" }, singles(pinned), {
            floor: null,
            ceiling: null,
          }),
          pinned: true,
        });
      }
      const entries: GroupEntry[] = bundleByTag(rest, (todo) => todo.text).map(
        (entry) =>
          entry.kind === "single"
            ? { kind: "todo", todo: entry.item }
            : {
                kind: "bundle",
                key: entry.key,
                name: entry.name,
                todos: entry.items,
              },
      );
      buckets.push(...pastBuckets(entries, activeKey, now));
      return buckets;
    }
    case "DONE":
    case "ALL":
      return pastBuckets(singles(sorted), ownKey, now);
  }
}
