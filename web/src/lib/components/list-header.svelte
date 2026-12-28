<!-- @component The desktop header over the list, as inbox's: the search field, the sync status and Done's Clear all, sticky, with a shadow once the list scrolls under it. -->
<script lang="ts">
import ClearAllButton from "./clear-all-button.svelte";
import SearchField from "./search-field.svelte";
import SyncPill from "./sync-pill.svelte";

let {
  search,
  onSearch,
  onClearAll,
  scrolled,
}: {
  /** the text searched for */
  search: string;
  /** new search text */
  onSearch: (search: string) => void;
  /** clear the done list, where it offers that */
  onClearAll: (() => void) | null;
  /** whether the list has scrolled under it */
  scrolled: boolean;
} = $props();

let input = $state<HTMLInputElement>();

/** Focus the search field. */
export function focusSearch(): void {
  input?.focus();
}
</script>

<header
  class={[
    "hidden md:flex sticky top-0 z-10 h-[calc(4rem+env(safe-area-inset-top))] pt-[env(safe-area-inset-top)] shrink-0 items-center px-12 bg-bg/80 backdrop-blur-xl backdrop-saturate-150 transition-shadow duration-200",
    scrolled && "shadow-[0_6px_18px_-12px_rgb(0_0_0/0.35)]",
  ]}
>
  <div class="w-full max-w-[760px] mx-auto flex items-center gap-3">
    <SearchField
      bind:input
      value={search}
      {onSearch}
      shortcut
      class="flex-1 min-w-0"
    >
      <!-- Inside, so the field keeps its width as the pill comes and goes. -->
      <SyncPill />
    </SearchField>
    {#if onClearAll}
      <ClearAllButton onClick={onClearAll} />
    {/if}
  </div>
</header>
