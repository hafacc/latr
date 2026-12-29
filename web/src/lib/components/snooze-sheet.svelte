<script lang="ts">
import ArrowLeft from "@lucide/svelte/icons/arrow-left";
import type { Repeat, RepeatDraft } from "../utils/repeat";
import type { SnoozeSource } from "../utils/snooze-suggest";
import Sheet from "./sheet.svelte";
import SnoozeMenu from "./snooze-menu.svelte";
import StyledText from "./styled-text.svelte";

let {
  subtitle,
  repeat = null,
  onPick,
  onRepeat,
  onClose,
}: {
  /** what is being snoozed: the todo's text, or a bundle's name and count */
  subtitle: string;
  /** the todo's repeat rule */
  repeat?: Repeat | null;
  /** set the todo's repeat rule; without it the menu offers no Repeat row */
  onRepeat?: (draft: RepeatDraft) => void;
  onPick: (
    epochMillis: number,
    source: SnoozeSource,
    pickedKey?: string,
  ) => void;
  onClose: () => void;
} = $props();

let step = $state<"menu" | "custom" | "repeat">("menu");
const title = $derived(step === "repeat" ? "Repeat" : "Snooze");
</script>

<Sheet label={title} {onClose}>
  <div class="px-5 pt-1 pb-1">
    {#if step === "repeat"}
      <div class="flex items-center gap-1.5 -ml-1.5">
        <button
          type="button"
          onclick={() => {
            step = "menu";
          }}
          aria-label="Back"
          class="w-7 h-7 flex items-center justify-center rounded-lg text-text-secondary hover:bg-surface-hover transition-colors"
        >
          <ArrowLeft class="w-4 h-4" />
        </button>
        <h2 class="m-0 text-lg font-semibold">{title}</h2>
      </div>
    {:else}
      <h2 class="m-0 text-lg font-semibold">{title}</h2>
    {/if}
    <p class="m-0 mt-0.5 text-sm text-text-secondary truncate">
      <StyledText text={subtitle} />
    </p>
  </div>
  <div class="px-1.5">
    <SnoozeMenu {repeat} {onPick} {onRepeat} inSheet bind:step />
  </div>
</Sheet>
