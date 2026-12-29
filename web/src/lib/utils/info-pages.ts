import privacy from "../../../../content/privacy.json";
import support from "../../../../content/support.json";

/** Web address of the project's issue tracker, where feedback goes. */
export const FEEDBACK_URL = "https://github.com/hafacc/latr/issues";

/** Web address of the project's source code. */
export const SOURCE_URL = "https://github.com/hafacc/latr";

/** Web address of the Google Group whose members can test hafa's Android apps. */
export const BETA_GROUP_URL = "https://groups.google.com/g/hafa-beta";

/** Web address of Google Play's page for joining Latr's Android test. */
export const PLAY_TESTING_URL =
  "https://play.google.com/apps/testing/cc.hafa.latr";

/** What deleting the account deletes, said before it does; Android's account sheet says the same. */
export const DELETE_ACCOUNT_WARNING =
  "Latr and Inbox (inbox.hafa.cc) share one account. Deleting it deletes everything either app synced to it: your todos and snooze times, and Inbox's settings, snoozes, scheduled sends and @hafa.cc address. Your mail stays in Gmail.";

/** Shown while the account is being deleted. */
export const DELETING_ACCOUNT =
  "Deleting your account. Keep this page open until it's done.";

/** A run of page text, linked when `href` is set: a site path, or a full address such as `mailto:` or `https:`. */
export interface TextPart {
  text: string;
  href?: string;
}

/** One headed section of an info page. */
export interface InfoSection {
  heading: string;
  body: string;
}

/** An info page's text, shared with the Android app through `content/`. */
export interface InfoPage {
  title: string;
  sections: InfoSection[];
  closing: string;
}

/** The privacy page. */
export const PRIVACY: InfoPage = privacy;

/** The support page. */
export const SUPPORT: InfoPage = support;

const LINK = /\[([^\]]+)\]\(([^)]+)\)/g;

/** Split `[text](path)` links out of a page's text. */
export function textParts(text: string): TextPart[] {
  const parts: TextPart[] = [];
  let end = 0;
  for (const match of text.matchAll(LINK)) {
    if (match.index > end) parts.push({ text: text.slice(end, match.index) });
    parts.push({ text: match[1], href: match[2] });
    end = match.index + match[0].length;
  }
  if (end < text.length) parts.push({ text: text.slice(end) });
  return parts;
}

const SCHEME = /^[a-z][a-z0-9+.-]*:/i;

/** Resolve a link's `href` against the site root, leaving full addresses as they are. */
export function linkHref(href: string, root: string): string {
  if (SCHEME.test(href)) return href;
  else return `${root}${href}`;
}
