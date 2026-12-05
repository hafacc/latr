/** Locale for day and month names, which always sit inside English text. */
export const LABEL_LOCALE = "en-US";

const timeFmt = new Intl.DateTimeFormat(LABEL_LOCALE, {
  hour: "2-digit",
  minute: "2-digit",
  hourCycle: "h23",
});

const dateFmt = new Intl.DateTimeFormat(LABEL_LOCALE, {
  month: "short",
  day: "numeric",
});

const pickedDateFmt = new Intl.DateTimeFormat(LABEL_LOCALE, {
  weekday: "short",
  month: "short",
  day: "numeric",
});

/** A 24-hour clock time, `09:05`. */
export function formatTime(epoch: number): string {
  return timeFmt.format(epoch);
}

/** A short date, `Dec 8`. */
export function formatDate(epoch: number): string {
  return dateFmt.format(epoch);
}

/** The custom picker's summary of a picked time: `Tue, Dec 8 at 09:00`. */
export function formatPickedTime(epoch: number): string {
  return `${pickedDateFmt.format(epoch)} at ${formatTime(epoch)}`;
}

const DAY_MS = 24 * 60 * 60 * 1000;

const yearDateFmt = new Intl.DateTimeFormat(LABEL_LOCALE, {
  month: "short",
  day: "numeric",
  year: "numeric",
});
const weekdayShortFmt = new Intl.DateTimeFormat(LABEL_LOCALE, {
  weekday: "short",
});
const weekdayLongFmt = new Intl.DateTimeFormat(LABEL_LOCALE, {
  weekday: "long",
});

function startOfDay(epoch: number): number {
  const date = new Date(epoch);
  return new Date(
    date.getFullYear(),
    date.getMonth(),
    date.getDate(),
  ).getTime();
}

/** Whole calendar days from `from`'s day to `to`'s day (negative when `to` is earlier). */
export function dayDistance(from: number, to: number): number {
  return Math.round((startOfDay(to) - startOfDay(from)) / DAY_MS);
}

/** A row's date, as inbox's list shows it: `HH:mm` today, `Oct 28` this year, `Oct 28, 2025` before. */
export function formatListDate(epoch: number, now: number): string {
  if (dayDistance(epoch, now) === 0) return formatTime(epoch);
  else if (new Date(epoch).getFullYear() === new Date(now).getFullYear()) {
    return formatDate(epoch);
  } else {
    return yearDateFmt.format(epoch);
  }
}

/** A snoozed row's wake time: `20:30` today, `Tue 09:00` within a week, `Nov 19 09:00` later. */
export function formatWakeTime(epoch: number, now: number): string {
  const distance = dayDistance(now, epoch);
  const clock = formatTime(epoch);
  if (distance === 0) return clock;
  else if (distance > 0 && distance < 7) {
    return `${weekdayShortFmt.format(epoch)} ${clock}`;
  } else {
    return `${formatDate(epoch)} ${clock}`;
  }
}

/** The chip on a row whose snooze ended: `Woke at 09:00`, `Woke yesterday at 09:00`, `Woke Friday at 09:00`. */
export function lapsedMarker(snoozeUntil: number, now: number): string {
  const distance = dayDistance(snoozeUntil, now);
  const clock = formatTime(snoozeUntil);
  if (distance === 0) return `Woke at ${clock}`;
  else if (distance === 1) return `Woke yesterday at ${clock}`;
  else if (distance < 7) {
    return `Woke ${weekdayLongFmt.format(snoozeUntil)} at ${clock}`;
  } else {
    return `Woke ${formatDate(snoozeUntil)} at ${clock}`;
  }
}
