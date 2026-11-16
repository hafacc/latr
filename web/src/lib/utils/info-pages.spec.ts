import { describe, expect, test } from "bun:test";
import { linkHref, PRIVACY, SUPPORT, textParts } from "./info-pages";

describe("textParts", () => {
  test("splits links out of the text", () => {
    expect(textParts("Use the [page](a/), then go.")).toEqual([
      { text: "Use the " },
      { text: "page", href: "a/" },
      { text: ", then go." },
    ]);
  });

  test("keeps text without links whole", () => {
    expect(textParts("plain")).toEqual([{ text: "plain" }]);
  });

  test("the privacy page links to account deletion", () => {
    const links = PRIVACY.sections
      .flatMap((section) => textParts(section.body))
      .filter((part) => part.href);
    expect(links).toEqual([
      { text: "delete account page", href: "delete-account/" },
    ]);
  });

  test("the support page links to email, a new issue and the code", () => {
    const links = SUPPORT.sections
      .flatMap((section) => textParts(section.body))
      .filter((part) => part.href);
    expect(links).toEqual([
      { text: "support@inbox.hafa.cc", href: "mailto:support@inbox.hafa.cc" },
      {
        text: "Open an issue on GitHub",
        href: "https://github.com/hafacc/latr/issues/new",
      },
      { text: "on GitHub", href: "https://github.com/hafacc/latr" },
    ]);
  });
});

describe("linkHref", () => {
  test("resolves site paths against the root", () => {
    expect(linkHref("privacy/", "/latr/")).toBe("/latr/privacy/");
  });

  test("keeps full addresses", () => {
    expect(linkHref("mailto:a@b.c", "/")).toBe("mailto:a@b.c");
    expect(linkHref("https://x.y/z", "/")).toBe("https://x.y/z");
  });
});
