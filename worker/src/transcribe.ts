/**
 * Reads one scanned page of a play with Gemini: whether the page is part of the play at all, and
 * its rows in the apps' script format ("ROLE: speech", headings, "*cast*", "(direction)").
 */
import { RequestError } from "./director";

/** A JPEG page image; a whole A4 page at about 200 dpi is well below this. */
export const MAX_PAGE_BYTES = 4 * 1024 * 1024;
const MAX_ROLES = 60;

export interface TranscribeRequest {
  image: ArrayBuffer;
  /** Character names read on earlier pages, so this page writes them the same way. */
  roles: string[];
}

export const TRANSCRIPTION_SCHEMA = {
  type: "OBJECT",
  properties: {
    kind: { type: "STRING", enum: ["play", "other"] },
    rows: { type: "ARRAY", items: { type: "STRING" } },
  },
  required: ["kind", "rows"],
};

export function parseTranscribeRequest(type: string | null, rolesHeader: string | null,
  image: ArrayBuffer): TranscribeRequest {
  if (!/^image\/(jpeg|png|webp)$/.test(type ?? "")) {
    throw new RequestError("Send the page as a JPEG, PNG or WebP image");
  }
  if (image.byteLength === 0 || image.byteLength > MAX_PAGE_BYTES) {
    throw new RequestError("The page image is empty or too large");
  }
  let roles: string[] = [];
  if (rolesHeader) {
    let decoded = "";
    try {
      decoded = decodeURIComponent(rolesHeader);
    } catch {
      // Names that cannot be read are left out.
    }
    roles = [...new Set(decoded.split("\n").map((name) => name.trim()).filter((name) => name.length > 0
      && name.length <= 40))].slice(0, MAX_ROLES);
  }
  return { image, roles };
}

export function transcribePrompt(request: TranscribeRequest): string {
  const known = request.roles.length
    ? `\nCharacters already read on earlier pages, written this way: ${request.roles.join(", ")}.`
    : "";
  return `This image is one scanned page of a printed play; it may show two book pages side by side (read the left page fully, then the right page). Transcribe it for a rehearsal app.

kind: "play" when the page holds any part of the play itself: the list of characters, act or scene headings, dialogue, stage directions. "other" for everything else: covers, title pages, publisher pages, prefaces, introductions, essays about the author or the play, translator's notes, tables of contents, indexes. For "other" give no rows.

rows, one string per row, in reading order:
- A spoken line: the character's name as printed, in capitals, then ": " and the whole speech on that one row, even when it runs over several printed lines. A speech that starts on an earlier page and goes on at the top of this one is a row of its own without a name.
- An act or scene heading on its own row, as printed.
- The characters on stage under a scene heading, and the play's list of characters: one row wrapped in single asterisks.
- Stage directions in parentheses, as printed.
- Join words split by a hyphen at a line end. Leave out running heads, book titles at the top of a page, page numbers and footnote marks.
- Copy the words exactly as printed: keep the old spelling, accents and punctuation, do not modernise, correct, summarise or translate. Write a character's name the same way every time, the way it is printed most clearly.${known}`;
}

/** The page's rows, or none when it is not part of the play; refuses an answer of another shape. */
export function normalizeTranscription(answer: unknown): { play: boolean; rows: string[] } {
  const value = answer as { kind?: unknown; rows?: unknown };
  if (!value || (value.kind !== "play" && value.kind !== "other") || !Array.isArray(value.rows)) {
    throw new Error("Unexpected transcription");
  }
  if (value.kind === "other") {
    return { play: false, rows: [] };
  }
  const rows = value.rows.filter((row): row is string => typeof row === "string")
    .map((row) => row.replace(/\s+/g, " ").trim())
    // The book's dash after a name ("ORGON. — Text") sometimes comes along: "ORGON: — Text".
    .map((row) => row.replace(/^(\p{Lu}[^:()*]{0,39}?)\.?\s*:\s*[-‒–—−]+\s*/u, "$1: "))
    .filter((row) => row.length > 0);
  return { play: true, rows };
}

/** Base64 of an image, in pieces so a large page does not overflow the call stack. */
export function base64(bytes: ArrayBuffer): string {
  const data = new Uint8Array(bytes);
  let binary = "";
  for (let i = 0; i < data.length; i += 0x8000) {
    binary += String.fromCharCode(...data.subarray(i, i + 0x8000));
  }
  return btoa(binary);
}
