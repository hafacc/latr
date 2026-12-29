<!-- @component The search field, drawn as inbox's: a round field with a search icon, its `#tags` as chips, and a cross that empties it. Escape empties it and calls `onLeave`. -->
<script lang="ts">
import Search from "@lucide/svelte/icons/search";
import X from "@lucide/svelte/icons/x";
import type { Snippet } from "svelte";
import type { Attachment } from "svelte/attachments";
import TagInput from "./tag-input.svelte";

let {
  value,
  onSearch,
  onLeave,
  input = $bindable(),
  attach,
  shortcut = false,
  class: className = "",
  plain = false,
  children,
}: {
  /** the text searched for */
  value: string;
  /** new text typed */
  onSearch: (value: string) => void;
  /** Escape was pressed */
  onLeave?: () => void;
  /** the input, for focusing it */
  input?: HTMLInputElement;
  /** run on the input as it mounts */
  attach?: Attachment<HTMLInputElement>;
  /** whether to show the `/` key that focuses it */
  shortcut?: boolean;
  /** layout classes */
  class?: string;
  /** no border or fill of its own, for a field inside another */
  plain?: boolean;
  /** what it shows at its end, before the clear button or the shortcut */
  children?: Snippet;
} = $props();

const inputId = $props.id();
</script>

<label
  for={inputId}
  class={[
    "group/search h-[42px] flex items-center gap-2 pl-4 pr-2 rounded-full cursor-text",
    !plain &&
      "bg-surface border border-border focus-within:border-focus focus-within:shadow-[0_0_0_1px_var(--color-focus)] transition-[border-color,box-shadow] duration-150",
    className,
  ]}
>
  <Search
    class="w-[18px] h-[18px] shrink-0 text-text-secondary mr-1"
    aria-hidden="true"
  />
  <TagInput
    bind:input
    {attach}
    id={inputId}
    type="search"
    {value}
    oninput={(event) => onSearch(event.currentTarget.value)}
    onkeydown={(event) => {
      if (event.key === "Escape") {
        onSearch("");
        event.currentTarget.blur();
        onLeave?.();
      }
    }}
    placeholder="Search todos"
    aria-label="Search todos"
    class="flex-1 min-w-0 self-stretch"
    textClass="text-sm max-md:text-[16px] [&::-webkit-search-cancel-button]:hidden"
  />
  {@render children?.()}
  {#if value}
    <button
      type="button"
      onclick={() => {
        onSearch("");
        input?.focus();
      }}
      aria-label="Clear search"
      class="hit-target w-7 h-7 shrink-0 flex items-center justify-center rounded-full text-text-secondary hover:bg-surface-hover"
    >
      <X class="w-4 h-4" />
    </button>
  {:else if shortcut}
    <kbd
      class="mr-1 text-[11.5px] font-medium font-sans px-1.5 rounded-md bg-surface-muted border border-border text-text-secondary group-focus-within/search:hidden"
    >
      /
    </kbd>
  {/if}
</label>
