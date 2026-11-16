import { asset, resolve } from "$app/paths";
import { SITE_NAME, SITE_TAGLINE } from "../../lib/utils/site";

export const prerender = true;

export function GET(): Response {
  return Response.json({
    name: SITE_NAME,
    short_name: SITE_NAME,
    description: SITE_TAGLINE,
    id: resolve("/"),
    start_url: resolve("/"),
    scope: resolve("/"),
    display: "standalone",
    background_color: "#fbfaf8",
    theme_color: "#fbfaf8",
    icons: ([192, 512] as const).map((size) => ({
      src: asset(`icon-${size}.png`),
      sizes: `${size}x${size}`,
      type: "image/png",
    })),
  });
}
