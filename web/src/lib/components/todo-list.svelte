<!-- @component The current list as inbox draws it: a card of rows per heading, Active's todos sharing a tag folded into bundles; an open bundle lifts out of its card while the rest dims, and a tap on the rest closes it. Rows joining or leaving the list grow in or collapse out. -->
<script lang="ts">
import CheckCheck from "@lucide/svelte/icons/check-check";
import { untrack } from "svelte";
import { getAppState } from "../utils/app-state.svelte";
import {
  type Bucket,
  firstEntries,
  type GroupEntry,
  groupForFilter,
} from "../utils/group";
import { dialogOpen, isEditableTarget } from "../utils/keyboard";
import { afterPaint, FIRST_ROWS, nextLimit } from "../utils/pieces";
import {
  heldInPlace,
  matchesFilter,
  rankBySearch,
  sortForFilter,
  type Todo,
} from "../utils/todo";
import BundleRow from "./bundle-row.svelte";
import { ListedRows } from "./row-motion";
import TodoRow from "./todo-row.svelte";

type BundleEntry = Extract<GroupEntry, { kind: "bundle" }>;
type Chunk =
  | { kind: "card"; key: string; entries: GroupEntry[] }
  | { kind: "bundle"; key: string; bundle: BundleEntry };
type Section = {
  key: string;
  title: string;
  count: number;
  doneAll: string[] | null;
  chunks: Chunk[];
};

// Rows and closed bundles sit joined in a heading's card: shared dividers, rounded only at its ends.
const JOINED =
  "border-t border-separator first:border-t-0 first:rounded-t-card last:rounded-b-card";
// A row takes its rounding from the wrapper that joins it to its card.
const IN_CARD = "rounded-[inherit]";

const app = getAppState();
const searching = $derived(app.search.trim().length > 0);

// The focused todo as the list places it: its place from before the edit, until focus leaves.
let held = $state.raw<Todo | null>(null);
let heldPrevious: Todo | null = null;
$effect.pre(() => {
  const focusId = app.focusId;
  const live = focusId
    ? app.todos.find((todo) => todo.id === focusId)
    : undefined;
  untrack(() => {
    if (!live) held = null;
    else if (!held || !heldPrevious || held.id !== live.id) held = live;
    else if (live !== heldPrevious)
      held = heldInPlace(held, heldPrevious, live);
    heldPrevious = live ?? null;
  });
});
const placed = $derived.by(() => {
  const heldTodo = held;
  return heldTodo
    ? app.todos.map((todo) => (todo.id === heldTodo.id ? heldTodo : todo))
    : app.todos;
});
const liveById = $derived(new Map(app.todos.map((todo) => [todo.id, todo])));
function live(todo: Todo): Todo {
  return liveById.get(todo.id) ?? todo;
}

// Search covers every list: Active, Snoozed and Done.
const ranked = $derived(
  searching ? rankBySearch(placed, app.search).map(live) : [],
);
const groups = $derived<Bucket[]>(
  searching
    ? []
    : groupForFilter(
        sortForFilter(
          placed.filter((todo) => matchesFilter(todo, app.filter, app.now)),
          app.filter,
        ),
        app.filter,
        app.now,
      ),
);

// A long list is drawn in pieces from the top, so drawing it never holds up the page; another list or search starts over.
let limit = $derived.by(() => {
  void app.filter;
  void app.search;
  return FIRST_ROWS;
});
const total = $derived(
  ranked.length +
    groups.reduce((count, bucket) => count + bucket.entries.length, 0),
);
let nearEnd = $state(false);
const focusUndrawn = $derived(
  app.focusId !== null && undrawnIds().includes(app.focusId),
);
$effect(() => {
  const next = nextLimit(limit, total, nearEnd || focusUndrawn);
  if (next === null) return;
  return afterPaint(() => {
    limit = next;
  });
});
app.undrawnIds = undrawnIds;
function undrawnIds(): string[] {
  return [
    ...ranked.slice(limit).map((todo) => todo.id),
    ...groups
      .flatMap((bucket) => bucket.entries)
      .slice(limit)
      .flatMap((entry) => (entry.kind === "todo" ? [entry.todo.id] : [])),
  ];
}
function watchEnd(end: Element) {
  const observer = new IntersectionObserver(
    (entries) => {
      nearEnd = entries.at(-1)?.isIntersecting ?? false;
    },
    { rootMargin: "0px 0px 2000px" },
  );
  observer.observe(end);
  return () => observer.disconnect();
}

function entryKey(entry: GroupEntry): string {
  return entry.kind === "todo" ? entry.todo.id : `bundle:${entry.key}`;
}

// A heading is one card of rows and closed bundles; the open bundle lifts out of it, splitting it.
// Cards are keyed by their place under the heading, so finishing a card's top row keeps it.
function sectionOf(bucket: Bucket): Section {
  const chunks: Chunk[] = [];
  let card: GroupEntry[] = [];
  const endCard = () => {
    if (card.length === 0) return;
    chunks.push({
      kind: "card",
      key: `card:${bucket.key}:${chunks.length}`,
      entries: card,
    });
    card = [];
  };
  for (const entry of bucket.entries) {
    if (entry.kind === "bundle" && entry.key === app.openBundle) {
      endCard();
      chunks.push({ kind: "bundle", key: entryKey(entry), bundle: entry });
    } else {
      card.push(entry);
    }
  }
  endCard();
  return {
    key: bucket.key,
    title: bucket.label,
    count: bucket.todos.length,
    doneAll:
      app.filter === "ACTIVE" && !bucket.pinned
        ? bucket.todos.map((todo) => todo.id)
        : null,
    chunks,
  };
}

const sections = $derived(firstEntries(groups, limit).map(sectionOf));
const bundleKeys = $derived(
  groups.flatMap((bucket) =>
    bucket.entries.flatMap((entry) =>
      entry.kind === "bundle" ? [entry.key] : [],
    ),
  ),
);
// While a bundle is open, everything else dims.
const spotlight = $derived(app.openBundle !== null);

// A bundle that went (too few todos left with its tag) is no longer open.
$effect(() => {
  const open = app.openBundle;
  if (open !== null && !bundleKeys.includes(open)) {
    untrack(() => app.setOpenBundle(null));
  }
});

// Editing a todo elsewhere closes the open bundle.
$effect(() => {
  const { focusId, openBundle } = app;
  if (focusId === null || openBundle === null) return;
  const inside = groups.some((bucket) =>
    bucket.entries.some(
      (entry) =>
        entry.kind === "bundle" &&
        entry.key === openBundle &&
        entry.todos.some((todo) => todo.id === focusId),
    ),
  );
  if (!inside) untrack(() => app.setOpenBundle(null));
});

const listed = new ListedRows();
const { enter: rowIn, leave: rowOut } = listed;
$effect.pre(() => {
  const keys = new Set<string>();
  for (const todo of ranked) keys.add(todo.id);
  for (const bucket of groups) {
    for (const entry of bucket.entries) keys.add(entryKey(entry));
  }
  listed.note(keys);
});

// With a bundle open, a press on the dimmed rest closes it (ending any edit) rather than acting.
function awayFromBundle(event: Event) {
  if (app.openBundle === null) return;
  event.preventDefault();
  event.stopPropagation();
  if (event.type === "click") {
    (document.activeElement as HTMLElement | null)?.blur();
    app.setFocus(null);
    app.setOpenBundle(null);
  }
}

// The page's empty space: not the open bundle, nor a control, a floating one or a dialog included.
function onEmptySpace(event: Event): boolean {
  const { target } = event;
  return (
    target instanceof Element &&
    target.closest("main") !== null &&
    target.closest(
      "[data-bundle], header, nav, dialog, button, a, input, [role=toolbar], .fixed",
    ) === null
  );
}

// Both ends of a click count, so a text selection dragged out of the bundle leaves it open.
let pressedEmptySpace = false;

function onPageClick(event: MouseEvent) {
  if (app.openBundle === null || !pressedEmptySpace) return;
  if (onEmptySpace(event)) app.setOpenBundle(null);
}

function onKey(event: KeyboardEvent) {
  if (event.key !== "Escape" || app.openBundle === null) return;
  if (event.defaultPrevented || isEditableTarget(event.target)) return;
  if (dialogOpen()) return;
  event.preventDefault();
  app.setOpenBundle(null);
}

const emptyText = $derived.by(() => {
  if (searching) return "No todos match that search.";
  switch (app.filter) {
    case "SNOOZED":
      return "Nothing snoozed.";
    case "DONE":
      return "Nothing done yet.";
    default:
      return "Nothing to do.";
  }
});
const emptyHint = $derived.by(() => {
  if (searching) return "Try fewer words.";
  switch (app.filter) {
    case "SNOOZED":
      return "Snoozed todos wait here.";
    case "DONE":
      return "Completed todos land here.";
    default:
      return "Snoozed and done todos are in Snoozed and Done.";
  }
});
</script>

<svelte:window
  onkeydown={onKey}
  onpointerdown={(event) => {
    pressedEmptySpace = onEmptySpace(event);
  }}
  onclick={onPageClick}
/>

{#snippet entryRow(entry: GroupEntry)}
  {#if entry.kind === "todo"}
    <TodoRow todo={live(entry.todo)} class={IN_CARD} />
  {:else}
    <BundleRow
      tag={entry.key}
      name={entry.name}
      todos={entry.todos.map(live)}
      open={false}
      class={IN_CARD}
    />
  {/if}
{/snippet}

{#if sections.length === 0 && ranked.length === 0}
  <div class="pt-16 flex flex-col items-center gap-1 text-center">
    <p class="text-text">{emptyText}</p>
    <p class="text-[13px] text-text-secondary">{emptyHint}</p>
  </div>
{:else if searching}
  <div class="h-9 flex items-end px-5 pb-2.5">
    <h2 class="text-[13px] font-semibold text-text-secondary">
      Results
      <span class="font-normal text-muted tabular-nums">{ranked.length}</span>
    </h2>
  </div>
  <div class="flex flex-col rounded-card bg-surface shadow-card">
    {#each ranked.slice(0, limit) as todo (todo.id)}
      <div
        class={JOINED}
        data-move-key={todo.id}
        in:rowIn={todo.id}
        out:rowOut={todo.id}
      >
        <TodoRow {todo} showState class={IN_CARD} />
      </div>
    {/each}
  </div>
{:else}
  <!-- Another list replaces this one whole: its rows aren't joining or leaving. -->
  {#key app.filter}
    <div class="relative">
      {#each sections as section, sectionIndex (section.key)}
        <!-- svelte-ignore a11y_click_events_have_key_events, a11y_no_static_element_interactions -->
        <div
          onpointerdowncapture={awayFromBundle}
          onmousedowncapture={awayFromBundle}
          onclickcapture={awayFromBundle}
          class={[
            "flex items-end justify-between gap-2 px-5 pb-2.5 transition-opacity duration-200",
            sectionIndex === 0 ? "h-9" : "h-14",
            spotlight && "opacity-45",
          ]}
        >
          <h2 class="text-[13px] font-semibold text-text-secondary">
            {section.title}
            <span class="ml-1 font-normal text-muted tabular-nums"
              >{section.count}</span
            >
          </h2>
          {#if section.doneAll}
            {const ids = $derived(section.doneAll)}
            <button
              type="button"
              onclick={() => app.completeAll(ids)}
              aria-label={`Done all in ${section.title}`}
              class="hit-target -mb-1 -mr-2.5 h-7 flex items-center gap-1.5 px-2.5 rounded-full text-[13px] font-medium text-text-secondary hover:bg-accent-soft hover:text-accent-strong focus-visible:bg-accent-soft focus-visible:text-accent-strong transition-colors"
            >
              <CheckCheck class="w-4 h-4" aria-hidden="true" />
              Done all
            </button>
          {/if}
        </div>
        {#each section.chunks as chunk (chunk.key)}
          {#if chunk.kind === "bundle"}
            <div class="my-4">
              <BundleRow
                tag={chunk.bundle.key}
                name={chunk.bundle.name}
                todos={chunk.bundle.todos.map(live)}
                open
              />
            </div>
          {:else}
            <!-- svelte-ignore a11y_click_events_have_key_events, a11y_no_static_element_interactions -->
            <div
              onpointerdowncapture={awayFromBundle}
              onmousedowncapture={awayFromBundle}
              onclickcapture={awayFromBundle}
              class={[
                "flex flex-col rounded-card bg-surface shadow-card transition-opacity duration-200",
                spotlight && "opacity-45",
              ]}
            >
              {#each chunk.entries as entry (entryKey(entry))}
                <div
                  class={JOINED}
                  data-move-key={entryKey(entry)}
                  in:rowIn={entryKey(entry)}
                  out:rowOut={entryKey(entry)}
                >
                  {@render entryRow(entry)}
                </div>
              {/each}
            </div>
          {/if}
        {/each}
      {/each}
    </div>
  {/key}
{/if}
<div aria-hidden="true" {@attach watchEnd}></div>
