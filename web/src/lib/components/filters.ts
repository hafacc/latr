import CircleCheck from "@lucide/svelte/icons/circle-check";
import Clock from "@lucide/svelte/icons/clock";
import Inbox from "@lucide/svelte/icons/inbox";
import type { View } from "../utils/todo";

/** A Lucide icon component. */
export type IconType = typeof Inbox;

export type { View };

/** Each list's name and icon. */
export const VIEW_META: Record<View, { label: string; icon: IconType }> = {
  ACTIVE: { label: "Active", icon: Inbox },
  SNOOZED: { label: "Snoozed", icon: Clock },
  DONE: { label: "Done", icon: CircleCheck },
};

/** The lists in the order the sidebar and the phone's bar show them. */
export const VIEWS: View[] = ["ACTIVE", "SNOOZED", "DONE"];
