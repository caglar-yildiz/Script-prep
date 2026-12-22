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
/**
 * How much of the text read must come back, and how much more may: running heads, page numbers and
 * specks go, so a little less comes back; much less means pages were dropped or cut short.
 */
const MIN_KEPT = 0.8;
const MAX_ADDED = 1.25;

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
  /** Why it was kept. */
  reason?: string;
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

/** The same answer for Claude's structured outputs (JSON Schema, every object closed). */
export const CLAUDE_TIDY_SCHEMA = {
  type: "object",
  properties: {
    pages: {
      type: "array",
      items: {
        type: "object",
        properties: {
          page: { type: "integer" },
          kind: { type: "string", enum: ["play", "other"] },
          rows: { type: "array", items: { type: "string" } },
        },
        required: ["page", "kind", "rows"],
        additionalProperties: false,
      },
    },
  },
  required: ["pages"],
  additionalProperties: false,
} as const;

export const TIDY_PROMPT = `Below is text read by text recognition from consecutive pages of a printed play, page by page. The reading can be broken: misread letters (é read as b, ı as i, 1 for l), stray specks read as punctuation, words split by a hyphen at a line end, a speech cut by a line or page break, running heads and page numbers, the two halves of a book spread one after the other. Rows that belong together may be a few rows apart.

For each page, in the same order:
- kind: "play" when the page holds any part of the play itself: the list of characters, act or scene headings, dialogue, stage directions. "other" for everything else: covers, title pages, publisher pages, prefaces, introductions, essays about the author or the play, translator's notes, tables of contents, indexes. For "other" give no rows.
- rows: the page's play text, one string per row, in reading order:
  - A spoken line: the character's name in capitals, then ": " and the whole speech on that one row, joined across line and page breaks. A speech that goes on from the previous page is a row of its own without a name at the top of the page.
  - An act or scene heading on its own row.
  - The characters on stage under a scene heading, and the play's list of characters: one row wrapped in single asterisks.
  - Stage directions in parentheses. A direction printed next to a name goes at the start of the speech: "ORGON: (Elmire'e) ...".
  - Leave out running heads, book titles at the top of a page, page numbers and specks.
Who gets a name at the start of a row:
  - Only a character who speaks the words after it: a person, a group or a voice heard in the play (KORO, SES, a voice off stage).
  - Never an act, scene or part heading (PERDE, SAHNE, TABLO, BÖLÜM, FİNAL, PROLOG, EPİLOG and the like, with or without a number, a title or a note): that is a heading row.
  - Never words of a sentence or a direction that happen to come before a colon ("Şimdi şu husus var: ..." is part of a speech, "Arthur Richmond'ı: ..." is a sentence).
  - When two or more characters say the same words together, write the direction in parentheses, such as "(BLORE ve VERA, aynı anda)", then one row for each of them with the same speech.
  - Write the name as the play prints it, without a case ending or the direction after it: "ORGON", not "ORGON'a" or "ORGON (Elmire'e)".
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
 * Gemini's pages in the order asked. A speech cut by a page break is joined onto one page, so text
 * moves between pages; what is checked is that, over all the play pages of the request together,
 * about as much text came back as was read. When it did not (text lost or made up), every play
 * page keeps the app's own rows. A page missing from a trusted answer had its text moved next door.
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
  const found: (TidiedPage | null)[] = request.pages.map((asked) => {
    const page = byPage.get(asked.page);
    if (page?.kind === "other") {
      return { page: asked.page, play: false, rows: [] };
    }
    if (page?.kind !== "play") {
      return null;
    }
    const rows = strings(page.rows, 2000, 20_000)
      // The book's dash after a name ("ORGON. — Text") sometimes comes along: "ORGON: — Text".
      .map((row) => row.replace(/^(\p{Lu}[^:()*]{0,39}?)\.?\s*:\s*[-‒–—−]+\s*/u, "$1: "));
    return { page: asked.page, play: true, rows };
  });
  const before = letters(request.pages.filter((_, i) => found[i]?.play !== false).flatMap((page) => page.rows));
  const after = letters(found.flatMap((page) => (page?.play ? page.rows : [])));
  const trusted = before < 40 || (after >= before * MIN_KEPT && after <= before * MAX_ADDED);
  return request.pages.map((asked, i) => {
    const page = found[i];
    if (page && !page.play) {
      return page;
    }
    if (!trusted) {
      return { page: asked.page, play: true, rows: asked.rows, kept: true,
        reason: `${after} of ${before} letters came back` };
    }
    return page ?? { page: asked.page, play: true, rows: [] };
  });
}

// MARK: - The cast check

/**
 * After every page is tidied, the apps send the names that start speeches, how often each speaks
 * and the start of a few speeches, with the play's list of characters when one was found. The
 * answer says which names are characters, which are the same character spelled another way, and
 * which are no speaker at all (a heading, words of a sentence, a direction), so a misread name or a
 * heading never becomes a role.
 */
const MAX_CAST_NAMES = 150;
const MAX_EXAMPLES = 3;

export type CastKind = "character" | "same" | "heading" | "sentence" | "direction";
const CAST_KINDS: CastKind[] = ["character", "same", "heading", "sentence", "direction"];

export interface CastName {
  name: string;
  count: number;
  examples: string[];
}

export interface CastCheckRequest {
  names: CastName[];
  /** Rows of the play's list of characters, as tidied ("*...*" without the asterisks). */
  cast: string[];
}

export interface CastDecision {
  name: string;
  kind: CastKind;
  /** The name to use: itself for a character, the other name for "same". */
  as: string;
}

export function parseCastCheckRequest(body: unknown): CastCheckRequest {
  const value = body as { names?: unknown; cast?: unknown };
  if (!value || !Array.isArray(value.names) || value.names.length === 0 || value.names.length > MAX_CAST_NAMES) {
    throw new RequestError(`Send 1 to ${MAX_CAST_NAMES} names`);
  }
  const names: CastName[] = [];
  const seen = new Set<string>();
  for (const entry of value.names as { name?: unknown; count?: unknown; examples?: unknown }[]) {
    const name = typeof entry?.name === "string" ? entry.name.replace(/\s+/g, " ").trim() : "";
    if (!name || name.length > 40) {
      throw new RequestError("Each name needs 1 to 40 characters");
    }
    if (seen.has(name)) {
      continue;
    }
    seen.add(name);
    const count = Number.isInteger(entry.count) && (entry.count as number) > 0 ? entry.count as number : 1;
    names.push({ name, count, examples: strings(entry.examples, MAX_EXAMPLES, 400).map((e) => e.slice(0, 200)) });
  }
  return { names, cast: strings(value.cast, 40, 400) };
}

export const CAST_CHECK_PROMPT = `Below are the names that start speeches in a play read from scanned pages, each with how many speeches it starts and the start of a few of them, then the play's list of characters when it was found. Text recognition and tidying can make mistakes: a name misread ("0RGON", "ORG0N"), a heading taken for a speaker ("SAHNE", "FİNAL BÖLÜMÜ"), words of a sentence cut at a colon ("husus var"), a direction about several characters ("BLORE ve VERA aynı anda").

For every name, in the same order, give:
- kind:
  - "character": a person, a group or a voice that speaks in the play (KORO, SES, a voice off stage count).
  - "same": the same character as another name in this list, spelled differently or misread.
  - "heading": an act, scene or part heading, not a speaker.
  - "sentence": words of a speech or a direction cut at a colon, not a name.
  - "direction": a stage direction, such as several characters acting or speaking together.
- as: for "character", the name to show, normally the name itself, or the spelling the list of characters uses when this one is misread; for "same", the other name exactly as it is written in this list; for the other kinds, the name itself.
Decide from the names, the speeches and the list of characters only. Keep each name's spelling, accents and language.`;

export function castCheckDocument(request: CastCheckRequest): string {
  return [
    "Names:",
    ...request.names.map((n) => `- ${n.name} (${n.count} speeches)${n.examples.map((e) => `\n    "${e}"`).join("")}`),
    "",
    "List of characters:",
    ...(request.cast.length ? request.cast : ["(not found)"]),
  ].join("\n");
}

export const CAST_CHECK_SCHEMA = {
  type: "OBJECT",
  properties: {
    names: {
      type: "ARRAY",
      items: {
        type: "OBJECT",
        properties: {
          name: { type: "STRING" },
          kind: { type: "STRING", enum: CAST_KINDS },
          as: { type: "STRING" },
        },
        required: ["name", "kind", "as"],
      },
    },
  },
  required: ["names"],
};

export const CLAUDE_CAST_CHECK_SCHEMA = {
  type: "object",
  properties: {
    names: {
      type: "array",
      items: {
        type: "object",
        properties: {
          name: { type: "string" },
          kind: { type: "string", enum: ["character", "same", "heading", "sentence", "direction"] },
          as: { type: "string" },
        },
        required: ["name", "kind", "as"],
        additionalProperties: false,
      },
    },
  },
  required: ["names"],
  additionalProperties: false,
} as const;

/**
 * One decision per name asked, in the order asked. A name the answer leaves out, or a decision that
 * points nowhere ("same" as a name that is not a character here), keeps the name as a character:
 * the check only ever takes away what it is sure of.
 */
export function normalizeCastCheck(request: CastCheckRequest, answer: unknown): CastDecision[] {
  const list = (answer as { names?: unknown })?.names;
  if (!Array.isArray(list)) {
    throw new Error("Unexpected answer");
  }
  const byName = new Map<string, { kind: CastKind; as: string }>();
  for (const entry of list as { name?: unknown; kind?: unknown; as?: unknown }[]) {
    if (typeof entry?.name !== "string" || !CAST_KINDS.includes(entry.kind as CastKind)) {
      continue;
    }
    const name = entry.name.trim();
    if (!byName.has(name)) {
      const as = typeof entry.as === "string" ? entry.as.replace(/\s+/g, " ").trim() : "";
      byName.set(name, { kind: entry.kind as CastKind, as });
    }
  }
  const asked = new Set(request.names.map((n) => n.name));
  const first = request.names.map(({ name }): CastDecision => {
    const found = byName.get(name);
    if (!found) {
      return { name, kind: "character", as: name };
    }
    if (found.kind === "character") {
      const as = found.as && found.as.length <= 40 && /\p{L}/u.test(found.as) ? found.as : name;
      return { name, kind: "character", as };
    }
    if (found.kind === "same") {
      return found.as && found.as !== name && asked.has(found.as) ? { name, kind: "same", as: found.as }
        : { name, kind: "character", as: name };
    }
    return { name, kind: found.kind, as: name };
  });
  // "same" must end at a character: follow the chain, and keep the name when it ends anywhere else.
  const decided = new Map(first.map((d) => [d.name, d]));
  return first.map((decision) => {
    if (decision.kind !== "same") {
      return decision;
    }
    let target = decided.get(decision.as);
    const visited = new Set([decision.name]);
    while (target && target.kind === "same" && !visited.has(target.name)) {
      visited.add(target.name);
      target = decided.get(target.as);
    }
    return target && target.kind === "character" ? { name: decision.name, kind: "same", as: target.as }
      : { name: decision.name, kind: "character", as: decision.name };
  });
}
