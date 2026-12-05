import { cubicOut } from "svelte/easing";
import { prefersReducedMotion } from "svelte/motion";
import { slide, type TransitionConfig } from "svelte/transition";

/** How long a row takes to grow in or collapse out of a list, as in inbox. */
export const ROW_MOTION_MS = 200;

const STILL: TransitionConfig = { duration: 0 };

/** Grow a row open (or collapse it): height, with padding, margin and border, and opacity together; still when motion is reduced. */
export function grow(node: Element): TransitionConfig {
  if (prefersReducedMotion.current) return STILL;
  const sliding = slide(node, { duration: ROW_MOTION_MS, easing: cubicOut });
  return {
    ...sliding,
    css: (progress, remaining) =>
      `${sliding.css?.(progress, remaining) ?? ""};opacity:${progress}`,
  };
}

/**
 * Which rows a list shows, so that only a row joining or leaving the list animates: not one moving
 * between its cards, as when a bundle opens and the rows after it start a card of their own.
 */
export class ListedRows {
  #now: ReadonlySet<string> | null = null;
  #added: ReadonlySet<string> = new Set();

  /** Note the rows listed now, before the list draws them; the first rows listed are its start, not new. */
  note(keys: ReadonlySet<string>): void {
    const now = this.#now;
    if (
      now !== null &&
      keys.size === now.size &&
      [...keys].every((key) => now.has(key))
    ) {
      return;
    }
    // Rows come in during the update this note precedes; after it, a row is only moving.
    this.#added =
      now === null
        ? new Set()
        : new Set([...keys].filter((key) => !now.has(key)));
    this.#now = keys;
    queueMicrotask(() => {
      this.#added = new Set();
    });
  }

  /** A row coming in: it grows open and fades in, unless it was already listed elsewhere. */
  enter = (node: Element, key: string): TransitionConfig =>
    this.#added.has(key) ? grow(node) : STILL;

  /** A row going: it collapses and fades out, unless it is still listed elsewhere. */
  leave = (node: Element, key: string): TransitionConfig =>
    this.#now?.has(key) ? STILL : grow(node);
}
