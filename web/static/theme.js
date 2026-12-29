// Sets the theme and whether the sidebar is folded before the first paint; ThemeState
// (src/lib/utils/theme.svelte.ts) and the page (src/routes/+page.svelte) follow changes from there.
(() => {
  let saved = null;
  let sidebar = null;
  try {
    saved = localStorage.getItem("theme");
    sidebar = localStorage.getItem("latr:sidebar:v1");
  } catch {
    // Blocked storage reads as the system theme and an unfolded sidebar.
  }
  const dark =
    saved === "dark" ||
    (saved !== "light" && matchMedia("(prefers-color-scheme: dark)").matches);
  document.documentElement.classList.toggle("dark", dark);
  document.documentElement.classList.toggle(
    "sidebar-collapsed",
    sidebar === "1",
  );
  for (const meta of document.querySelectorAll('meta[name="theme-color"]')) {
    meta.setAttribute("content", dark ? "#171615" : "#fbfaf8");
  }
})();
