<!-- @component The two steps to join the Android app's beta on Google Play; opened from the account menu and by loading the page with `#beta`. -->
<script lang="ts">
import { onMount } from "svelte";
import { goto } from "$app/navigation";
import { BETA_HASH, betaSteps } from "../utils/android-beta.svelte";
import { BETA_GROUP_URL, PLAY_TESTING_URL } from "../utils/info-pages";
import ModalWindow from "./modal-window.svelte";

const numberMark =
  "w-6 h-6 shrink-0 grid place-items-center rounded-full bg-accent-soft text-accent text-[13px] font-semibold";

function openFromHash() {
  if (location.hash === BETA_HASH) betaSteps.open = true;
}

onMount(openFromHash);

function close() {
  betaSteps.open = false;
  // Without its hash, a reload doesn't reopen the steps.
  if (location.hash === BETA_HASH) {
    const url = new URL(location.href);
    url.hash = "";
    void goto(url, { shallow: true, replace: true, state: {} });
  }
}
</script>

<svelte:window onhashchange={openFromHash} />

{#snippet link(href: string, text: string)}
  <a
    {href}
    target="_blank"
    rel="noopener noreferrer"
    class="text-accent hover:underline"
    >{text}</a
  >
{/snippet}

{#if betaSteps.open}
  <ModalWindow
    title="Join the Android beta"
    onClose={close}
    class="w-[min(440px,calc(100vw-32px))]"
  >
    <p class="m-0">
      Latr for Android is in testing on Google Play. Anyone can join, from a
      phone or a computer.
    </p>
    <ol class="m-0 mt-4 p-0 list-none flex flex-col gap-3">
      <li class="flex gap-3">
        <span aria-hidden="true" class={numberMark}>1</span>
        <span>
          Join the {@render link(BETA_GROUP_URL, "hafa-beta group")} with the
          Google account you use on Play. One group covers every hafa app.
        </span>
      </li>
      <li class="flex gap-3">
        <span aria-hidden="true" class={numberMark}>2</span>
        <span>
          Open {@render link(PLAY_TESTING_URL, "Latr's testing page")}, tap
          <strong class="font-semibold text-text">Become a tester</strong>, then
          install from the Play Store link there.
        </span>
      </li>
    </ol>
  </ModalWindow>
{/if}
