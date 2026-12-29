<!-- @component A bundle's mark, in place of inbox's label mark: a `#` in a soft circle of the accent color, since tags have no colors of their own. -->
<script lang="ts">
import Hash from "@lucide/svelte/icons/hash";

let {
  size = 36,
}: {
  /** the circle's size in pixels */
  size?: number;
} = $props();

const iconSize = $derived(Math.round(size * 0.47));
</script>

<span
  class="shrink-0 rounded-full flex items-center justify-center text-accent"
  style:width={`${size}px`}
  style:height={`${size}px`}
  style:background-color="color-mix(in srgb, var(--color-accent) 16%, var(--color-surface))"
  aria-hidden="true"
>
  <Hash style={`width:${iconSize}px;height:${iconSize}px`} strokeWidth={2.25} />
</span>
