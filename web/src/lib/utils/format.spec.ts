import { describe, expect, test } from "bun:test";
import {
  formatListDate,
  formatPickedTime,
  formatWakeTime,
  lapsedMarker,
} from "./format";

describe("formatPickedTime", () => {
  test("names the day in English and the 24-hour time", () => {
    expect(formatPickedTime(new Date(2026, 11, 8, 9, 0).getTime())).toBe(
      "Tue, Dec 8 at 09:00",
    );
    expect(formatPickedTime(new Date(2026, 10, 7, 21, 30).getTime())).toBe(
      "Sat, Nov 7 at 21:30",
    );
  });
});

describe("formatListDate", () => {
  const now = new Date(2026, 11, 8, 12, 0).getTime();
  test("today is the time, this year the date, before that the year too", () => {
    expect(formatListDate(new Date(2026, 11, 8, 8, 47).getTime(), now)).toBe(
      "08:47",
    );
    expect(formatListDate(new Date(2026, 9, 28, 8, 0).getTime(), now)).toBe(
      "Oct 28",
    );
    expect(formatListDate(new Date(2025, 9, 28, 8, 0).getTime(), now)).toBe(
      "Oct 28, 2025",
    );
  });
});

describe("formatWakeTime", () => {
  const now = new Date(2026, 11, 8, 12, 0).getTime();
  test("today the time, this week the weekday, later the date", () => {
    expect(formatWakeTime(new Date(2026, 11, 8, 20, 30).getTime(), now)).toBe(
      "20:30",
    );
    expect(formatWakeTime(new Date(2026, 11, 10, 9, 0).getTime(), now)).toBe(
      "Thu 09:00",
    );
    expect(formatWakeTime(new Date(2026, 11, 19, 9, 0).getTime(), now)).toBe(
      "Dec 19 09:00",
    );
  });
});

describe("lapsedMarker", () => {
  const now = new Date(2026, 11, 8, 12, 0).getTime();
  test("names when the snooze ended", () => {
    expect(lapsedMarker(new Date(2026, 11, 8, 9, 0).getTime(), now)).toBe(
      "Woke at 09:00",
    );
    expect(lapsedMarker(new Date(2026, 11, 7, 9, 0).getTime(), now)).toBe(
      "Woke yesterday at 09:00",
    );
    expect(lapsedMarker(new Date(2026, 11, 4, 9, 0).getTime(), now)).toBe(
      "Woke Friday at 09:00",
    );
    expect(lapsedMarker(new Date(2026, 10, 20, 9, 0).getTime(), now)).toBe(
      "Woke Nov 20 at 09:00",
    );
  });
});
