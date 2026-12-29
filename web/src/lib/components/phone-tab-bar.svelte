<!-- @component The phone's bar of lists, floating at the bottom of the screen as inbox's: Active, Snoozed and Done, each an icon over its name, More for the account, and a round Search button beside it. A tap on the current tab glides the list back to its top; a sideways swipe along the tabs moves to the neighboring list, as latr's Android bar does. It steps aside while a text field has the keyboard up. -->
<script lang="ts">
import Ellipsis from "@lucide/svelte/icons/ellipsis";
import Search from "@lucide/svelte/icons/search";
import { prefersReducedMotion } from "svelte/motion";
import { getAppState } from "../utils/app-state.svelte";
import { screenKeyboard } from "../utils/screen-keyboard.svelte";
import {
  barSwipeStep,
  ClickGuard,
  lockDirection,
  type SwipeLock,
  SwipeVelocity,
} from "../utils/swipe";
import { VIEW_META, VIEWS, type View } from "./filters";

let {
  moreOpen,
  onMore,
  onSearch,
}: {
  /** whether the More sheet is open */
  moreOpen: boolean;
  /** open the More sheet */
  onMore: () => void;
  /** open search */
  onSearch: () => void;
} = $props();

const app = getAppState();

function pick(view: View) {
  if (app.filter === view) {
    window.scrollTo({
      top: 0,
      left: 0,
      behavior: prefersReducedMotion.current ? "instant" : "smooth",
    });
  } else {
    app.setFilter(view);
  }
}

let drag: { pointerId: number; x: number; y: number; lock: SwipeLock } | null =
  null;
const velocity = new SwipeVelocity();
// A swipe ends on a tab, whose click mustn't pick it; the next press's click is its own.
const clicks = new ClickGuard();

function onPointerDown(event: PointerEvent) {
  if (!event.isPrimary) return;
  clicks.clear();
  drag = {
    pointerId: event.pointerId,
    x: event.clientX,
    y: event.clientY,
    lock: "pending",
  };
  velocity.reset();
  velocity.add(event.timeStamp, event.clientX);
}

function onPointerMove(event: PointerEvent) {
  if (drag?.pointerId !== event.pointerId) return;
  velocity.add(event.timeStamp, event.clientX);
  if (drag.lock !== "pending") return;
  drag.lock = lockDirection(event.clientX - drag.x, event.clientY - drag.y);
  if (drag.lock === "horizontal") {
    clicks.hold();
    (event.currentTarget as HTMLElement).setPointerCapture(event.pointerId);
  }
}

function onPointerUp(event: PointerEvent) {
  if (drag?.pointerId !== event.pointerId) return;
  const { x, lock } = drag;
  drag = null;
  if (lock !== "horizontal") return;
  clicks.release(performance.now());
  const width = (event.currentTarget as HTMLElement).clientWidth;
  const step = barSwipeStep(
    event.clientX - x,
    width,
    velocity.velocity(event.timeStamp),
  );
  const next = VIEWS[VIEWS.indexOf(app.filter) + step];
  if (step !== 0 && next) app.setFilter(next);
}

function onPointerCancel(event: PointerEvent) {
  if (drag?.pointerId !== event.pointerId) return;
  drag = null;
  clicks.release(performance.now());
}

function onClickCapture(event: MouseEvent) {
  if (!clicks.consume(performance.now())) return;
  event.preventDefault();
  event.stopPropagation();
}

const tabClass =
  "flex-1 min-w-0 flex flex-col items-center justify-center gap-[3px] rounded-[26px] text-[11px] leading-none transition-colors duration-150";
const litClass = "bg-accent-soft text-accent-strong font-semibold";
const plainClass =
  "text-text-secondary font-medium active:bg-surface-hover hover:text-text";
</script>

<div
  class={[
    "md:hidden fixed z-[12] inset-x-0 bottom-0 pt-2.5 pb-[calc(1rem+env(safe-area-inset-bottom))] pl-[calc(1rem+env(safe-area-inset-left))] pr-[calc(1rem+env(safe-area-inset-right))] flex items-center gap-2 bg-linear-to-t from-bg from-55% to-transparent pointer-events-none transition-[translate,opacity] duration-200 ease-out",
    screenKeyboard.typing &&
      "translate-y-[calc(100%+1rem+env(safe-area-inset-bottom))] opacity-0",
  ]}
>
  <nav
    aria-label="Lists"
    onpointerdown={onPointerDown}
    onpointermove={onPointerMove}
    onpointerup={onPointerUp}
    onpointercancel={onPointerCancel}
    onclickcapture={onClickCapture}
    class={[
      "flex-1 min-w-0 h-[60px] p-1 flex rounded-full bg-surface-raised shadow-pop touch-pan-y",
      !screenKeyboard.typing && "pointer-events-auto",
    ]}
  >
    {#each VIEWS as view (view)}
      {const { label, icon: Icon } = $derived(VIEW_META[view])}
      {const current = $derived(app.filter === view)}
      <button
        type="button"
        aria-current={current ? "page" : undefined}
        onmousedown={(event) => {
          // The editor stays focused, so the list change ends its edit after dropping older undos.
          event.preventDefault();
        }}
        onclick={() => pick(view)}
        class={[tabClass, current ? litClass : plainClass]}
      >
        <Icon class="w-[22px] h-[22px]" aria-hidden="true" />
        <span class="max-w-full truncate">{label}</span>
      </button>
    {/each}
    <button
      type="button"
      aria-haspopup="dialog"
      aria-expanded={moreOpen}
      onclick={onMore}
      class={[tabClass, plainClass]}
    >
      <Ellipsis class="w-[22px] h-[22px]" aria-hidden="true" />
      <span class="max-w-full truncate">More</span>
    </button>
  </nav>
  <button
    type="button"
    aria-label="Search"
    onclick={onSearch}
    class={[
      "w-[60px] h-[60px] shrink-0 flex items-center justify-center rounded-full bg-surface-raised text-text shadow-pop active:bg-surface-hover",
      !screenKeyboard.typing && "pointer-events-auto",
    ]}
  >
    <Search class="w-[22px] h-[22px]" aria-hidden="true" />
  </button>
</div>
