<!-- @component A titled window over the app. Desktop: a centered dialog with a close button; phones: a bottom sheet. -->
<script lang="ts">
import X from "@lucide/svelte/icons/x";
import type { Snippet } from "svelte";
import type { ClassValue } from "svelte/elements";
import { desktop } from "../utils/media.svelte";
import Sheet from "./sheet.svelte";

let {
  title,
  onClose,
  action,
  class: className,
  children,
}: {
  title: string;
  onClose: () => void;
  /** a control right after the title */
  action?: Snippet;
  /** the dialog's width on desktop */
  class: ClassValue;
  children: Snippet;
} = $props();

const titleId = $props.id();
let dialog = $state<HTMLDialogElement>();

$effect(() => {
  const shown = dialog;
  if (!shown) return;
  shown.showModal();
  return () => shown.close();
});
</script>

{#snippet body()}
  <div class="px-5 pt-4 pb-5 text-[15px] leading-relaxed text-text-secondary">
    <div class="flex items-center gap-1 mb-4">
      <h2 id={titleId} class="m-0 text-lg font-semibold text-text">{title}</h2>
      {@render action?.()}
      {#if desktop.current}
        <button
          type="button"
          onclick={onClose}
          aria-label="Close"
          class="ml-auto grid place-items-center w-8 h-8 rounded-lg text-text-secondary hover:bg-surface-hover hover:text-text transition-colors"
        >
          <X class="w-4 h-4" />
        </button>
      {/if}
    </div>
    {@render children()}
  </div>
{/snippet}

{#if desktop.current}
  <!-- svelte-ignore a11y_click_events_have_key_events, a11y_no_noninteractive_element_interactions: the click only closes on the backdrop; Esc is the dialog's own cancel -->
  <dialog
    bind:this={dialog}
    aria-labelledby={titleId}
    oncancel={(e) => {
      e.preventDefault();
      onClose();
    }}
    onclick={(e) => {
      if (e.target === e.currentTarget) onClose();
    }}
    onkeydown={(e) => e.stopPropagation()}
    class={[
      "m-auto p-0 max-h-[min(720px,calc(100dvh-64px))] overflow-y-auto overscroll-contain rounded-[14px] bg-surface-raised text-text shadow-pop animate-rise",
      className,
    ]}
  >
    {@render body()}
  </dialog>
{:else}
  <Sheet label={title} {onClose}>{@render body()}</Sheet>
{/if}
