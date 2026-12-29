<script lang="ts">
import { EditorView } from "@codemirror/view";
import X from "@lucide/svelte/icons/x";
import { flushSync, untrack } from "svelte";
import { browser } from "$app/env";
import { resolve } from "$app/paths";
import BetaWindow from "../lib/components/beta-window.svelte";
import ClearAllButton from "../lib/components/clear-all-button.svelte";
import CornerButton from "../lib/components/corner-button.svelte";
import { VIEW_META } from "../lib/components/filters";
import ListHeader from "../lib/components/list-header.svelte";
import ListSkeleton from "../lib/components/list-skeleton.svelte";
import MoreSheet from "../lib/components/more-sheet.svelte";
import PageHead from "../lib/components/page-head.svelte";
import PhoneTabBar from "../lib/components/phone-tab-bar.svelte";
import SearchField from "../lib/components/search-field.svelte";
import Sidebar from "../lib/components/sidebar.svelte";
import SyncPill from "../lib/components/sync-pill.svelte";
import TagBar from "../lib/components/tag-bar.svelte";
import TodoList from "../lib/components/todo-list.svelte";
import UndoSnackbar from "../lib/components/undo-snackbar.svelte";
import { getAppState } from "../lib/utils/app-state.svelte";
import { AuthState, setAuthState } from "../lib/utils/auth.svelte";
import {
  type ScrollInput,
  scrolledTo,
  USER_SCROLL_EVENTS,
  UserScrolls,
} from "../lib/utils/button-tuck";
import {
  dialogOpen,
  hasModifier,
  isCommandChord,
  isEditableTarget,
} from "../lib/utils/keyboard";
import { desktop } from "../lib/utils/media.svelte";
import { screenKeyboard } from "../lib/utils/screen-keyboard.svelte";
import { HOME_META, SITE_DESCRIPTION, SITE_JSON_LD } from "../lib/utils/site";
import { matchesFilter } from "../lib/utils/todo";

const SIDEBAR_COLLAPSED_KEY = "latr:sidebar:v1";

// The closing tag is split so it cannot end this block.
const jsonLd = `<script type="application/ld+json">${JSON.stringify(SITE_JSON_LD)}</${"script"}>`;

// ⌘/Ctrl+key clicks the focused (or hovered) row's data-action button.
// Actions are tried in order, so S unsnoozes a snoozed row and snoozes any other.
const SHORTCUTS: Record<string, string[]> = {
  d: ["primary"],
  s: ["unsnooze", "snooze"],
  k: ["pin"],
  backspace: ["delete"],
};

const app = getAppState();
setAuthState(new AuthState(app.holder));

// The root element's class does the folding; this follows it for the button's name.
let collapsed = $state(
  browser && document.documentElement.classList.contains("sidebar-collapsed"),
);
let moreOpen = $state(false);
// The phone's search field, open at the bottom in the bar's place.
let phoneSearching = $state(false);
let listHeader: ListHeader;
// Whether the page has scrolled under the desktop header.
let scrolled = $state(false);
// The phone's New todo button steps aside while the user scrolls the list down.
let buttonHidden = $state(false);
let lastScrollY = 0;
const userScrolls = new UserScrolls();

const view = $derived(app.filter);
const counts = $derived({
  ACTIVE: app.todos.filter((t) => matchesFilter(t, "ACTIVE", app.now)).length,
  SNOOZED: app.todos.filter((t) => matchesFilter(t, "SNOOZED", app.now)).length,
});
const clearAll = $derived(
  app.filter === "DONE" && app.todos.some((t) => t.state === "DONE")
    ? app.clearAllDone
    : null,
);
const searchOpen = $derived(phoneSearching || app.search.length > 0);
const title = $derived(
  !desktop.current && searchOpen ? "Search" : VIEW_META[view].label,
);
const buttonShown = $derived(!searchOpen);

function toggleCollapsed() {
  collapsed = document.documentElement.classList.toggle("sidebar-collapsed");
  try {
    localStorage.setItem(SIDEBAR_COLLAPSED_KEY, collapsed ? "1" : "0");
  } catch {
    // Blocked storage folds it for this visit only.
  }
}

function onSearchKey(e: KeyboardEvent) {
  if (e.key !== "/" || hasModifier(e)) return;
  if (isEditableTarget(e.target)) return;
  e.preventDefault();
  if (desktop.current) listHeader.focusSearch();
  else phoneSearching = true;
}

function onNewTodoKey(e: KeyboardEvent) {
  if (e.key !== "n" || hasModifier(e)) return;
  if (isEditableTarget(e.target)) return;
  e.preventDefault();
  newTodo();
}

function onArrowKey(e: KeyboardEvent) {
  if (e.key !== "ArrowUp" && e.key !== "ArrowDown") return;
  if (hasModifier(e)) return;
  const target = e.target as HTMLElement | null;
  const row = target?.closest<HTMLElement>("[data-todo-id]");
  // A todo not drawn yet takes the focus once its row is.
  const ids = [
    ...Array.from(
      document.querySelectorAll<HTMLElement>("[data-todo-id]"),
      (drawn) => drawn.dataset.todoId ?? "",
    ),
    ...app.undrawnIds(),
  ];
  if (ids.length === 0) return;

  // Not inside a todo row: wake from search into the first/last
  // row if the current target isn't something that owns arrow keys.
  if (!row) {
    if (isEditableTarget(target) || document.querySelector("[data-popover]"))
      return;
    e.preventDefault();
    // The todo taking focus is still being drawn.
    if (app.focusId && app.undrawnIds().includes(app.focusId)) return;
    app.setFocus(e.key === "ArrowDown" ? ids[0] : ids[ids.length - 1]);
    return;
  }

  // Inside a todo row's editor: only hand off to row-nav when the caret is
  // already on the first (or last) visual line, counting wrapped lines.
  if (!target) return;
  const view = EditorView.findFromDOM(target);
  if (!view) return;
  const { from, to, assoc, head, goalColumn } = view.state.selection.main;
  if (e.key === "ArrowUp") {
    const caret = view.coordsAtPos(from, assoc || 1);
    const first = view.coordsAtPos(0, 1);
    if (caret && first && caret.top > first.bottom - 1) return;
  } else {
    const caret = view.coordsAtPos(to, assoc || -1);
    const last = view.coordsAtPos(view.state.doc.length, -1);
    if (caret && last && caret.bottom < last.top + 1) return;
  }
  const index = ids.indexOf(row.dataset.todoId ?? "");
  const nextIndex = e.key === "ArrowUp" ? index - 1 : index + 1;
  const id = ids[nextIndex];
  if (id) {
    const left = view.contentDOM.getBoundingClientRect().left;
    // CodeMirror keeps the column a run of up/down presses started from.
    const x =
      goalColumn !== undefined
        ? left + goalColumn
        : (view.coordsAtPos(head, assoc || 1)?.left ?? left);
    app.focusFromArrow(id, x, e.key === "ArrowUp" ? "last" : "first");
    e.preventDefault();
  }
}

function onShortcutKey(e: KeyboardEvent) {
  if (!isCommandChord(e) || e.shiftKey || e.altKey) return;
  const actions = SHORTCUTS[e.key.toLowerCase()];
  if (!actions) return;
  // In a text box ⌘⌫ deletes the line, so delete only reaches a hovered row.
  if (actions.includes("delete") && isEditableTarget(e.target)) return;
  const row = app.focusId
    ? document.querySelector(`[data-todo-id="${app.focusId}"]`)
    : document.querySelector("[data-todo-id]:hover");
  const button = actions
    .map((action) =>
      row?.querySelector<HTMLButtonElement>(`[data-action="${action}"]`),
    )
    .find(Boolean);
  if (!button) return;
  e.preventDefault();
  e.stopPropagation();
  // Auto-repeat is swallowed, not acted on.
  if (e.repeat) return;
  button.click();
}

// ⌘/Ctrl+Z reverts the last action (delete, snooze, or complete) while the undo chip
// is visible. Captured even inside text inputs so a freshly-deleted row
// beats the browser's native undo of an unrelated edit.
function onUndoKey(e: KeyboardEvent) {
  if (!app.lastUndo) return;
  if (!isCommandChord(e) || e.shiftKey || e.altKey) return;
  if (e.key.toLowerCase() !== "z") return;
  e.preventDefault();
  e.stopPropagation();
  app.undo();
}

function onKey(e: KeyboardEvent) {
  if (dialogOpen()) return;
  onSearchKey(e);
  onNewTodoKey(e);
}

function onCaptureKey(e: KeyboardEvent) {
  if (dialogOpen()) return;
  onShortcutKey(e);
  onUndoKey(e);
  onArrowKey(e);
}

function newTodo() {
  phoneSearching = false;
  app.newTodo();
  // Its editor mounts and takes focus inside the tap, or iOS won't raise the keyboard.
  flushSync();
  window.scrollTo({ top: 0 });
}

function closePhoneSearch() {
  app.setSearch("");
  phoneSearching = false;
}

function onScroll() {
  const y = window.scrollY;
  scrolled = y > 4;
  const tuck = scrolledTo(
    { hidden: buttonHidden, lastY: lastScrollY },
    y,
    userScrolls.byUser(performance.now()),
  );
  buttonHidden = tuck.hidden;
  lastScrollY = tuck.lastY;
}

function showButton() {
  buttonHidden = false;
  lastScrollY = window.scrollY;
}

// The button shows again on another list, and on coming back to the app.
$effect(() => {
  void app.filter;
  untrack(showButton);
});

$effect(() => {
  const noteInput = (event: Event) => {
    userScrolls.note(event as ScrollInput, performance.now());
  };
  const release = () => userScrolls.release();
  const onVisible = () => {
    if (document.visibilityState === "visible") showButton();
  };
  for (const name of USER_SCROLL_EVENTS) {
    window.addEventListener(name, noteInput, { capture: true, passive: true });
  }
  window.addEventListener("blur", release);
  document.addEventListener("visibilitychange", onVisible);
  return () => {
    for (const name of USER_SCROLL_EVENTS) {
      window.removeEventListener(name, noteInput, { capture: true });
    }
    window.removeEventListener("blur", release);
    document.removeEventListener("visibilitychange", onVisible);
  };
});
</script>

<PageHead meta={HOME_META} />
<svelte:head> {@html jsonLd} </svelte:head>

<!-- The prerendered page is the app's empty shell, so without JavaScript this says what the app is. -->
<noscript>
  <main class="fixed inset-0 z-50 overflow-auto bg-bg px-5 py-16">
    <div class="mx-auto max-w-[560px] text-[15px] leading-relaxed">
      <h1 class="text-2xl font-semibold text-text">Latr</h1>
      <p class="mt-3 text-text-secondary">{SITE_DESCRIPTION}</p>
      <p class="mt-3 text-text-secondary">Latr needs JavaScript.</p>
      <p class="mt-3 flex gap-4">
        <a href={resolve("/privacy")} class="text-accent hover:underline"
          >Privacy</a
        >
        <a href={resolve("/support")} class="text-accent hover:underline"
          >Support</a
        >
      </p>
    </div>
  </main>
</noscript>

<!-- Capture phase so the shortcuts run before descendant listeners and before the browser's default action. -->
<svelte:window
  onkeydown={onKey}
  onkeydowncapture={onCaptureKey}
  onscroll={onScroll}
/>

<div class="min-h-dvh">
  <Sidebar
    filter={view}
    onFilter={app.setFilter}
    onNewTodo={newTodo}
    {counts}
    {collapsed}
    onToggleCollapsed={toggleCollapsed}
  />
  <main
    class="relative flex flex-col min-h-dvh min-w-0 md:pl-[var(--sidebar-reserved)] transition-[padding-left] duration-200 ease-out"
  >
    <!-- The status bar's strip, so the list never runs under the clock. -->
    <div
      aria-hidden="true"
      class="md:hidden fixed z-[11] inset-x-0 top-0 h-[env(safe-area-inset-top)] bg-bg"
    ></div>
    <header
      class="md:hidden shrink-0 pt-[env(safe-area-inset-top)] pl-[calc(1rem+env(safe-area-inset-left))] pr-[calc(1rem+env(safe-area-inset-right))]"
    >
      <div class="min-h-[4.25rem] pt-5 pb-1 pl-1 flex items-center gap-2">
        <h1
          class="flex-1 min-w-0 truncate text-[30px] leading-10 font-bold tracking-[-0.02em]"
        >
          {title}
        </h1>
        <SyncPill />
        {#if clearAll && !searchOpen}
          <ClearAllButton onClick={clearAll} />
        {/if}
      </div>
    </header>
    <ListHeader
      bind:this={listHeader}
      search={app.search}
      onSearch={app.setSearch}
      onClearAll={clearAll}
      {scrolled}
    />
    <div
      class="flex-1 pl-[calc(1rem+env(safe-area-inset-left))] pr-[calc(1rem+env(safe-area-inset-right))] md:px-12 pt-2 md:pt-4 pb-[calc(14rem+env(safe-area-inset-bottom))] md:pb-32"
    >
      <div class="w-full max-w-[760px] mx-auto">
        {#if app.loading}
          <ListSkeleton />
        {:else}
          <TodoList />
        {/if}
      </div>
    </div>
    {#if searchOpen && !desktop.current}
      <!-- Directly above the on-screen keyboard, which iOS lays over the page. -->
      <div
        style:bottom={screenKeyboard.inset > 0
          ? `${screenKeyboard.inset}px`
          : undefined}
        class="md:hidden fixed z-[13] inset-x-0 bottom-0 pt-2.5 pb-[calc(1rem+env(safe-area-inset-bottom))] pl-[calc(1rem+env(safe-area-inset-left))] pr-[calc(1rem+env(safe-area-inset-right))] flex items-center gap-2 bg-linear-to-t from-bg from-55% to-transparent pointer-events-none [&>*]:pointer-events-auto"
      >
        <div
          class="flex-1 min-w-0 h-[60px] px-[9px] flex items-center rounded-full bg-surface-raised shadow-pop"
        >
          <SearchField
            value={app.search}
            onSearch={app.setSearch}
            onLeave={closePhoneSearch}
            attach={(node) => {
              if (phoneSearching) node.focus();
            }}
            plain
            class="flex-1 min-w-0"
          />
        </div>
        <button
          type="button"
          aria-label="Close search"
          onclick={closePhoneSearch}
          class="w-[60px] h-[60px] shrink-0 flex items-center justify-center rounded-full bg-surface-raised text-text shadow-pop active:bg-surface-hover"
        >
          <X class="w-[22px] h-[22px]" aria-hidden="true" />
        </button>
      </div>
    {:else}
      <PhoneTabBar
        {moreOpen}
        onMore={() => {
          moreOpen = true;
        }}
        onSearch={() => {
          phoneSearching = true;
        }}
      />
    {/if}
    <TagBar />
    {#if buttonShown}
      <CornerButton hidden={buttonHidden} onTap={newTodo} />
    {/if}
  </main>
</div>
<UndoSnackbar
  besideButton={buttonShown && !buttonHidden && !screenKeyboard.typing}
/>
{#if moreOpen && !desktop.current}
  <MoreSheet
    onClose={() => {
      moreOpen = false;
    }}
  />
{/if}
<BetaWindow />
