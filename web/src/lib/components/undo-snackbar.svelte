<!-- @component The one-slot pill, as inbox's: undo (5 s) after a complete, snooze, delete or Pin all; else the offer of a new version. On a phone it sits above the bar of lists, kept clear of the New todo button while that shows. -->
<script lang="ts">
import Check from "@lucide/svelte/icons/check";
import Clock from "@lucide/svelte/icons/clock";
import Pin from "@lucide/svelte/icons/pin";
import Trash2 from "@lucide/svelte/icons/trash-2";
import X from "@lucide/svelte/icons/x";
import { getAppState } from "../utils/app-state.svelte";
import { isMacPlatform } from "../utils/keyboard";
import { getPwaState } from "../utils/pwa.svelte";
import { UNDO_MS } from "../utils/store";

let {
  besideButton = false,
}: {
  /** whether the phone's New todo button is on screen, so the pill keeps clear of it */
  besideButton?: boolean;
} = $props();

const app = getAppState();
const pwa = getPwaState();

const pill = $derived(
  [
    "fixed z-30 left-1/2 -translate-x-1/2 w-max bottom-[calc(5.75rem+env(safe-area-inset-bottom))] md:bottom-5 md:max-w-[calc(100vw-2rem)] md:left-[calc(50%+var(--sidebar-reserved)/2)] flex flex-col overflow-hidden rounded-[24px] bg-snackbar text-on-snackbar shadow-pop animate-rise",
    besideButton
      ? "max-w-[calc(100vw-10.5rem-env(safe-area-inset-left)-env(safe-area-inset-right))]"
      : "max-w-[calc(100vw-2rem-env(safe-area-inset-left)-env(safe-area-inset-right))]",
  ].join(" "),
);

const label = $derived.by(() => {
  const entry = app.lastUndo;
  if (!entry) return "";
  const count = entry.todos.length;
  const many = count === 1 ? "" : ` ${count} todos`;
  if (entry.kind === "snooze") return `Snoozed${many}`;
  else if (entry.kind === "complete") return `Completed${many}`;
  else if (entry.kind === "pin") return `Pinned${many}`;
  else return `Deleted${many}`;
});
const undoButton =
  "hit-target shrink-0 h-8 flex items-center gap-2 px-3 rounded-full bg-snackbar-hover font-semibold text-snackbar-accent hover:brightness-125";
</script>

{#if app.lastUndo && app.undoExpiresAt}
  <div role="status" class={pill}>
    <div class="min-h-12 py-1.5 flex items-center gap-4 pl-4 pr-2 text-sm">
      <span class="min-w-0 flex items-center gap-2">
        {#if app.lastUndo.kind === "snooze"}
          <Clock class="w-4 h-4 shrink-0" aria-hidden="true" />
        {:else if app.lastUndo.kind === "delete"}
          <Trash2 class="w-4 h-4 shrink-0" aria-hidden="true" />
        {:else if app.lastUndo.kind === "pin"}
          <Pin class="w-4 h-4 shrink-0" aria-hidden="true" />
        {:else}
          <Check class="w-4 h-4 shrink-0" aria-hidden="true" />
        {/if}
        <span class="line-clamp-2">{label}</span>
      </span>
      <button
        type="button"
        onclick={app.undo}
        title={isMacPlatform() ? "Undo (⌘Z)" : "Undo (Ctrl+Z)"}
        aria-keyshortcuts={isMacPlatform() ? "Meta+Z" : "Control+Z"}
        class={undoButton}
      >
        Undo
      </button>
    </div>
    {#key app.undoExpiresAt}
      <div
        class="h-0.5 bg-snackbar-accent origin-left"
        style:animation="undo-drain {UNDO_MS}ms linear forwards"
      ></div>
    {/key}
  </div>
{:else if pwa.updateReady}
  <div role="status" class={pill}>
    <div class="min-h-12 py-1.5 flex items-center gap-4 pl-4 pr-2 text-sm">
      <span>New version</span>
      <button
        type="button"
        onclick={pwa.applyUpdate}
        class="hit-target shrink-0 h-8 px-3 rounded-full font-semibold text-snackbar-accent hover:bg-snackbar-hover"
      >
        Reload
      </button>
      <button
        type="button"
        onclick={pwa.dismissUpdate}
        aria-label="Dismiss"
        class="hit-target -ml-2 p-1.5 rounded-full opacity-80 hover:bg-snackbar-hover"
      >
        <X class="w-3.5 h-3.5" />
      </button>
    </div>
  </div>
{/if}
