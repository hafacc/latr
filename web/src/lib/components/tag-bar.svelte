<!-- @component On a phone, the known tags offered for the `#tag` being typed in a todo, as a row on top of the on-screen keyboard. A tap finishes the tag and keeps the keyboard up. -->
<script lang="ts">
import { getAppState } from "../utils/app-state.svelte";
import { screenKeyboard } from "../utils/screen-keyboard.svelte";

const app = getAppState();

// Keeps focus in the editor being typed in.
function keepFocus(event: Event) {
  event.preventDefault();
}
</script>

{#if app.tagOffer}
  {const offer = $derived(app.tagOffer)}
  <div
    role="toolbar"
    aria-label="Tags"
    style:bottom="{screenKeyboard.inset}px"
    class="md:hidden fixed inset-x-0 z-40 flex items-center gap-3 h-12 px-3 overflow-x-auto bg-surface-raised border-t border-border [scrollbar-width:none]"
  >
    {#each offer.names as name (name)}
      <button
        type="button"
        onpointerdown={keepFocus}
        onmousedown={keepFocus}
        onclick={() => offer.pick(name)}
        class="shrink-0 h-full px-1 flex items-center text-[16px] leading-6"
      >
        <span class="md-tag">#{name}</span>
      </button>
    {/each}
  </div>
{/if}
