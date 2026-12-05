<!-- @component A bundle's Pin all and Snooze all (with its menu) buttons, then Done all unless left out, ported from inbox: on a closed bundle's hover bar, and before the open bundle's own Done all. -->
<script lang="ts">
import Check from "@lucide/svelte/icons/check";
import Clock from "@lucide/svelte/icons/clock";
import Pin from "@lucide/svelte/icons/pin";
import type { SnoozeSource } from "../utils/snooze-suggest";
import SnoozePopover from "./snooze-popover.svelte";

let {
  snoozeOpen,
  popover,
  showDone = true,
  onPin,
  onSnoozeToggle,
  onSnooze,
  onSnoozeClose,
  onDone,
}: {
  /** whether Snooze all's menu is open */
  snoozeOpen: boolean;
  /** whether that menu floats by its button here (else the bundle shows it as a sheet) */
  popover: boolean;
  /** whether Done all shows */
  showDone?: boolean;
  /** pin them all */
  onPin: () => void;
  /** open or close Snooze all's menu */
  onSnoozeToggle: () => void;
  /** snooze them all, picked from the menu */
  onSnooze: (
    epochMillis: number,
    source: SnoozeSource,
    pickedKey?: string,
  ) => void;
  /** close Snooze all's menu */
  onSnoozeClose: () => void;
  /** mark them all done */
  onDone: () => void;
} = $props();

const actionButton =
  "relative w-8 h-8 shrink-0 flex items-center justify-center rounded-full transition-colors";
</script>

<div class="relative flex items-center gap-1 shrink-0">
  <button
    type="button"
    data-action="pin"
    aria-label="Pin all"
    title="Pin all"
    onclick={onPin}
    class={[
      actionButton,
      "text-text-secondary hover:bg-accent-soft hover:text-accent",
    ]}
  >
    <Pin class="w-[18px] h-[18px]" />
  </button>
  <div class="relative">
    <button
      type="button"
      data-action="snooze"
      aria-label="Snooze all"
      title="Snooze all"
      aria-haspopup="menu"
      aria-expanded={snoozeOpen}
      onclick={onSnoozeToggle}
      class={[
        actionButton,
        snoozeOpen
          ? "bg-snooze-soft text-snooze"
          : "text-text-secondary hover:bg-snooze-soft hover:text-snooze",
      ]}
    >
      <Clock class="w-[18px] h-[18px]" />
    </button>
    {#if snoozeOpen && popover}
      <SnoozePopover onPick={onSnooze} onClose={onSnoozeClose} />
    {/if}
  </div>
  {#if showDone}
    <button
      type="button"
      data-action="done"
      aria-label="Done all"
      title="Done all"
      onclick={onDone}
      class={[
        actionButton,
        "text-text-secondary hover:bg-done-soft hover:text-done",
      ]}
    >
      <Check class="w-[18px] h-[18px]" />
    </button>
  {/if}
</div>
