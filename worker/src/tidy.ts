/**
 * Tidies text the apps read from scanned pages (with on-device text recognition): Gemini tells the
 * play from covers, prefaces and notes, repairs what the recognition broke, joins speeches cut by
 * line and page breaks and writes the rows in the apps' script format ("ROLE: speech", headings,
 * "*cast*", "(direction)"). Only text is sent, a few pages at a time with the end of the text
 * before them, so a speech that goes on a few rows or a page later is still seen as one.
 */
import { RequestError } from "./director";

export const MAX_TIDY_PAGES = 12;
const MAX_TIDY_CHARS = 60_000;
const MAX_ROLES = 80;
const MAX_CONTEXT_ROWS = 12;

export interface TidyPage {
  page: number;
  rows: string[];
}

export interface TidyRequest {
  /** Character names written on earlier pages, so these pages write them the same way. */
  roles: string[];
  /** The last tidied rows before these pages. */
  context: string[];
  pages: TidyPage[];
}

export interface TidiedPage {
  page: number;
  /** False for a page that is not part of the play: a cover, preface, notes or contents. */
  play: boolean;
  rows: string[];
  /** The answer for this page could not be trusted, so the rows are the app's own. */
  kept?: boolean;
}

export const TIDY_SCHEMA = {
  type: "OBJECT",
  properties: {
    pages: {
      type: "ARRAY",
      items: {
        type: "OBJECT",
        properties: {
          page: { type: "INTEGER" },
          kind: { type: "STRING", enum: ["play", "other"] },
          rows: { type: "ARRAY", items: { type: "STRING" } },
        },
        required: ["page", "kind", "rows"],
      },
    },
  },
  required: ["pages"],
};

function strings(value: unknown, most: number, longest: number): string[] {
  return (Array.isArray(value) ? value : []).filter((v): v is string => typeof v === "string")
    .map((v) => v.replace(/\s+/g, " ").trim()).filter((v) => v.length > 0 && v.length <= longest).slice(0, most);
}

export function parseTidyRequest(body: unknown): TidyRequest {
  const value = body as { roles?: unknown; context?: unknown; pages?: unknown };
  if (!value || !Array.isArray(value.pages) || value.pages.length === 0 || value.pages.length > MAX_TIDY_PAGES) {
    throw new RequestError(`Send 1 to ${MAX_TIDY_PAGES} pages`);
  }
  const pages: TidyPage[] = value.pages.map((page: { page?: unknown; rows?: unknown }) => {
    if (!page || !Number.isInteger(page.page) || !Array.isArray(page.rows)) {
      throw new RequestError("Each page needs a page number and rows");
    }
    return { page: page.page as number, rows: (page.rows as unknown[]).filter((r): r is string => typeof r === "string") };
  });
  if (new Set(pages.map((p) => p.page)).size !== pages.length) {
    throw new RequestError("Page numbers repeat");
  }
  const size = pages.reduce((sum, p) => sum + p.rows.reduce((s, r) => s + r.length + 1, 0), 0);
  if (size > MAX_TIDY_CHARS) {
    throw new RequestError("The pages are too long");
  }
  return {
    roles: [...new Set(strings(value.roles, MAX_ROLES, 40))],
    context: strings(value.context, MAX_CONTEXT_ROWS, 2000),
    pages,
  };
}

export const TIDY_PROMPT = `Below is text read by text recognition from consecutive pages of a printed play, page by page. The reading can be broken: misread letters (é read as b, ı as i, 1 for l), stray specks read as punctuation, words split by a hyphen at a line end, a speech cut by a line or page break, running heads and page numbers, the two halves of a book spread one after the other. Rows that belong together may be a few rows apart.

For each page, in the same order:
- kind: "play" when the page holds any part of the play itself: the list of characters, act or scene headings, dialogue, stage directions. "other" for everything else: covers, title pages, publisher pages, prefaces, introductions, essays about the author or the play, translator's notes, tables of contents, indexes. For "other" give no rows.
- rows: the page's play text, one string per row, in reading order:
  - A spoken line: the character's name in capitals, then ": " and the whole speech on that one row, joined across line and page breaks. A speech that goes on from the previous page is a row of its own without a name at the top of the page.
  - An act or scene heading on its own row.
  - The characters on stage under a scene heading, and the play's list of characters: one row wrapped in single asterisks.
  - Stage directions in parentheses.
  - Leave out running heads, book titles at the top of a page, page numbers and specks.
Repair only what the recognition broke, using the context: misread letters, split words, a name read wrongly. Keep everything else as written: the old spelling, accents and punctuation. Do not modernise, reword, summarise, translate or add anything. Write each character's name the same way every time, as in "Characters so far" when it is there.`;

export function tidyDocument(request: TidyRequest): string {
  return [
    `Characters so far: ${request.roles.join(", ") || "none yet"}`,
    "End of the text before these pages:",
    request.context.join("\n") || "(start of the book)",
    "",
    ...request.pages.map((page) => `=== PAGE ${page.page} ===\n${page.rows.join("\n")}`),
  ].join("\n");
}

function letters(rows: string[]): number {
  return rows.reduce((sum, row) => sum + (row.match(/\p{L}/gu)?.length ?? 0), 0);
}

/**
 * Gemini's pages in the order asked. A page missing from the answer, or one whose play text is far
 * shorter or longer than what was read, keeps the app's own rows: nothing is lost or made up.
 */
export function normalizeTidy(request: TidyRequest, answer: unknown): TidiedPage[] {
  const pages = (answer as { pages?: unknown })?.pages;
  if (!Array.isArray(pages)) {
    throw new Error("Unexpected answer");
  }
  const byPage = new Map<number, { kind?: unknown; rows?: unknown }>();
  for (const page of pages) {
    if (page && Number.isInteger(page.page) && !byPage.has(page.page)) {
      byPage.set(page.page, page);
    }
  }
  return request.pages.map((asked) => {
    const kept = { page: asked.page, play: true, rows: asked.rows, kept: true };
    const found = byPage.get(asked.page);
    if (!found || (found.kind !== "play" && found.kind !== "other")) {
      return kept;
    }
    if (found.kind === "other") {
      return { page: asked.page, play: false, rows: [] };
    }
    const rows = strings(found.rows, 2000, 20_000)
      // The book's dash after a name ("ORGON. — Text") sometimes comes along: "ORGON: — Text".
      .map((row) => row.replace(/^(\p{Lu}[^:()*]{0,39}?)\.?\s*:\s*[-‒–—−]+\s*/u, "$1: "));
    const before = letters(asked.rows);
    const after = letters(rows);
    if (before >= 40 && (after < before * 0.5 || after > before * 1.5)) {
      return kept;
    }
    return { page: asked.page, play: true, rows };
  });
}
