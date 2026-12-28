/** How many rows a list draws at once when it is first shown: about a screen of them. */
export const FIRST_ROWS = 20;
/** How many more rows it draws at a time after that, letting taps, typing and paints in between. */
export const MORE_ROWS = 15;
/** How many rows it draws without being scrolled; further ones wait until its end is near, so leaving the list stays quick. */
export const IDLE_ROWS = 500;

/**
 * The row limit to draw next for a list of `total` rows drawn up to `limit`, or null to stay there.
 * `wanted` asks for rows past {@link IDLE_ROWS}. A whole list ends {@link MORE_ROWS} past its
 * total, so a row joining doesn't push the last one out.
 */
export function nextLimit(
  limit: number,
  total: number,
  wanted: boolean,
): number | null {
  const stop = wanted ? total : Math.min(total, IDLE_ROWS);
  return limit >= stop + MORE_ROWS ? null : limit + MORE_ROWS;
}

/** Runs `draw` once the page has painted what it has; the returned function calls it off. */
export function afterPaint(draw: () => void): () => void {
  let timer: ReturnType<typeof setTimeout> | undefined;
  const frame = requestAnimationFrame(() => {
    timer = setTimeout(draw);
  });
  return () => {
    cancelAnimationFrame(frame);
    clearTimeout(timer);
  };
}
