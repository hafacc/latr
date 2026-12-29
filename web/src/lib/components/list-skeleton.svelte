<!-- @component The list while it loads, as inbox's: one card of shimmering rows. -->
<div
  class="mt-9 flex flex-col rounded-card bg-surface shadow-card"
  role="status"
  aria-busy="true"
  aria-label="Loading"
>
  {#each [0, 1, 2, 3, 4] as placeholder (placeholder)}
    <div
      class="h-14 pl-3.5 pr-5 max-md:pl-2.5 flex items-center gap-3.5 border-t border-separator first:border-t-0"
    >
      <span class="w-9 h-9 flex items-center justify-center">
        <span
          class="w-2 h-2 rounded-full bg-surface-muted animate-shimmer"
        ></span>
      </span>
      <span
        class={[
          "h-3 rounded bg-surface-muted animate-shimmer",
          ["w-3/5", "w-2/5", "w-4/5", "w-1/2", "w-2/3"][placeholder],
        ]}
      ></span>
    </div>
  {/each}
</div>
