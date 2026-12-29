<!-- @component An info page inside the app, with a link to its web page by the title. -->
<script lang="ts">
import ExternalLink from "@lucide/svelte/icons/external-link";
import { resolve } from "$app/paths";
import type { InfoPage } from "../utils/info-pages";
import InfoText from "./info-text.svelte";
import ModalWindow from "./modal-window.svelte";

let {
  page,
  path,
  onClose,
}: { page: InfoPage; path: string; onClose: () => void } = $props();
</script>

<ModalWindow
  title={page.title}
  {onClose}
  class="w-[min(620px,calc(100vw-32px))]"
>
  {#snippet action()}
    <a
      href={`${resolve("/")}${path}`}
      target="_blank"
      rel="noopener"
      aria-label="Open on the web"
      title="Open on the web"
      class="grid place-items-center w-8 h-8 rounded-lg text-text-secondary hover:bg-surface-hover hover:text-text transition-colors"
    >
      <ExternalLink class="w-4 h-4" />
    </a>
  {/snippet}
  <InfoText {page} />
</ModalWindow>
