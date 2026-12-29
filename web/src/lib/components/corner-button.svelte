<!-- @component The phone's round New todo button in the bottom right corner, as inbox's corner button: 56 px on the accent color, 12 above the bar of lists. It slides away while the list scrolls down and while a text field has the keyboard up. -->
<script lang="ts">
import ListPlus from "@lucide/svelte/icons/list-plus";
import { screenKeyboard } from "../utils/screen-keyboard.svelte";

let {
  hidden,
  onTap,
}: {
  /** whether it steps aside, as the list scrolls down */
  hidden: boolean;
  /** a tap: start a new todo */
  onTap: () => void;
} = $props();
</script>

<div
  class={[
    "md:hidden fixed z-[25] right-[calc(1rem+env(safe-area-inset-right))] bottom-[calc(5.5rem+env(safe-area-inset-bottom))] transition-[translate,opacity] duration-200 ease-out",
    (hidden || screenKeyboard.typing) &&
      "translate-y-[calc(100%+6rem+env(safe-area-inset-bottom))] opacity-0 pointer-events-none",
  ]}
>
  <button
    type="button"
    aria-label="New todo"
    onmousedown={(event) => {
      // The editor stays focused, so the new todo ends its edit after dropping older undos.
      event.preventDefault();
    }}
    onclick={onTap}
    class="w-14 h-14 flex items-center justify-center rounded-full bg-accent text-on-accent shadow-pop select-none [-webkit-touch-callout:none] hover:bg-accent-strong transition-colors duration-150"
  >
    <ListPlus class="w-6 h-6" aria-hidden="true" />
  </button>
</div>
