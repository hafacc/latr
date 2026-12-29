// List headings, looking back for Active, Done and All and ahead for Snoozed; ported from inbox's
// shared/src/sections.ts. Android util/Sections.kt is the same; both run
// testdata/section-fixtures.json.

import { LABEL_LOCALE } from "./format";

/** A heading in a list and the key that identifies it. */
export type SectionHead = {
  /** key that identifies the heading */
  key: string;
  /** heading text */
  title: string;
};

const DAY_MS = 24 * 60 * 60 * 1000;
const EVENING_HOUR = 18;

const MONTH_LONG = new Intl.DateTimeFormat(LABEL_LOCALE, { month: "long" });
const MONTH_YEAR = new Intl.DateTimeFormat(LABEL_LOCALE, {
  month: "long",
  year: "numeric",
});
const WEEKDAY_LONG = new Intl.DateTimeFormat(LABEL_LOCALE, { weekday: "long" });

function startOfDay(date: Date): Date {
  return new Date(date.getFullYear(), date.getMonth(), date.getDate());
}

function dayDistance(from: Date, to: Date): number {
  return Math.round(
    (startOfDay(to).getTime() - startOfDay(from).getTime()) / DAY_MS,
  );
}

/** Sunday starting the week of `date`, at local midnight. */
function startOfWeek(date: Date): Date {
  const day = startOfDay(date);
  day.setDate(day.getDate() - day.getDay());
  return day;
}

function monthHead(date: Date, now: Date): SectionHead {
  const key = `month:${date.getFullYear()}-${date.getMonth() + 1}`;
  const title =
    date.getFullYear() === now.getFullYear()
      ? MONTH_LONG.format(date)
      : MONTH_YEAR.format(date);
  return { key, title };
}

/**
 * The section a time falls in, looking back from now: Today, Yesterday, This week (weeks start
 * Sunday), This month, then one section per month for this year and last year ("October",
 * "December 2025"), then one per year before that ("2024"). Future times count as today.
 */
export function pastSection(epoch: number, now: number): SectionHead {
  const date = new Date(epoch);
  const today = new Date(now);
  const distance = dayDistance(date, today);
  if (distance <= 0) return { key: "today", title: "Today" };
  if (distance === 1) return { key: "yesterday", title: "Yesterday" };
  if (date >= startOfWeek(today)) return { key: "week", title: "This week" };
  if (
    date.getFullYear() === today.getFullYear() &&
    date.getMonth() === today.getMonth()
  ) {
    return { key: "month", title: "This month" };
  }
  if (date.getFullYear() < today.getFullYear() - 1) {
    const year = String(date.getFullYear());
    return { key: `year:${year}`, title: year };
  }
  return monthHead(date, today);
}

/** The times a {@link pastSection} key covers: from `floor`, up to `ceiling` (null for Today, which runs on). */
export function pastSectionBounds(
  key: string,
  now: number,
): { floor: number; ceiling: number | null } {
  const today = startOfDay(new Date(now));
  const yesterday = new Date(today);
  yesterday.setDate(yesterday.getDate() - 1);
  const week = startOfWeek(today);
  const recent = Math.min(yesterday.getTime(), week.getTime());
  const month = /^month:(\d+)-(\d+)$/.exec(key);
  const year = /^year:(\d+)$/.exec(key);
  if (key === "today") {
    return { floor: today.getTime(), ceiling: null };
  } else if (key === "yesterday") {
    return { floor: yesterday.getTime(), ceiling: today.getTime() };
  } else if (key === "week") {
    return { floor: week.getTime(), ceiling: yesterday.getTime() };
  } else if (key === "month") {
    const floor = new Date(today.getFullYear(), today.getMonth(), 1);
    return { floor: floor.getTime(), ceiling: recent };
  } else if (month) {
    const [, yearText, monthText] = month;
    const floor = new Date(Number(yearText), Number(monthText) - 1, 1);
    const next = new Date(Number(yearText), Number(monthText), 1);
    return {
      floor: floor.getTime(),
      ceiling: Math.min(next.getTime(), recent),
    };
  } else if (year) {
    const value = Number(year[1]);
    return {
      floor: new Date(value, 0, 1).getTime(),
      ceiling: new Date(value + 1, 0, 1).getTime(),
    };
  } else {
    return { floor: 0, ceiling: recent };
  }
}

/**
 * The section a wake time falls in, looking ahead from now: Today (Tonight from 18:00), Tomorrow,
 * "This Saturday" for the rest of this week, Next week, then one section per month. A time already
 * past is due now, so it goes where now does: Today, or Tonight from 18:00.
 */
export function futureSection(epoch: number, now: number): SectionHead {
  const date = new Date(epoch);
  const today = new Date(now);
  const distance = dayDistance(today, date);
  if (epoch <= now || distance <= 0) {
    return (epoch <= now ? today : date).getHours() >= EVENING_HOUR
      ? { key: "tonight", title: "Tonight" }
      : { key: "today", title: "Today" };
  }
  if (distance === 1) return { key: "tomorrow", title: "Tomorrow" };
  const nextWeek = startOfWeek(today);
  nextWeek.setDate(nextWeek.getDate() + 7);
  if (date < nextWeek) {
    const weekday = WEEKDAY_LONG.format(date);
    return { key: `day:${weekday}`, title: `This ${weekday}` };
  }
  const weekAfter = new Date(nextWeek);
  weekAfter.setDate(weekAfter.getDate() + 7);
  if (date < weekAfter) return { key: "next-week", title: "Next week" };
  return monthHead(date, today);
}

/** A run of items under one heading. */
export type Section<Item> = SectionHead & {
  /** the items under it, in order */
  items: Item[];
};

/** Groups already-sorted items into consecutive sections, keeping the input order. */
export function sectionize<Item>(
  items: readonly Item[],
  headOf: (item: Item) => SectionHead,
): Section<Item>[] {
  const out: Section<Item>[] = [];
  for (const item of items) {
    const head = headOf(item);
    const last = out.at(-1);
    if (last && last.key === head.key) last.items.push(item);
    else out.push({ ...head, items: [item] });
  }
  return out;
}
