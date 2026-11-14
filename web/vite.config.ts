import adapter from "@sveltejs/adapter-static";
import { sveltekit } from "@sveltejs/kit/vite";
import tailwindcss from "@tailwindcss/vite";
import { defineConfig } from "vite";

// The Firebase emulators `bun dev:emulators` talks to (auth, firestore, functions), run from the inbox repo; allowed only by the dev server.
const EMULATORS = [
  "http://localhost:9099",
  "http://localhost:8080",
  "ws://localhost:8080",
  "http://localhost:5001",
] as const;

export default defineConfig(({ command }) => ({
  // Firebase alone is past Vite's default 500 kB warning.
  build: { chunkSizeWarningLimit: 800 },
  // Info page text lives in the repo's content/, shared with the Android app.
  server: { fs: { allow: [".", "../content"] } },
  plugins: [
    tailwindcss(),
    sveltekit({
      adapter: adapter({ pages: "out", fallback: "404.html" }),
      // Served by GitHub Pages at latr.hafa.cc, the domain root; set BASE_PATH to serve from a subpath.
      // Absolute asset paths, since the service worker serves the app page at paths it has no page for.
      paths: {
        base: (process.env.BASE_PATH ?? "") as "" | `/${string}`,
        relative: false,
      },
      // Prerendered pages get this as a meta tag (GitHub Pages can't send headers), with a hash for the inline start script.
      csp: {
        mode: "hash",
        directives: {
          "default-src": ["self"],
          // Google's sign-in script and popup (Identity Services).
          "script-src": ["self", "https://accounts.google.com/gsi/client"],
          "style-src": [
            "self",
            "unsafe-inline",
            "https://accounts.google.com/gsi/style",
          ],
          "img-src": ["self", "data:", "https://*.googleusercontent.com"],
          "connect-src": [
            "self",
            "https://*.googleapis.com",
            "https://*.cloudfunctions.net",
            "https://accounts.google.com/gsi/",
            ...(command === "serve" ? EMULATORS : []),
          ],
          "frame-src": ["https://accounts.google.com/gsi/"],
          "object-src": ["none"],
          "base-uri": ["self"],
          "form-action": ["self"],
        },
      },
      version: { pollInterval: 0 },
    }),
  ],
}));
