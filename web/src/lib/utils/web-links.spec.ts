import { expect, test } from "bun:test";
import { readFileSync } from "node:fs";
import { type StyledNode, styledTree } from "./inline-style";
import { findWebLinks, safeHref } from "./web-links";

const fixtures = JSON.parse(
  readFileSync(
    new URL("../../../../testdata/web-link-fixtures.json", import.meta.url),
    "utf8",
  ),
) as {
  find: {
    name: string;
    text: string;
    links: { text: string; href: string }[];
  }[];
  safe: { href: string; expect: string | null }[];
  styled: { in: string; tree: StyledNode[] }[];
};

for (const fixture of fixtures.find) {
  test(`findWebLinks: ${fixture.name}`, () => {
    const found = findWebLinks(fixture.text).map((link) => ({
      text: fixture.text.slice(link.start, link.end),
      href: link.href,
    }));
    expect(found).toEqual(fixture.links);
  });
}

for (const fixture of fixtures.safe) {
  test(`safeHref: ${JSON.stringify(fixture.href)}`, () => {
    expect(safeHref(fixture.href)).toBe(fixture.expect);
  });
}

for (const fixture of fixtures.styled) {
  test(`styledTree: ${JSON.stringify(fixture.in)}`, () => {
    expect(styledTree(fixture.in)).toEqual(fixture.tree);
  });
}
