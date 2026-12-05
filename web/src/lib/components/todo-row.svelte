<!-- @component One todo in a list, ported from inbox's row: its state dot (a tap marks it done, or active again), its text (edited in place on a click), its repeat, its snooze time or woke chip, and on desktop a floating bar of actions on hover. On touch, a swipe right snoozes (or makes it active again) and left marks it done (or deletes a done one); a long press pins or unpins it. -->
<script lang="ts" module>
import { MediaQuery } from "svelte/reactivity";

// One for every row: each instance would add its own media listener.
const touch = new MediaQuery("hover: none");
</script>

<script lang="ts">
import AlarmClockOff from "@lucide/svelte/icons/alarm-clock-off";
import Check from "@lucide/svelte/icons/check";
import Clock from "@lucide/svelte/icons/clock";
import Pin from "@lucide/svelte/icons/pin";
import PinOff from "@lucide/svelte/icons/pin-off";
import RepeatIcon from "@lucide/svelte/icons/repeat";
import Trash2 from "@lucide/svelte/icons/trash-2";
import Undo2 from "@lucide/svelte/icons/undo-2";
import { flushSync, onDestroy, untrack } from "svelte";
import type { ClassValue } from "svelte/elements";
import { getAppState } from "../utils/app-state.svelte";
import { formatListDate, formatWakeTime, lapsedMarker } from "../utils/format";
import { getModifierState } from "../utils/kbd-modifier.svelte";
import { desktop } from "../utils/media.svelte";
import { keyTime } from "../utils/position";
import { type RepeatDraft, repeatText } from "../utils/repeat";
import type { SnoozeSource } from "../utils/snooze-suggest";
import { type TodoSwipeAction, todoSwipeAction } from "../utils/swipe";
import { suggestTags } from "../utils/tags";
import { isoToEpoch, isSnoozed, ownKey, type Todo } from "../utils/todo";
import Hint from "./hint.svelte";
import { RowSwipe } from "./row-swipe.svelte";
import SnoozePopover from "./snooze-popover.svelte";
import SnoozeSheet from "./snooze-sheet.svelte";
import StateIcon from "./state-icon.svelte";
import StyledText from "./styled-text.svelte";
import SwipeBackdrop, { type SwipeLook } from "./swipe-backdrop.svelte";
import type { TextEditorHandle } from "./text-editor";
import TextEditor from "./text-editor.svelte";

let {
  todo,
  compact = false,
  showState = false,
  class: className = "",
}: {
  /** the todo shown */
  todo: Todo;
  /** the narrower row of an open bundle */
  compact?: boolean;
  /** whether it names its list (Done, Snoozed), as a search result covering every list does */
  showState?: boolean;
  /** classes added to the row */
  class?: ClassValue;
} = $props();

const SWIPE_STYLE: Record<TodoSwipeAction, SwipeLook> = {
  snooze: {
    soft: "bg-snooze-soft text-on-snooze-soft",
    strong: "bg-snooze text-on-snooze",
    label: "Snooze",
    icon: Clock,
  },
  reactivate: {
    soft: "bg-accent-soft text-accent-strong",
    strong: "bg-accent text-on-accent",
    label: "Restore",
    icon: Undo2,
  },
  done: {
    soft: "bg-done-soft text-done",
    strong: "bg-done text-on-done",
    label: "Done",
    icon: Check,
  },
  delete: {
    soft: "bg-danger-soft text-danger",
    strong: "bg-danger text-on-danger",
    label: "Delete",
    icon: Trash2,
  },
};

const actionButton =
  "relative w-8 h-8 shrink-0 flex items-center justify-center rounded-full transition-colors";
const quiet = "text-text-secondary hover:bg-surface-hover hover:text-text";

const app = getAppState();
const modifier = getModifierState();

let snoozeOpen = $state(false);
// While the editor has focus its text is owned here, so snapshot updates can't jump the cursor mid-edit.
let draft = $state("");
let isFocused = $state(false);
// The id read as the editor took focus: its blur can come as the row is torn down, past reading props.
let editedId = "";
let isHovered = $state(false);
let focusWithin = $state(false);
let row = $state<HTMLDivElement>();
let editor = $state<TextEditorHandle | null>(null);
let staticText = $state<HTMLDivElement>();
let pendingCaret: { x: number; y: number } | null = null;
// A press on a link in the text, which a long touch leaves to the browser's link menu.
let pressOnLink = false;

const focused = $derived(app.focusId === todo.id);
const editing = $derived(focused || isFocused);
const text = $derived(isFocused ? draft : todo.text);
// Hints follow focus, and fall back to hover when nothing is focused so
// you can ⌘-act on whichever row the mouse is over without clicking in.
const showHints = $derived(
  modifier.held && (focused || (app.focusId === null && isHovered)),
);
const isDone = $derived(todo.state === "DONE");
const snoozed = $derived(isSnoozed(todo, app.now));
const woke = $derived(!isDone && !snoozed && todo.snoozeUntil !== null);
const primaryLabel = $derived(isDone ? "Mark not done" : "Mark done");
const actionsShown = $derived(
  !touch.current &&
    (snoozeOpen || showHints || ((isHovered || focusWithin) && !editing)),
);
const swipeRow = $derived({ done: isDone, snoozed });
const startAction = $derived(todoSwipeAction("start", swipeRow));
const endAction = $derived(todoSwipeAction("end", swipeRow));
// Under a slid-off row stays the move it was let go with until it snaps back: the action changes
// the todo at once (Done would turn the move under it into Delete).
const swipe = new RowSwipe<TodoSwipeAction>(
  () => ({ start: startAction, end: endAction }),
  (action) => runSwipe(action),
  () => {
    navigator.vibrate?.(10);
    togglePin();
  },
  () => !editing && !pressOnLink,
);
const startStyle = $derived(
  swipe.shown.start && SWIPE_STYLE[swipe.shown.start],
);
const endStyle = $derived(swipe.shown.end && SWIPE_STYLE[swipe.shown.end]);
const sheetSnooze = $derived(touch.current || !desktop.current);

// Runs when the row is focused and again once its editor exists, whichever comes last.
$effect(() => {
  const handle = editor;
  if (!focused || !handle) return;
  untrack(() => {
    row?.scrollIntoView({ block: "nearest" });
    const pending = pendingCaret;
    pendingCaret = null;
    const hint = app.caretHint?.id === todo.id ? app.caretHint : null;
    app.caretHint = null;
    if (hint && !pending) {
      handle.focusAtEdge(hint.x, hint.edge);
    } else {
      handle.focus(
        (pending && handle.posAtCoords(pending.x, pending.y)) ?? "end",
      );
    }
  });
  // The on-screen keyboard shrinks the viewport after focus; keep the row in view.
  const onResize = () => row?.scrollIntoView({ block: "nearest" });
  window.addEventListener("resize", onResize);
  return () => window.removeEventListener("resize", onResize);
});

// Its edit can end with the editor still focused (another row's button was pressed): typing on would go unstamped.
$effect(() => {
  if (!focused && isFocused) untrack(() => editor?.blur());
});

$effect(() => {
  if (!focused) return;
  function onBlurKey(event: KeyboardEvent) {
    // The editor already took it, e.g. to close the tag dropdown.
    if (event.key === "Escape" && !event.defaultPrevented) {
      (document.activeElement as HTMLElement | null)?.blur();
    }
  }
  window.addEventListener("keydown", onBlurKey);
  return () => window.removeEventListener("keydown", onBlurKey);
});

function primaryToggle() {
  if (isDone) app.reactivate(todo.id);
  else app.markDone(todo.id);
}

function togglePin() {
  if (isDone) return;
  app.togglePinned(todo.id);
}

// An erased todo ends its edit as a delete instead; picking a time would delete it anyway.
function openSnooze() {
  if (!app.endErasedEdit(todo.id)) snoozeOpen = true;
}

function runSwipe(action: TodoSwipeAction) {
  // A swipe while editing saves the text first, as leaving the editor does.
  if (editing) editor?.blur();
  switch (action) {
    case "snooze":
      openSnooze();
      break;
    case "reactivate":
      app.reactivate(todo.id);
      break;
    case "done":
      app.markDone(todo.id);
      break;
    case "delete":
      app.removeUndoable(todo.id);
      break;
  }
}

// Ends a drag selecting the editor's text that began on the static text.
let endTextDrag: (() => void) | null = null;

onDestroy(() => endTextDrag?.());

function openEditor(caret: { x: number; y: number } | null) {
  pendingCaret = caret;
  app.setFocus(todo.id);
  // Mount and focus the editor inside this event: iOS only raises the keyboard for a focus made during the tap.
  flushSync();
}

// A press on the row around the text (above, below, beside it) opens it with the caret at the end.
function onRowMouseDown(event: MouseEvent) {
  const target = event.target as Element;
  if (editing || staticText?.contains(target)) return;
  if (target.closest("button, a, input, [role=group], [role=menu]")) return;
  if (event.button !== 0) return;
  event.preventDefault();
  if (!swipe.guarding) openEditor(null);
}

// The native mousedown focus would land on the static text, which the editor replaces mid-event.
function onTextMouseDown(event: MouseEvent) {
  if (event.button !== 0) return;
  // A long press (pinning) also sends a mousedown, which mustn't open the editor.
  if (swipe.guarding) {
    event.preventDefault();
    return;
  }
  // A link opens itself, not the editor.
  if (event.target instanceof Element && event.target.closest("a")) return;
  event.preventDefault();
  const start = { x: event.clientX, y: event.clientY };
  openEditor(start);
  // The editor mounts under the pointer mid-drag, so extend its selection by hand.
  const onMove = (move: MouseEvent) => {
    const anchor = editor?.posAtCoords(start.x, start.y);
    const head = editor?.posAtCoords(move.clientX, move.clientY);
    if (editor && anchor != null && head != null) editor.select(anchor, head);
  };
  endTextDrag?.();
  const onUp = () => {
    window.removeEventListener("mousemove", onMove);
    window.removeEventListener("mouseup", onUp);
    endTextDrag = null;
  };
  endTextDrag = onUp;
  window.addEventListener("mousemove", onMove);
  window.addEventListener("mouseup", onUp);
}

// Focus may already be on another todo (Enter started one above this), which this blur mustn't end.
function onEditorBlur() {
  const typed = draft;
  isFocused = false;
  if (app.focusId !== editedId) return;
  if (typed.trim().length === 0) app.closeBlank(editedId);
  app.setFocus(null);
}

function onPick(epoch: number, source: SnoozeSource, pickedKey?: string) {
  if (app.snooze(todo.id, epoch, source, pickedKey)) snoozeOpen = false;
}

function onRepeat(rule: RepeatDraft) {
  app.setRepeat(todo.id, rule);
  snoozeOpen = false;
}

function closeSnooze() {
  snoozeOpen = false;
}
</script>

{#snippet wokeChip(snoozeUntil: string)}
  <span
    class="h-[22px] flex items-center gap-1.5 px-2 rounded-full bg-snooze-soft text-on-snooze-soft text-xs font-medium whitespace-nowrap"
  >
    <Clock class="w-3.5 h-3.5" aria-hidden="true" />
    {lapsedMarker(isoToEpoch(snoozeUntil), app.now)}
  </span>
{/snippet}

<!-- svelte-ignore a11y_no_static_element_interactions -->
<!-- biome-ignore lint/a11y/noStaticElementInteractions: touch swipes, long presses and hover only; every action here is also a button -->
<div
  bind:this={row}
  data-todo-id={todo.id}
  onpointerdown={(event) => {
    pressOnLink = (event.target as Element).closest(".todo-text a") !== null;
    if (!editing) swipe.down(event);
  }}
  onpointermove={swipe.move}
  onpointerup={swipe.up}
  onpointercancel={swipe.cancel}
  oncontextmenu={swipe.contextMenu}
  onclickcapture={swipe.clickCapture}
  onmouseenter={() => {
    isHovered = true;
  }}
  onmouseleave={() => {
    isHovered = false;
  }}
  onfocusin={(event) => {
    // Keyboard focus only: a clicked button keeps focus, which would hold the pill shown.
    focusWithin = (event.target as Element).matches(":focus-visible");
  }}
  onfocusout={(event) => {
    // Moving within the row, its focusin decides.
    if (event.currentTarget.contains(event.relatedTarget as Node | null))
      return;
    // Focus also leaves while the row is torn down, when state can't change yet.
    queueMicrotask(() => {
      focusWithin = false;
    });
  }}
  class={[
    "group/row relative touch-pan-y touch-pinch-zoom scroll-mt-20 max-md:scroll-mt-[calc(env(safe-area-inset-top)+16px)] max-md:scroll-mb-[calc(env(safe-area-inset-bottom)+72px)]",
    swipe.dx !== 0 && "overflow-hidden",
    snoozeOpen && "z-20",
    className,
  ]}
>
  <SwipeBackdrop
    dx={swipe.dx}
    width={swipe.width}
    start={startStyle}
    end={endStyle}
  />

  <!-- svelte-ignore a11y_no_static_element_interactions -->
  <!-- biome-ignore lint/a11y/noStaticElementInteractions: a press around the text opens it, as a press on the text (a textbox) does -->
  <div
    style:transform={swipe.dx !== 0 ? `translateX(${swipe.dx}px)` : null}
    ontransitionend={() => {
      swipe.settling = false;
    }}
    onmousedown={onRowMouseDown}
    class={[
      "relative flex items-center gap-3.5 py-1 rounded-[inherit]",
      compact ? "px-4" : "pl-3.5 pr-5 max-md:pl-2.5",
      swipe.dx !== 0
        ? "bg-surface-raised shadow-raised"
        : editing
          ? "bg-surface-hover"
          : "bg-surface hover:bg-surface-hover",
      swipe.settling
        ? "transition-transform duration-200 ease-out"
        : "transition-colors duration-150",
    ]}
  >
    <button
      type="button"
      tabindex="-1"
      data-action="primary"
      onclick={primaryToggle}
      aria-label={primaryLabel}
      title={primaryLabel}
      class={[
        "group/check hit-target relative shrink-0 self-start flex items-center justify-center rounded-full select-none [-webkit-touch-callout:none] hover:bg-surface-muted transition-colors",
        compact ? "w-8 h-8 mt-2" : "w-9 h-9 mt-1.5",
      ]}
    >
      <span class={["block", showHints && "invisible"]}>
        <StateIcon {isDone} isSnoozed={snoozed} pinned={todo.pinned} />
      </span>
      {#if showHints}
        <Hint key="D" tint="text-done" />
      {/if}
    </button>

    <div class="flex-1 min-w-0 flex flex-col gap-[3px] py-[13px]">
      {#if editing}
        <div class="flex min-w-0 cursor-text">
          <TextEditor
            bind:handle={editor}
            value={text}
            onChange={(value) => {
              draft = value;
              app.edit(todo.id, value);
            }}
            onFocus={() => {
              editedId = todo.id;
              draft = todo.text;
              isFocused = true;
              app.setFocus(todo.id);
            }}
            onBlur={onEditorBlur}
            onEnter={(view) => {
              // Enter on a todo with text starts the next one above it; on an empty one it ends.
              if (draft.trim() !== "" && app.newTodoAbove(todo.id)) {
                isFocused = false;
              } else {
                view.contentDOM.blur();
              }
            }}
            enterKeyHint={app.startsTodoAbove(todo.id) ? "next" : "done"}
            tagSuggestions={(prefix) =>
              suggestTags(app.tagCounts, todo.text, prefix)}
            onTagOffer={app.offerTags}
            multiline
            placeholder="New todo"
            ariaLabel="Todo"
            class={[
              "todo-text flex-1 min-w-0 text-[14.5px] leading-[22px] max-md:text-[16px] max-md:leading-6",
              isDone ? "line-through text-text-secondary" : "text-text",
            ].join(" ")}
          />
        </div>
      {:else}
        <!-- svelte-ignore a11y_no_noninteractive_tabindex -->
        <!-- biome-ignore lint/a11y/useSemanticElements: styled text that turns into the editor when it opens -->
        <div
          bind:this={staticText}
          role="textbox"
          aria-multiline="true"
          aria-label="Todo"
          tabindex="0"
          onmousedown={onTextMouseDown}
          onfocus={() => app.setFocus(todo.id)}
          class={[
            "todo-text min-w-0 whitespace-pre-wrap break-words outline-none cursor-text text-[14.5px] leading-[22px] max-md:text-[16px] max-md:leading-6 pointer-coarse:select-none pointer-coarse:[-webkit-touch-callout:none]",
            isDone ? "line-through text-text-secondary" : "text-text",
          ]}
        >
          {#if text === ""}
            {"​"}
          {:else}
            <StyledText {text} links />
          {/if}
        </div>
      {/if}
      {#if woke && todo.snoozeUntil}
        <!-- Phones put it under the text, so it doesn't squeeze the text and repeat line. -->
        <div class="md:hidden flex">{@render wokeChip(todo.snoozeUntil)}</div>
      {/if}
      {#if !isDone && todo.repeat}
        <div
          class="flex items-center gap-1.5 text-[13px] leading-[18px] text-text-secondary"
        >
          <RepeatIcon class="w-3.5 h-3.5 shrink-0" aria-hidden="true" />
          <span class="min-w-0 truncate">{repeatText(todo.repeat)}</span>
        </div>
      {/if}
    </div>

    <div
      class={[
        "self-start mt-[13px] h-[22px] max-md:h-6 flex items-center gap-2 shrink-0 transition-opacity duration-150",
        actionsShown && "opacity-0",
      ]}
    >
      {#if snoozed && todo.snoozeUntil}
        <span
          class="flex items-center gap-1.5 text-xs font-semibold text-on-snooze-soft tabular-nums"
        >
          <Clock class="w-3.5 h-3.5" aria-hidden="true" />
          {#if showState}
            <span class="sr-only">Snoozed until</span>
          {/if}
          {formatWakeTime(isoToEpoch(todo.snoozeUntil), app.now)}
        </span>
      {:else if woke && todo.snoozeUntil}
        <span class="max-md:hidden">{@render wokeChip(todo.snoozeUntil)}</span>
      {:else if isDone}
        <span class="text-xs tabular-nums text-text-secondary">
          {#if showState}
            <span class="font-semibold text-done">Done</span>
            ·
          {/if}
          {formatListDate(keyTime(ownKey(todo)), app.now)}
        </span>
      {/if}
    </div>

    {#if touch.current}
      <!-- The swipes and the long press for screen readers, which can't swipe or hold. -->
      <div class="sr-only">
        {#if snoozed}
          <button
            type="button"
            tabindex="-1"
            onclick={() => app.reactivate(todo.id)}
          >
            Wake now
          </button>
        {/if}
        {#if isDone}
          <button
            type="button"
            tabindex="-1"
            onclick={() => app.reactivate(todo.id)}
          >
            Restore
          </button>
        {:else}
          <button type="button" tabindex="-1" onclick={openSnooze}>
            {snoozed ? "Change snooze time" : "Snooze"}
          </button>
          <button type="button" tabindex="-1" onclick={togglePin}>
            {todo.pinned ? "Unpin" : "Pin"}
          </button>
        {/if}
        <button
          type="button"
          tabindex="-1"
          onclick={() => app.removeUndoable(todo.id)}
        >
          Delete
        </button>
      </div>
    {:else}
      <!-- Kept in the page while hidden, so the ⌘ shortcuts can click its buttons. -->
      <div
        class={[
          "absolute right-3 top-1/2 -translate-y-1/2 flex items-center gap-1 rounded-full bg-surface-raised shadow-pop p-0.5",
          actionsShown
            ? "opacity-100 animate-fade-in"
            : "opacity-0 pointer-events-none",
        ]}
      >
        {#if snoozed}
          <button
            type="button"
            data-action="unsnooze"
            onclick={() => app.reactivate(todo.id)}
            class="relative h-8 flex items-center gap-1.5 px-2.5 rounded-full border border-border bg-surface text-[13px] font-medium hover:bg-surface-hover transition-colors"
          >
            <AlarmClockOff
              class={["w-4 h-4", showHints && "invisible"]}
              aria-hidden="true"
            />
            {#if showHints}
              <Hint key="S" />
            {/if}
            Wake now
          </button>
        {/if}
        {#if !isDone}
          <!-- Preventing mousedown keeps the button from taking focus, which would hold the row highlighted after a pin. -->
          <button
            type="button"
            data-action="pin"
            aria-label={todo.pinned ? "Unpin" : "Pin"}
            title={todo.pinned ? "Unpin" : "Pin"}
            aria-pressed={todo.pinned}
            onmousedown={(event) => event.preventDefault()}
            onclick={togglePin}
            class={[
              actionButton,
              todo.pinned
                ? "text-accent hover:bg-accent-soft"
                : "text-text-secondary hover:bg-accent-soft hover:text-accent",
            ]}
          >
            {#if todo.pinned}
              <PinOff class={["w-[18px] h-[18px]", showHints && "invisible"]} />
            {:else}
              <Pin class={["w-[18px] h-[18px]", showHints && "invisible"]} />
            {/if}
            {#if showHints}
              <Hint key="K" />
            {/if}
          </button>
          <div class="relative">
            <button
              type="button"
              data-action="snooze"
              aria-label={snoozed ? "Change snooze time" : "Snooze"}
              title={snoozed ? "Change snooze time" : "Snooze"}
              aria-haspopup="menu"
              aria-expanded={snoozeOpen}
              onclick={() => {
                if (snoozeOpen) snoozeOpen = false;
                else openSnooze();
              }}
              class={[
                actionButton,
                snoozeOpen
                  ? "bg-snooze-soft text-snooze"
                  : "text-text-secondary hover:bg-snooze-soft hover:text-snooze",
              ]}
            >
              <Clock
                class={[
                  "w-[18px] h-[18px]",
                  showHints && !snoozed && "invisible",
                ]}
              />
              {#if showHints && !snoozed}
                <Hint key="S" />
              {/if}
            </button>
            {#if snoozeOpen && !sheetSnooze}
              <SnoozePopover
                repeat={todo.repeat}
                {onPick}
                {onRepeat}
                onClose={closeSnooze}
              />
            {/if}
          </div>
        {/if}
        <button
          type="button"
          data-action="delete"
          aria-label="Delete"
          title="Delete"
          onclick={() => app.removeUndoable(todo.id)}
          class={[
            actionButton,
            "text-text-secondary hover:bg-danger-soft hover:text-danger",
          ]}
        >
          <Trash2
            class={["w-[18px] h-[18px]", showHints && !focused && "invisible"]}
          />
          {#if showHints && !focused}
            <Hint key="⌫" />
          {/if}
        </button>
        <button
          type="button"
          data-action="done"
          aria-label={primaryLabel}
          title={primaryLabel}
          onclick={primaryToggle}
          class={[
            actionButton,
            isDone
              ? quiet
              : "text-text-secondary hover:bg-done-soft hover:text-done",
          ]}
        >
          {#if isDone}
            <Undo2 class="w-[18px] h-[18px]" />
          {:else}
            <Check class="w-[18px] h-[18px]" />
          {/if}
        </button>
      </div>
    {/if}
  </div>
</div>

<!-- Outside the row, whose swipes and long press would take touches on the sheet. -->
{#if snoozeOpen && sheetSnooze}
  <SnoozeSheet
    subtitle={todo.text}
    repeat={todo.repeat}
    {onPick}
    {onRepeat}
    onClose={closeSnooze}
  />
{/if}
