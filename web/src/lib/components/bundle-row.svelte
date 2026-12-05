<!-- @component Active todos sharing a tag as a bundle, ported from inbox's label bundles: a row with the tag's mark, name, count, date and first texts, which a tap opens in place into a raised card listing them while the rest of the list dims. Closed, on hover it shows Pin all, Snooze all and Done all; on touch, a swipe left marks them all done and right snoozes them all, and a long press pins them all. Open, its header sticks to the top, has Pin all and Snooze all (where a pointer hovers) before Done all, and a tap on it closes the bundle. -->
<script lang="ts" module>
import { MediaQuery } from "svelte/reactivity";

// One for every bundle: each instance would add its own media listener.
const touch = new MediaQuery("hover: none");

/** How many todos an open bundle shows before "Show more". */
export const BUNDLE_SHOWN = 5;
</script>

<script lang="ts">
import Check from "@lucide/svelte/icons/check";
import CheckCheck from "@lucide/svelte/icons/check-check";
import Clock from "@lucide/svelte/icons/clock";
import { getAppState } from "../utils/app-state.svelte";
import { bundleLine } from "../utils/bundles";
import { formatListDate } from "../utils/format";
import { desktop } from "../utils/media.svelte";
import { keyTime } from "../utils/position";
import type { SnoozeSource } from "../utils/snooze-suggest";
import { stuck } from "../utils/sticky";
import {
  type BundleSwipeAction,
  bundleSwipeAction,
  bundleSwipeLabel,
} from "../utils/swipe";
import { parseTags, tagKey } from "../utils/tags";
import { activeKey, type Todo } from "../utils/todo";
import { maskWebLinks } from "../utils/web-links";
import BundleActions from "./bundle-actions.svelte";
import { grow, ListedRows } from "./row-motion";
import { RowSwipe } from "./row-swipe.svelte";
import SnoozeSheet from "./snooze-sheet.svelte";
import SwipeBackdrop, { type SwipeLook } from "./swipe-backdrop.svelte";
import TagMark from "./tag-mark.svelte";
import TodoRow from "./todo-row.svelte";

let {
  tag,
  name,
  todos,
  open,
  class: className = "",
}: {
  /** the tag's key, which names the bundle */
  tag: string;
  /** the tag as most of its todos spell it, without `#` */
  name: string;
  /** its todos, in Active order */
  todos: Todo[];
  /** whether it is open, listing its todos */
  open: boolean;
  /** classes added to the closed row */
  class?: string;
} = $props();

const app = getAppState();
const ids = $derived(todos.map((todo) => todo.id));
const count = $derived(String(todos.length));
const newest = $derived(todos[0] ? keyTime(activeKey(todos[0])) : 0);
// The bundle's own tag says nothing its name doesn't, so the line leaves it out.
const line = $derived(bundleLine(todos.map((todo) => withoutTag(todo.text))));

function withoutTag(text: string): string {
  let kept = "";
  let from = 0;
  for (const span of parseTags(maskWebLinks(text))) {
    if (tagKey(text.slice(span.start + 1, span.end)) !== tag) continue;
    kept += text.slice(from, span.start);
    from = span.end;
  }
  return (kept + text.slice(from)).replace(/\s+/g, " ");
}
const summary = $derived(
  `${todos.length} todo${todos.length === 1 ? "" : "s"}${line ? `: ${line}` : ""}`,
);
const shown = $derived(
  app.bundleShowsAll ? todos : todos.slice(0, BUNDLE_SHOWN),
);
const hidden = $derived(todos.length - shown.length);
const sheetSnooze = $derived(touch.current || !desktop.current);

let snoozeOpen = $state(false);
let hovered = $state(false);
let focusWithin = $state(false);
const actionsShown = $derived(
  !open && !touch.current && (snoozeOpen || hovered || focusWithin),
);

// Todos joining or leaving the shown ones grow in or collapse out, those "Show more" adds too.
const listed = new ListedRows();
const { enter: rowIn, leave: rowOut } = listed;
$effect.pre(() => {
  listed.note(new Set(open ? shown.map((todo) => todo.id) : []));
});

function toggleOpen() {
  app.setOpenBundle(open ? null : tag);
}

function doneAll() {
  app.completeAll(ids);
}

function pinAll() {
  app.pinAll(ids);
}

function snoozeAll(epoch: number, source: SnoozeSource, pickedKey?: string) {
  if (app.snoozeAll(ids, epoch, source, pickedKey)) snoozeOpen = false;
}

function closeSnooze() {
  snoozeOpen = false;
}

// A closed bundle's row swipes as a todo's does: left marks them all done, right snoozes them all.
// A long press, on the open bundle's header too, pins them all.
const swipe = new RowSwipe<BundleSwipeAction>(
  () => ({
    start: bundleSwipeAction("start", open),
    end: bundleSwipeAction("end", open),
  }),
  (action) => {
    if (action === "done") doneAll();
    else snoozeOpen = true;
  },
  () => {
    navigator.vibrate?.(10);
    pinAll();
  },
);
const swipeLook = $derived<Record<BundleSwipeAction, SwipeLook>>({
  snooze: {
    soft: "bg-snooze-soft text-on-snooze-soft",
    strong: "bg-snooze text-on-snooze",
    label: bundleSwipeLabel("snooze", count),
    icon: Clock,
  },
  done: {
    soft: "bg-done-soft text-done",
    strong: "bg-done text-on-done",
    label: bundleSwipeLabel("done", count),
    icon: Check,
  },
});
// The open bundle's header takes the long press itself; it doesn't swipe.
const openHeadHold = {
  onpointerdown: swipe.down,
  onpointermove: swipe.move,
  onpointerup: swipe.up,
  onpointercancel: swipe.cancel,
  oncontextmenu: swipe.contextMenu,
  onclickcapture: swipe.clickCapture,
};

// While the open bundle's header is held at the top, its todos are cut off at the header's bottom
// edge, so they go into it rather than on behind it.
function clipUnderHead(section: HTMLElement) {
  let frame: number | null = null;
  const piece = () =>
    section.querySelector<HTMLElement>(":scope > [data-bundle-piece]");
  const clip = () => {
    frame = null;
    const head = section.querySelector<HTMLElement>(
      ":scope > [data-bundle-head]",
    );
    const body = piece();
    if (!head || !body) return;
    const headRect = head.getBoundingClientRect();
    const held = headRect.top > section.getBoundingClientRect().top + 0.5;
    const top = headRect.bottom - body.getBoundingClientRect().top;
    body.style.clipPath =
      held && top > 0 ? `inset(${top}px -100vw -100vh -100vw)` : "";
  };
  const schedule = () => {
    if (frame === null) frame = requestAnimationFrame(clip);
  };
  clip();
  const resized = new ResizeObserver(schedule);
  resized.observe(section);
  window.addEventListener("scroll", schedule, { passive: true });
  window.addEventListener("resize", schedule);
  return () => {
    if (frame !== null) cancelAnimationFrame(frame);
    resized.disconnect();
    window.removeEventListener("scroll", schedule);
    window.removeEventListener("resize", schedule);
    const body = piece();
    if (body) body.style.clipPath = "";
  };
}
</script>

{#snippet head()}
  <div
    data-bundle-head
    {@attach open ? stuck : undefined}
    {...open ? openHeadHold : {}}
    class={[
      "group/row flex items-center gap-3.5 h-[68px] pl-3.5 pr-5 max-md:pl-2.5 transition-[background-color,box-shadow] duration-150",
      open &&
        "touch-pan-y pointer-coarse:select-none pointer-coarse:[-webkit-touch-callout:none]",
      open
        ? "sticky top-(--app-header) z-[5] rounded-t-raised bg-surface/80 backdrop-blur-xl backdrop-saturate-150 data-[stuck]:rounded-none data-[stuck]:bg-surface data-[stuck]:shadow-[0_6px_18px_-12px_rgb(0_0_0/0.35)]"
        : swipe.dx !== 0
          ? "relative bg-surface-raised shadow-raised rounded-[inherit]"
          : "relative bg-surface hover:bg-surface-hover rounded-[inherit]",
    ]}
  >
    <button
      type="button"
      class="absolute inset-0 w-full rounded-[inherit] outline-none focus-visible:shadow-[inset_0_0_0_2px_var(--color-focus)]"
      aria-label={`${open ? "Close" : "Open"} #${name}: ${summary}`}
      aria-expanded={open}
      onclick={toggleOpen}
    ></button>
    <!-- The swipes and the long press for screen readers, which can't swipe or hold. -->
    <div class="sr-only">
      {#if !open}
        <button type="button" tabindex="-1" onclick={doneAll}>Done all</button>
        <button
          type="button"
          tabindex="-1"
          onclick={() => {
            snoozeOpen = true;
          }}
        >
          Snooze all
        </button>
      {/if}
      <button type="button" tabindex="-1" onclick={pinAll}>Pin all</button>
    </div>
    <span class="pointer-events-none w-9 flex justify-center"
      ><TagMark size={36} /></span
    >
    <div class="flex-1 min-w-0 flex flex-col pointer-events-none">
      <div class="flex items-center gap-2 min-w-0">
        <span class="truncate text-[14.5px] font-semibold text-text"
          >{name}</span
        >
        <span class="shrink-0 text-xs tabular-nums text-muted">{count}</span>
        <span class="flex-1"></span>
        {#if !open && newest > 0}
          <span
            class={[
              "text-xs tabular-nums text-text-secondary transition-opacity duration-150",
              actionsShown && "opacity-0",
            ]}
          >
            {formatListDate(newest, app.now)}
          </span>
        {/if}
      </div>
      <!-- Open, its todos below already show what this line sums up. -->
      <div
        class={[
          "grid grid-cols-[minmax(0,1fr)] transition-[grid-template-rows,opacity] duration-200 ease-[cubic-bezier(0.33,1,0.68,1)] motion-reduce:transition-none",
          open
            ? "grid-rows-[0fr] opacity-0 starting:grid-rows-[1fr] starting:opacity-100"
            : "grid-rows-[1fr]",
        ]}
      >
        <div class="min-h-0 overflow-hidden">
          <div class="truncate pt-[3px] text-sm text-text-secondary">
            {line}
          </div>
        </div>
      </div>
    </div>
    {#if open}
      {#if !touch.current}
        <div class="contents max-md:hidden">
          <BundleActions
            {snoozeOpen}
            popover={!sheetSnooze}
            showDone={false}
            onPin={pinAll}
            onSnoozeToggle={() => {
              snoozeOpen = !snoozeOpen;
            }}
            onSnooze={snoozeAll}
            onSnoozeClose={closeSnooze}
            onDone={doneAll}
          />
        </div>
      {/if}
      <button
        type="button"
        onclick={doneAll}
        aria-label={`Done all in #${name}`}
        class="relative h-8 shrink-0 flex items-center gap-1.5 px-3 rounded-full text-[13px] font-medium text-text-secondary hover:bg-surface-hover hover:text-text transition-colors"
      >
        <CheckCheck class="w-4 h-4" aria-hidden="true" />
        Done all
      </button>
    {/if}
    {#if actionsShown}
      <div
        class="absolute right-3 top-1/2 -translate-y-1/2 flex items-center rounded-full bg-surface-raised shadow-pop p-0.5 animate-fade-in"
      >
        <BundleActions
          {snoozeOpen}
          popover={!sheetSnooze}
          onPin={pinAll}
          onSnoozeToggle={() => {
            snoozeOpen = !snoozeOpen;
          }}
          onSnooze={snoozeAll}
          onSnoozeClose={closeSnooze}
          onDone={doneAll}
        />
      </div>
    {/if}
  </div>
{/snippet}

{#if open}
  <section
    data-bundle
    aria-label={`#${name}: ${summary}`}
    class="relative"
    {@attach clipUnderHead}
  >
    {@render head()}
    <!-- The card reaches up behind the header, which sticks over it. -->
    <div
      data-bundle-piece
      class="-mt-[68px] pt-[68px] rounded-raised bg-surface shadow-raised"
    >
      {#each shown as todo, position (todo.id)}
        <div in:rowIn={todo.id} out:rowOut={todo.id}>
          <TodoRow
            {todo}
            compact
            class={[
              "border-t border-separator",
              position === shown.length - 1 &&
                hidden === 0 &&
                "rounded-b-raised",
            ]}
          />
        </div>
      {/each}
      {#if hidden > 0}
        <button
          type="button"
          out:grow
          onclick={() => {
            app.bundleShowsAll = true;
          }}
          class="w-full h-12 flex items-center justify-center gap-1.5 rounded-b-raised border-t border-separator text-[13px] font-semibold text-accent-strong hover:bg-surface-hover transition-colors"
        >
          Show {hidden} more
        </button>
      {/if}
    </div>
  </section>
{:else}
  <!-- svelte-ignore a11y_no_static_element_interactions -->
  <!-- biome-ignore lint/a11y/noStaticElementInteractions: touch swipes and long presses only; every action here is also a button -->
  <div
    data-bundle-row={tag}
    onpointerdown={swipe.down}
    onpointermove={swipe.move}
    onpointerup={swipe.up}
    onpointercancel={swipe.cancel}
    oncontextmenu={swipe.contextMenu}
    onclickcapture={swipe.clickCapture}
    onmouseenter={() => {
      hovered = true;
    }}
    onmouseleave={() => {
      hovered = false;
    }}
    onfocusin={() => {
      focusWithin = true;
    }}
    onfocusout={(event) => {
      const within = event.currentTarget.contains(
        event.relatedTarget as Node | null,
      );
      // Focus also leaves while the row is torn down, when state can't change yet.
      queueMicrotask(() => {
        focusWithin = within;
      });
    }}
    class={[
      "relative touch-pan-y pointer-coarse:select-none pointer-coarse:[-webkit-touch-callout:none]",
      swipe.dx !== 0 && "overflow-hidden",
      snoozeOpen && "z-20",
      className,
    ]}
  >
    <SwipeBackdrop
      dx={swipe.dx}
      width={swipe.width}
      start={swipe.shown.start && swipeLook[swipe.shown.start]}
      end={swipe.shown.end && swipeLook[swipe.shown.end]}
    />
    <div
      style:transform={swipe.dx !== 0 ? `translateX(${swipe.dx}px)` : null}
      ontransitionend={() => {
        swipe.settling = false;
      }}
      class={[
        "relative rounded-[inherit]",
        swipe.settling && "transition-transform duration-200 ease-out",
      ]}
    >
      {@render head()}
    </div>
  </div>
{/if}

{#if snoozeOpen && sheetSnooze}
  <SnoozeSheet
    subtitle={`#${name} · ${count} todos`}
    onPick={snoozeAll}
    onClose={closeSnooze}
  />
{/if}
