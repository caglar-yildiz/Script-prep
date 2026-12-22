// Compares the models that can tidy scanned pages on the same text: each one tidies the pages the
// way the apps send them (6 pages a request, the first request alone, names carried forward) and
// then checks the cast. Writes, per model, the tidied rows, the names with how often each speaks,
// the cast check's answer, the tokens used and the time taken.
//
//   node scripts/compare-tidy.mjs pages.json out-dir [gemini claude-haiku-5-5 claude-sonnet-5-6 ...]
//
// pages.json is [[row, ...], ...], one list of rows per page, as text recognition read them
// (scripts/ocr-pdf.sh makes one from a scanned PDF). MEMO_ID_TOKEN must hold a Firebase ID token of
// a user listed in the Worker's TIDY_TESTERS; it is never printed. The play's text stays on this
// computer and the Worker, which keeps none of it.
import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { join } from "node:path";

const WORKER = process.env.MEMO_WORKER ?? "https://memo-studio.cayildiz01.workers.dev";
const PAGES_PER_REQUEST = 6;
const CHARS_PER_REQUEST = 18_000;
const IN_FLIGHT = 3;
const CONTEXT_ROWS = 8;

const [input, outDir, ...asked] = process.argv.slice(2);
const models = asked.length ? asked : ["gemini", "claude-haiku-5-5", "claude-sonnet-5-6"];
const token = process.env.MEMO_ID_TOKEN;
if (!input || !outDir || !token) {
  console.error("Usage: MEMO_ID_TOKEN=... node scripts/compare-tidy.mjs pages.json out-dir [models...]");
  process.exit(2);
}
const pages = JSON.parse(readFileSync(input, "utf8")).map((rows) => rows.filter((r) => r.trim()));

async function post(path, body) {
  for (let attempt = 0; ; attempt++) {
    const response = await fetch(WORKER + path, {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: `Bearer ${token}` },
      body: JSON.stringify(body),
    });
    if (response.ok) {
      return response.json();
    }
    const text = (await response.text()).slice(0, 300);
    if (attempt >= 1 || [400, 401, 402, 404, 429].includes(response.status)) {
      throw new Error(`${path}: HTTP ${response.status} ${text}`);
    }
  }
}

function batchesOf(list) {
  const batches = [];
  for (let start = 0; start < list.length;) {
    let end = start;
    let chars = 0;
    while (end < list.length && end - start < PAGES_PER_REQUEST) {
      const size = list[end].reduce((sum, row) => sum + row.length + 1, 0);
      if (end > start && chars + size > CHARS_PER_REQUEST) break;
      chars += size;
      end++;
    }
    batches.push([start, end]);
    start = end;
  }
  return batches;
}

/** The same loose test as the apps' TidyCast.speaker. */
function speaker(row) {
  if (row.startsWith("*") || row.startsWith("(")) return null;
  const colon = row.indexOf(": ");
  if (colon < 1 || colon > 40) return null;
  const name = row.slice(0, colon).trim();
  if (!/^\p{L}/u.test(name) || /[.;!?"“”]/.test(name) || name.split(/\s+/).length > 6) return null;
  return name;
}

async function run(model) {
  const started = Date.now();
  const usage = { input: 0, output: 0 };
  const tidied = pages.map((rows) => ({ play: true, rows, tidied: false }));
  const roles = [];
  const batches = batchesOf(pages);
  const send = ([start, end]) => {
    let before = [];
    for (let i = start - 1; i >= 0 && before.length === 0; i--) before = pages[i];
    return post("/v1/tidy", {
      model,
      roles: [...roles],
      context: before.slice(-CONTEXT_ROWS),
      pages: pages.slice(start, end).map((rows, i) => ({ page: start + i + 1, rows })),
    });
  };
  const take = (answer) => {
    usage.input += answer.usage?.input ?? 0;
    usage.output += answer.usage?.output ?? 0;
    for (const page of answer.pages) {
      if (page.kept) continue;
      tidied[page.page - 1] = { play: page.play, rows: page.rows, tidied: true, model: answer.model };
      for (const row of page.play ? page.rows : []) {
        const name = speaker(row);
        if (name && !roles.includes(name)) roles.push(name);
      }
    }
  };
  take(await send(batches[0]));
  for (let i = 1; i < batches.length; i += IN_FLIGHT) {
    for (const answer of await Promise.all(batches.slice(i, i + IN_FLIGHT).map(send))) take(answer);
  }
  const names = new Map();
  for (const page of tidied) {
    for (const row of page.tidied && page.play ? page.rows : []) {
      const name = speaker(row);
      if (!name) continue;
      const entry = names.get(name) ?? { name, count: 0, examples: [] };
      entry.count++;
      const text = row.slice(row.indexOf(": ") + 2).trim();
      if (entry.examples.length < 2 && text) entry.examples.push(text.slice(0, 150));
      names.set(name, entry);
    }
  }
  const cast = tidied.flatMap((p) => (p.tidied && p.play ? p.rows : []))
    .filter((r) => r.length > 2 && r.startsWith("*") && r.endsWith("*")).slice(0, 40).map((r) => r.slice(1, -1).trim());
  const check = names.size ? await post("/v1/tidy/cast", { model, names: [...names.values()].slice(0, 150), cast }) : { names: [] };
  usage.input += check.usage?.input ?? 0;
  usage.output += check.usage?.output ?? 0;
  return { model, seconds: Math.round((Date.now() - started) / 1000), usage, tidied, names: [...names.values()], check };
}

mkdirSync(outDir, { recursive: true });
const summary = [];
for (const model of models) {
  try {
    const result = await run(model);
    const dir = join(outDir, model);
    mkdirSync(dir, { recursive: true });
    writeFileSync(join(dir, "rows.txt"), result.tidied.map((p, i) =>
      `=== PAGE ${i + 1} ${p.play ? "" : "(not the play)"}${p.tidied ? ` [${p.model}]` : " [kept]"}\n${p.rows.join("\n")}`).join("\n\n"));
    writeFileSync(join(dir, "names.json"), JSON.stringify({ names: result.names, check: result.check.names }, null, 2));
    const characters = result.check.names.filter((n) => n.kind === "character").map((n) => n.as);
    summary.push({ model, seconds: result.seconds, usage: result.usage, kept: result.tidied.filter((p) => !p.tidied).length,
      names: result.names.length, characters: [...new Set(characters)] });
    console.log(`${model}: ${result.seconds}s, ${result.usage.input} in / ${result.usage.output} out tokens, ` +
      `${result.names.length} names, ${new Set(characters).size} characters after the check`);
  } catch (error) {
    summary.push({ model, error: String(error.message ?? error) });
    console.log(`${model}: ${error.message ?? error}`);
  }
}
writeFileSync(join(outDir, "summary.json"), JSON.stringify(summary, null, 2));
