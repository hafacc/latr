<!-- @component A todo's state dot, as inbox draws it: a green check when done, a clock when snoozed, a pin when pinned, else a small dot that turns into a check ring on hover, since a tap marks it done. -->
<script lang="ts">
import Check from "@lucide/svelte/icons/check";
import Clock from "@lucide/svelte/icons/clock";
import Pin from "@lucide/svelte/icons/pin";

let {
  isDone,
  isSnoozed,
  pinned,
}: {
  /** whether the todo is done */
  isDone: boolean;
  /** whether it is snoozed now */
  isSnoozed: boolean;
  /** whether it is pinned */
  pinned: boolean;
} = $props();
</script>

<!-- Pinned displaces the state glyph only on an active row; elsewhere it just tints it. -->
{#if isDone}
  <span
    class={[
      "w-5 h-5 rounded-full flex items-center justify-center",
      pinned ? "bg-accent text-on-accent" : "bg-done text-on-done",
    ]}
  >
    <Check class="w-3.5 h-3.5" strokeWidth={3} />
  </span>
{:else if isSnoozed}
  <Clock class={["w-5 h-5", pinned ? "text-accent" : "text-snooze"]} />
{:else if pinned}
  <Pin class="w-5 h-5 text-accent" />
{:else}
  <span class="relative w-5 h-5 flex items-center justify-center">
    <span
      class="w-2 h-2 rounded-full bg-border-strong transition-opacity duration-100 group-hover/check:opacity-0"
    ></span>
    <span
      class="absolute inset-0 rounded-full border-[1.5px] border-done text-done flex items-center justify-center opacity-0 scale-50 transition-[opacity,scale] duration-150 group-hover/check:opacity-100 group-hover/check:scale-100"
    >
      <Check class="w-3 h-3" strokeWidth={3} />
    </span>
  </span>
{/if}
