<!-- @component Done's Clear all: deletes every done todo, with undo. -->
<script lang="ts">
let { onClick }: { onClick: () => void } = $props();
</script>

<button
  type="button"
  onclick={onClick}
  class="hit-target h-8 px-3 rounded-full text-[13px] font-medium text-text-secondary hover:text-text hover:bg-surface-hover transition-colors shrink-0"
>
  Clear all
</button>
