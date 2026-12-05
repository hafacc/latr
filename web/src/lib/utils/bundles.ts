// Folding the Active list's todos that share a #tag into one bundle, ported from inbox's
// label bundles (shared/src/label-groups.ts, bundles.ts). Android util/Bundles.kt is the same;
// both run testdata/bundle-fixtures.json.

import { plainText } from "./inline-style";
import { tagSpellings } from "./tags";

/** Fewest items sharing a tag before they fold into one bundle. */
export const MIN_BUNDLE_SIZE = 2;

/** How many todo texts a closed bundle's line names. */
export const BUNDLE_LINE_ITEMS = 3;

/** A list entry: one item on its own row, or the items sharing a tag folded into a bundle. */
export type TagEntry<Item> =
  | {
      /** one item */
      kind: "single";
      /** the item */
      item: Item;
    }
  | {
      /** items sharing a tag, folded */
      kind: "bundle";
      /** the tag's key (see `tagKey`) */
      key: string;
      /** the tag as most of its items spell it, without `#` */
      name: string;
      /** its items, in list order */
      items: Item[];
    };

/**
 * Folds items, in list order (newest first), into tag bundles.
 *
 * Each item's tags count by `tagKey`. A tag on at least `minSize` items becomes one bundle, placed
 * where its first item was. An item with several such tags joins the tag on the most items (ties:
 * the lower key, by code unit). A tag left with fewer than `minSize` items after that gives them
 * back as single rows, and the choice is redone without it. A bundle's name is the spelling most
 * of its items use (ties: the first item's).
 */
export function bundleByTag<Item>(
  items: readonly Item[],
  textOf: (item: Item) => string,
  minSize = MIN_BUNDLE_SIZE,
): TagEntry<Item>[] {
  const spellings = items.map((item) => tagSpellings(textOf(item)));
  let candidates = new Set(spellings.flatMap((tags) => [...tags.keys()]));
  let assignment: (string | null)[] = [];
  for (;;) {
    const counts = new Map<string, number>();
    for (const tags of spellings) {
      for (const key of tags.keys()) {
        if (candidates.has(key)) counts.set(key, (counts.get(key) ?? 0) + 1);
      }
    }
    const eligible = new Set(
      [...counts].filter(([, count]) => count >= minSize).map(([key]) => key),
    );
    const sizes = new Map<string, number>();
    assignment = spellings.map((tags) => {
      let best: string | null = null;
      for (const key of tags.keys()) {
        if (!eligible.has(key)) continue;
        if (best === null || ranksAbove(key, best, counts)) best = key;
      }
      if (best !== null) sizes.set(best, (sizes.get(best) ?? 0) + 1);
      return best;
    });
    const tooSmall = [...sizes]
      .filter(([, size]) => size < minSize)
      .map(([key]) => key);
    if (tooSmall.length === 0) break;
    candidates = new Set(
      [...eligible].filter((key) => !tooSmall.includes(key)),
    );
  }

  const out: TagEntry<Item>[] = [];
  const bundles = new Map<string, { items: Item[]; names: string[] }>();
  for (const [index, item] of items.entries()) {
    const key = assignment[index] ?? null;
    if (key === null) {
      out.push({ kind: "single", item });
    } else {
      const name = spellings[index]?.get(key) ?? key;
      const bundle = bundles.get(key);
      if (bundle) {
        bundle.items.push(item);
        bundle.names.push(name);
      } else {
        const created = { items: [item], names: [name] };
        bundles.set(key, created);
        out.push({ kind: "bundle", key, name: "", items: created.items });
      }
    }
  }
  return out.map((entry) =>
    entry.kind === "bundle"
      ? { ...entry, name: commonest(bundles.get(entry.key)?.names ?? []) }
      : entry,
  );
}

function ranksAbove(
  key: string,
  other: string,
  counts: ReadonlyMap<string, number>,
): boolean {
  const count = counts.get(key) ?? 0;
  const otherCount = counts.get(other) ?? 0;
  if (count !== otherCount) return count > otherCount;
  else return key < other;
}

// The most frequent of `names`, the first of those tied.
function commonest(names: readonly string[]): string {
  const counts = new Map<string, number>();
  for (const name of names) counts.set(name, (counts.get(name) ?? 0) + 1);
  let best = names[0] ?? "";
  for (const [name, count] of counts) {
    if (count > (counts.get(best) ?? 0)) best = name;
  }
  return best;
}

/**
 * A closed bundle's line: `texts` (its todos' texts, in the bundle's order) with style markers
 * removed and trimmed, blank and repeated ones left out, the first {@link BUNDLE_LINE_ITEMS}
 * joined by " · ".
 */
export function bundleLine(texts: readonly string[]): string {
  const kept: string[] = [];
  for (const text of texts) {
    const trimmed = plainText(text).trim();
    if (trimmed !== "" && !kept.includes(trimmed)) kept.push(trimmed);
    if (kept.length === BUNDLE_LINE_ITEMS) break;
  }
  return kept.join(" · ");
}
