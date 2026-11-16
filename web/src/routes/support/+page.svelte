<script lang="ts">
import InfoText from "../../lib/components/info-text.svelte";
import PageHead from "../../lib/components/page-head.svelte";
import { SUPPORT } from "../../lib/utils/info-pages";
</script>

<PageHead
  meta={{
    path: "/support/",
    title: `${SUPPORT.title} · Latr`,
    description: "How to get help with Latr and report a problem.",
  }}
/>

<main
  class="mx-auto max-w-[620px] px-5 py-12 text-[15px] leading-relaxed text-text-secondary"
>
  <a href="../" class="text-sm text-accent hover:underline">Latr</a>
  <h1 class="mt-3 mb-7 text-2xl font-semibold text-text">{SUPPORT.title}</h1>
  <InfoText page={SUPPORT} />
</main>
