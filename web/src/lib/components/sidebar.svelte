<!-- @component The lists beside the page on desktop, as inbox's sidebar: New todo, Active, Snoozed and Done, and the account at the foot; hideable to a rail of icons that widens again on hover. -->
<script lang="ts">
import ListPlus from "@lucide/svelte/icons/list-plus";
import PanelLeftClose from "@lucide/svelte/icons/panel-left-close";
import PanelLeftOpen from "@lucide/svelte/icons/panel-left-open";
import { VIEW_META, VIEWS, type View } from "./filters";
import Logo from "./logo.svelte";
import SidebarAccount from "./sidebar-account.svelte";

let {
  filter,
  onFilter,
  onNewTodo,
  counts,
  collapsed,
  onToggleCollapsed,
}: {
  /** the list shown */
  filter: View;
  /** show another list */
  onFilter: (filter: View) => void;
  /** start a new todo */
  onNewTodo: () => void;
  /** how many todos each list holds, where shown */
  counts: Partial<Record<View, number>>;
  /** whether it is folded to a rail of icons */
  collapsed: boolean;
  /** fold it or unfold it */
  onToggleCollapsed: () => void;
} = $props();

const expandedOnly =
  "sidebar-collapsed:hidden sidebar-collapsed:group-hover/sidebar:inline";
const railPadding =
  "px-3 sidebar-collapsed:px-[calc((2.5rem-18px)/2)] sidebar-collapsed:group-hover/sidebar:px-3";
</script>

<aside
  class="group/sidebar hidden md:flex flex-col fixed inset-y-0 left-0 z-20 bg-surface-muted transition-[width,box-shadow] duration-200 ease-out w-60 sidebar-collapsed:w-16 sidebar-collapsed:hover:w-60 sidebar-collapsed:hover:shadow-raised overflow-hidden px-3 pb-4"
>
  <div
    class="h-16 shrink-0 flex items-center gap-3 px-3 sidebar-collapsed:px-0 sidebar-collapsed:group-hover/sidebar:px-3"
  >
    <span
      class="flex sidebar-collapsed:hidden sidebar-collapsed:group-hover/sidebar:flex"
    >
      <Logo class="w-6 h-6 shrink-0 text-accent" />
    </span>
    <span class={["text-base font-semibold tracking-[-0.01em]", expandedOnly]}>
      Latr
    </span>
    <button
      type="button"
      onclick={onToggleCollapsed}
      class="ml-auto sidebar-collapsed:ml-0 sidebar-collapsed:group-hover/sidebar:ml-auto w-7 h-7 sidebar-collapsed:w-10 sidebar-collapsed:h-10 sidebar-collapsed:group-hover/sidebar:w-7 sidebar-collapsed:group-hover/sidebar:h-7 shrink-0 flex items-center justify-center rounded-full text-text-secondary hover:bg-surface-hover hover:text-text transition-colors"
      aria-label={collapsed ? "Expand sidebar" : "Collapse sidebar"}
      title={collapsed ? "Expand" : "Collapse"}
    >
      <PanelLeftOpen class="hidden sidebar-collapsed:block w-[18px] h-[18px]" />
      <PanelLeftClose class="sidebar-collapsed:hidden w-[18px] h-[18px]" />
    </button>
  </div>

  <button
    type="button"
    onmousedown={(event) => {
      // The editor stays focused, so the new todo ends its edit after dropping older undos.
      event.preventDefault();
    }}
    onclick={onNewTodo}
    title="New todo (n)"
    aria-keyshortcuts="n"
    class={[
      "h-10 shrink-0 flex items-center gap-3 rounded-full bg-accent text-on-accent text-sm font-semibold hover:bg-accent-strong transition-colors",
      railPadding,
    ]}
  >
    <ListPlus class="w-[18px] h-[18px] shrink-0" aria-hidden="true" />
    <span class={["flex-1 text-left", expandedOnly]}>New todo</span>
  </button>

  <nav
    aria-label="Lists"
    class="flex-1 min-h-0 -m-1 mt-3 p-1 overflow-y-auto overflow-x-hidden [scrollbar-width:none] flex flex-col gap-0.5"
  >
    {#each VIEWS as view (view)}
      {const { label, icon: Icon } = $derived(VIEW_META[view])}
      {const active = $derived(view === filter)}
      {const count = $derived(counts[view])}
      <button
        type="button"
        onmousedown={(event) => {
          // The editor stays focused, so the filter change ends its edit after dropping older undos.
          event.preventDefault();
        }}
        onclick={() => onFilter(view)}
        aria-current={active ? "page" : undefined}
        title={label}
        class={[
          "h-10 relative w-full shrink-0 flex items-center gap-3 rounded-full text-left text-sm transition-[background-color,box-shadow,color] duration-150",
          railPadding,
          active
            ? "bg-surface text-text font-semibold shadow-pill"
            : "text-text-secondary hover:bg-surface-hover hover:text-text",
        ]}
      >
        <Icon
          class={["w-[18px] h-[18px] shrink-0", active && "text-accent"]}
          aria-hidden="true"
        />
        <span class={["flex-1 truncate", expandedOnly]}>{label}</span>
        {#if count !== undefined && count > 0}
          <span
            class={[
              "text-[13px] tabular-nums",
              !active && "text-text-secondary",
              expandedOnly,
            ]}
          >
            {count}
          </span>
        {/if}
      </button>
    {/each}
  </nav>

  <SidebarAccount />
</aside>
