import { maskWebLinks } from "./web-links";

/** A `#tag`, as UTF-16 offsets covering the `#` and the name. */
export type TagSpan = { start: number; end: number };

// Shared spec with Android's Tags.kt, pinned by testdata/tag-fixtures.json.
const NAME_CHAR = /[\p{L}\p{Nd}\p{M}_-]/u;
const LETTER = /\p{L}/u;
const WHITESPACE = /\s/u;
const OPENERS = new Set(["(", "[", "{", '"', "'", "*", "_", "“", "‘", "«"]);
const TRAILING = new Set(["_", "-"]);

function startsTag(prev: string | undefined): boolean {
  return prev === undefined || WHITESPACE.test(prev) || OPENERS.has(prev);
}

/** Every `#tag` in `text`: a `#` at a word start followed by a name that starts with a letter. */
export function parseTags(text: string): TagSpan[] {
  if (!text.includes("#")) return [];
  const tags: TagSpan[] = [];
  let i = 0;
  while (i < text.length) {
    if (text[i] !== "#" || !startsTag(text[i - 1])) {
      i++;
      continue;
    }
    let end = i + 1;
    let lastKept = i + 1;
    const first = text.codePointAt(end);
    const leadingLetter =
      first !== undefined && LETTER.test(String.fromCodePoint(first));
    while (end < text.length) {
      const char = String.fromCodePoint(text.codePointAt(end) as number);
      if (!NAME_CHAR.test(char)) break;
      end += char.length;
      if (!TRAILING.has(char)) lastKept = end;
    }
    if (leadingLetter) tags.push({ start: i, end: lastKept });
    i = Math.max(end, i + 1);
  }
  return tags;
}

/** A `#tag` being typed: `start` is its `#`, the caret ends the name typed so far. */
export type TypedTag = { start: number; prefix: string };

/** The tag being typed at the caret: from its `#` to the caret, whatever follows; the name is still empty or starts with a letter. */
export function typingTag(text: string, caret: number): TypedTag | null {
  if (caret <= 0) return null;
  const start = text.lastIndexOf("#", caret - 1);
  if (start < 0 || !startsTag(text[start - 1])) return null;
  const prefix = text.slice(start + 1, caret);
  const first = prefix.codePointAt(0);
  if (first !== undefined && !LETTER.test(String.fromCodePoint(first))) {
    return null;
  }
  for (const char of prefix) {
    if (!NAME_CHAR.test(char)) return null;
  }
  return { start, prefix };
}

/** A text that may hold tags, and when it last changed (epoch milliseconds), as a todo has. */
export type TaggedText = { text: string; modifiedAt: number };

/** Tag names (without `#`) by lowercased name: the first spelling seen and when a text last used it. */
export type TagUses = Map<string, { name: string; usedAt: number }>;

/** When each tag was last used: the newest `modifiedAt` of the `texts` holding it. */
export function tagUses(texts: Iterable<TaggedText>): TagUses {
  const uses: TagUses = new Map();
  for (const { text, modifiedAt } of texts) {
    for (const name of tagNames(text)) {
      const key = name.toLowerCase();
      const entry = uses.get(key);
      if (entry) entry.usedAt = Math.max(entry.usedAt, modifiedAt);
      else uses.set(key, { name, usedAt: modifiedAt });
    }
  }
  return uses;
}

function tagNames(text: string): Set<string> {
  if (!text.includes("#")) return new Set();
  const seen = new Map<string, string>();
  for (const tag of parseTags(maskWebLinks(text))) {
    const name = text.slice(tag.start + 1, tag.end);
    const key = name.toLowerCase();
    if (!seen.has(key)) seen.set(key, name);
  }
  return new Set(seen.values());
}

/**
 * Known tags starting with `prefix` (ignoring case), most recently used first, then by name.
 *
 * `ownText` is the saved text of the todo being edited: its tags are left out, being
 * there already (and so is the half-typed one it holds). A tag spelled exactly as typed
 * is left out too.
 */
export function suggestTags(
  uses: TagUses,
  ownText: string,
  prefix: string,
  limit = 5,
): string[] {
  const own = new Set([...tagNames(ownText)].map((name) => name.toLowerCase()));
  const wanted = prefix.toLowerCase();
  const matches: { name: string; key: string; usedAt: number }[] = [];
  for (const [key, { name, usedAt }] of uses) {
    if (!own.has(key) && key.startsWith(wanted) && key !== wanted) {
      matches.push({ name, key, usedAt });
    }
  }
  matches.sort(
    (left, right) =>
      right.usedAt - left.usedAt ||
      (left.key < right.key ? -1 : left.key > right.key ? 1 : 0),
  );
  return matches.slice(0, limit).map((match) => match.name);
}

/** `text` with the typed tag replaced by `#name` and a space, caret after the space. */
export function completeTag(
  text: string,
  typed: TypedTag,
  caret: number,
  name: string,
): { text: string; caret: number } {
  const before = text.slice(0, typed.start);
  const after = text.slice(caret);
  const tag = `#${name}`;
  if (after.startsWith(" ")) {
    return {
      text: before + tag + after,
      caret: before.length + tag.length + 1,
    };
  } else {
    return {
      text: `${before}${tag} ${after}`,
      caret: before.length + tag.length + 1,
    };
  }
}

const NOT_KEY_CHARS = /[^\p{L}\p{Nd}\p{M}_]+/gu;
const KEY_EDGES = /^[-_]+|[-_]+$/g;

/**
 * The key a tag name (without `#`) matches by: lower case, each run of anything but letters,
 * digits, marks and `_` as one `-`, `-` and `_` trimmed from the ends. `Read-Later` and
 * `read--later` both give `read-later`.
 */
export function tagKey(name: string): string {
  return name.toLowerCase().replace(NOT_KEY_CHARS, "-").replace(KEY_EDGES, "");
}

/** The tags in `text` by {@link tagKey}, in tag order, each with its first spelling (without `#`). */
export function tagSpellings(text: string): Map<string, string> {
  if (!text.includes("#")) return new Map();
  const spellings = new Map<string, string>();
  for (const tag of parseTags(maskWebLinks(text))) {
    const name = text.slice(tag.start + 1, tag.end);
    const key = tagKey(name);
    if (!spellings.has(key)) spellings.set(key, name);
  }
  return spellings;
}
