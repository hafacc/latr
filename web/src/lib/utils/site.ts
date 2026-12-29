import { SOURCE_URL } from "./info-pages";

/** The deployed site's origin, with no trailing slash; link previews and search need absolute URLs. */
export const SITE_URL = "https://latr.hafa.cc";

/** The app's name, as previews show it. */
export const SITE_NAME = "Latr";

/** The app's short tagline, as the install prompt and the landing page's title show it. */
export const SITE_TAGLINE = "A todo list with snoozing";

/** What the app does, in one sentence: the landing page's description. */
export const SITE_DESCRIPTION =
  "A todo list for the web and Android where you snooze todos until later, with snooze times learned from the ones you pick. Works signed out; sign in with Google to sync.";

/** What a page's head says about it, for search engines and link previews. */
export interface PageMeta {
  /** The page's path from the site root, with its trailing slash ("/" for the root). */
  path: string;
  /** The document title. */
  title: string;
  /** The search snippet and preview text. */
  description: string;
}

/** The landing page's head. */
export const HOME_META: PageMeta = {
  path: "/",
  title: `${SITE_NAME}: ${SITE_TAGLINE.toLowerCase()}`,
  description: SITE_DESCRIPTION,
};

/** The structured data search engines read about the app. */
export const SITE_JSON_LD = {
  "@context": "https://schema.org",
  "@type": "WebApplication",
  name: SITE_NAME,
  url: `${SITE_URL}/`,
  description: SITE_DESCRIPTION,
  applicationCategory: "BusinessApplication",
  operatingSystem: "Web, Android",
  browserRequirements: "Requires JavaScript",
  isAccessibleForFree: true,
  offers: { "@type": "Offer", price: "0", priceCurrency: "USD" },
  sameAs: [SOURCE_URL],
} as const;
