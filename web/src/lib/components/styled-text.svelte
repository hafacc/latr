<!-- @component Renders `*bold*` / `_italic_` with the markers kept, dimmed, `#tags` as chips, and, with `links`, web addresses as links opening in a new tab. -->
<script lang="ts">
import { type StyledNode, styledTree } from "../utils/inline-style";

let { text, links = false }: { text: string; links?: boolean } = $props();
</script>

<!-- Spans with the editor's classes, not <strong>/<em>, so a row looks the same at rest and while editing. -->
{#snippet render(nodes: StyledNode[])}
  {#each nodes as node, index (index)}
    {#if node.kind === "text"}
      {node.text}
    {:else if node.kind === "marker"}
      <span class="md-marker">{node.text}</span>
    {:else if node.kind === "tag"}
      <span class="md-tag">{node.text}</span>
    {:else if node.kind === "link"}
      {#if links}
        <a
          class="md-link"
          href={node.href}
          target="_blank"
          rel="noopener noreferrer"
          >{node.text}</a
        >
      {:else}
        {node.text}
      {/if}
    {:else}
      <span class={node.style === "bold" ? "md-bold" : "md-italic"}
        >{@render render(node.children)}</span
      >
    {/if}
  {/each}
{/snippet}
{@render render(styledTree(text))}
