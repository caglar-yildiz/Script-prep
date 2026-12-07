// App Store and Google Play keyword research for Memo Everything. See README.md.

import { appendFileSync, existsSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { difficulty, norm, popularity } from './score.ts';
import { rankOf, sleep, suggest, type Store } from './stores.ts';

const HERE = dirname(fileURLToPath(import.meta.url));
const HISTORY = join(HERE, 'history.csv');
const APP_ID = 'com.memoeverything.app'; // the same on both stores

interface Listing {
  country: string;
  targets: string[];
  ios: { name: string; subtitle: string; keywords: string };
  play: { title: string; short: string };
}
const listingsFile =
  process.argv.find((a) => a.startsWith('--listings='))?.slice(11) ?? join(HERE, 'listings.json');
const listings = (): Record<string, Listing> => {
  const all = JSON.parse(readFileSync(listingsFile, 'utf8'));
  delete all._comment;
  return all;
};

interface Row {
  keyword: string;
  popularity: number;
  typed: string;
  difficulty: number;
  titleMatches: number;
  weakSpot: string;
  ourRank: string;
  top3: string;
}

async function measure(store: Store, country: string, keywords: string[], save: boolean): Promise<Row[]> {
  const rows: Row[] = [];
  for (const keyword of keywords) {
    process.stderr.write(`  ${store}/${country}: ${keyword}…\n`);
    const pop = await popularity(store, country, keyword);
    const diff = await difficulty(store, country, keyword);
    const rank = await rankOf(store, country, keyword, APP_ID);
    rows.push({
      keyword,
      popularity: pop.score,
      typed: pop.typed ? `"${pop.typed}" #${pop.position}` : '—',
      difficulty: diff.score,
      titleMatches: diff.titleMatches,
      weakSpot: diff.weakSpot ? `#${diff.weakSpot}` : '—',
      ourRank: rank ? `#${rank}` : '—',
      top3: diff.top.slice(0, 3).map((a) => `${a.name.slice(0, 22)} (${short(a.ratings)})`).join(', '),
    });
    await sleep(300);
  }
  if (save) {
    if (!existsSync(HISTORY)) {
      writeFileSync(HISTORY, 'date,store,country,keyword,popularity,difficulty,title_matches,weak_spot,our_rank\n');
    }
    const date = new Date().toISOString().slice(0, 10);
    for (const r of rows) {
      appendFileSync(
        HISTORY,
        [date, store, country, `"${r.keyword}"`, r.popularity, r.difficulty, r.titleMatches,
          r.weakSpot.replace('#', ''), r.ourRank.replace('#', '')].map((v) => (v === '—' ? '' : v)).join(',') + '\n',
      );
    }
  }
  return rows;
}

const short = (n: number) => (n >= 1e6 ? `${(n / 1e6).toFixed(1)}M` : n >= 1e3 ? `${(n / 1e3).toFixed(1)}K` : `${n}`);

function table(rows: Row[]) {
  const head = ['Keyword', 'Pop.', 'Shown after', 'Diff.', 'Title', 'Weak spot', 'Us', 'Top 3 (ratings)'];
  const body = rows
    .sort((a, b) => b.popularity - b.difficulty / 2 - (a.popularity - a.difficulty / 2))
    .map((r) => [r.keyword, r.popularity, r.typed, r.difficulty, `${r.titleMatches}/10`, r.weakSpot, r.ourRank, r.top3].map(String));
  console.log(`| ${head.join(' | ')} |\n| ${head.map(() => '---').join(' | ')} |`);
  for (const line of body) console.log(`| ${line.join(' | ')} |`);
}

/** Checks a listing against the store rules that decide what it can be found for. */
function check(lang: string, l: Listing): string[] {
  const notes: string[] = [];
  const words = (s: string) => norm(s, l.country).split(' ').filter(Boolean);
  const limit = (field: string, text: string, max: number) => {
    if ([...text].length > max) notes.push(`✗ ${field}: ${[...text].length}/${max} characters, too long`);
    else if ([...text].length < max - 5) notes.push(`· ${field}: ${[...text].length}/${max}, ${max - [...text].length} characters unused`);
  };

  // App Store: name, subtitle and keyword field are indexed together, each word once.
  limit('iOS name', l.ios.name, 30);
  limit('iOS subtitle', l.ios.subtitle, 30);
  limit('iOS keywords', l.ios.keywords, 100);
  if (/,\s/.test(l.ios.keywords)) notes.push('✗ iOS keywords: spaces after commas waste characters');
  const visible = new Set([...words(l.ios.name), ...words(l.ios.subtitle)]);
  const kw = l.ios.keywords.split(',').flatMap(words);
  const repeated = kw.filter((w) => visible.has(w));
  if (repeated.length) notes.push(`✗ iOS keywords repeat words already in the name or subtitle: ${[...new Set(repeated)].join(', ')}`);
  const sub = words(l.ios.subtitle);
  const inName = sub.filter((w) => words(l.ios.name).includes(w));
  if (inName.length) notes.push(`✗ iOS subtitle repeats the name: ${inName.join(', ')}`);
  const iosWords = new Set([...visible, ...kw]);
  const iosMissing = l.targets.filter((t) => !words(t).every((w) => iosWords.has(w)));
  if (iosMissing.length) notes.push(`✗ iOS cannot be found for: ${iosMissing.join(', ')}`);
  const iosWeak = l.targets.filter(
    (t) => !iosMissing.includes(t) && !words(t).every((w) => visible.has(w)),
  );
  if (iosWeak.length) notes.push(`· iOS has these only in the keyword field, not the name or subtitle (weaker): ${iosWeak.join(', ')}`);

  // Google Play: title and short description weigh most; phrases count.
  limit('Play title', l.play.title, 30);
  limit('Play short description', l.play.short, 80);
  const playText = ` ${norm(`${l.play.title} ${l.play.short}`, l.country)} `;
  const playMissing = l.targets.filter((t) => !playText.includes(` ${norm(t, l.country)}`));
  if (playMissing.length) notes.push(`· Play title and short description lack the exact phrase: ${playMissing.join(', ')}`);

  return notes.map((n) => `${lang}: ${n}`);
}

async function main() {
  const [cmd, ...args] = process.argv.slice(2);
  const save = !args.includes('--no-save');
  const rest = args.filter((a) => !a.startsWith('--'));

  if (cmd === 'keywords') {
    const [store, country, ...keywords] = rest as [Store, string, ...string[]];
    if (!['ios', 'android'].includes(store) || !country || keywords.length === 0) return usage();
    table(await measure(store, country, keywords, save));
  } else if (cmd === 'suggest') {
    const [store, country, seed] = rest as [Store, string, string];
    if (!seed) return usage();
    const seen = new Set<string>();
    const seeds = args.includes('--deep') ? [seed, ...'abcdefghijklmnopqrstuvwxyz'.split('').map((c) => `${seed} ${c}`)] : [seed];
    for (const s of seeds) {
      for (const term of await suggest(store, country, s)) if (!seen.has(term)) { seen.add(term); console.log(term); }
      await sleep(150);
    }
  } else if (cmd === 'check') {
    const all = listings();
    for (const lang of rest.length ? rest : Object.keys(all)) {
      if (!all[lang]) { console.error(`No listing for "${lang}" in listings.json`); continue; }
      for (const n of check(lang, all[lang])) console.log(n);
      console.log();
    }
  } else if (cmd === 'audit') {
    const all = listings();
    const stores = (args.find((a) => a.startsWith('--store='))?.slice(8) ?? 'ios,android').split(',') as Store[];
    for (const lang of rest.length ? rest : Object.keys(all)) {
      const l = all[lang];
      if (!l) { console.error(`No listing for "${lang}" in listings.json`); continue; }
      console.log(`\n## ${lang} (${l.country})\n`);
      for (const n of check(lang, l)) console.log(`- ${n}`);
      for (const store of stores) {
        console.log(`\n### ${store === 'ios' ? 'App Store' : 'Google Play'}\n`);
        table(await measure(store, l.country, l.targets, save));
      }
    }
  } else usage();
}

function usage() {
  console.log(`Usage (from the repository root):
  node marketing/aso/aso.ts keywords <ios|android> <country> "keyword" ...   measure keywords
  node marketing/aso/aso.ts suggest <ios|android> <country> "seed" [--deep]  list store suggestions
  node marketing/aso/aso.ts check [lang ...]                                 check listings.json
  node marketing/aso/aso.ts audit [lang ...] [--store=ios|android]           check + measure targets
check and audit read --listings=<file> instead of listings.json when given, to try a draft.
Measurements are added to marketing/aso/history.csv unless --no-save is given.`);
}

await main();
