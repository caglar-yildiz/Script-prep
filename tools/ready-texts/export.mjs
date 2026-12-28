// Writes the ready texts both apps list (plays, scenes and monologues) from the memostage.com source:
//   node tools/ready-texts/export.mjs ../memostage [output folder]
// Output: app/src/main/assets/ready/<language>/ (the iPhone app copies the same folder, see ios/project.yml),
// and index.json, by which an installed app sees what is new on the site (ReadyStore in both apps).
// The texts are never edited here. To change one, change it on the site and run this again.
import { execFileSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { mkdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { registerHooks } from 'node:module';
import { dirname, join, resolve } from 'node:path';
import { pathToFileURL } from 'node:url';
import { markPath } from './svg-path.mjs';

const site = resolve(process.argv[2] ?? join(import.meta.dirname, '../../../memostage'));
const out = resolve(process.argv[3] ?? join(import.meta.dirname, '../../app/src/main/assets/ready'));
const src = (file) => join(site, 'src', file);

// The site keeps its texts inside its page functions; these two hand each one over as it is built.
const texts = [], playList = [];
globalThis.READY = { text: (lang, t) => texts.push([lang, t]), play: (lang, p) => playList.push([lang, p]) };
registerHooks({
  load(url, context, next) {
    const loaded = next(url, context);
    const at = { '/src/lib.mjs': ['export function textPage(lang, t) {', 'text(lang, t)'], '/src/plays.mjs': ['export function playPages(lang, p) {', 'play(lang, p)'] };
    const hook = Object.entries(at).find(([end]) => url.endsWith(end));
    if (!hook) return loaded;
    const [head, call] = hook[1], code = loaded.source.toString();
    if (!code.includes(head)) throw new Error(`${url} changed: ${head}`);
    return { ...loaded, source: code.replace(head, `${head} READY.${call};`) };
  },
});

/** Every ready play is a whole text, so labels that say so are left out. */
const GENERIC = /^(tam metin|yeni çeviri|full text|testo completo)$/i;

const L = {
  tr: { act: (n) => `${n}. Perde`, scene: (n) => `${n}. Sahne`, solo: 'KONUŞMACI', sample: 'Kısa sahne', ece: ['Ece ile Mert', 'Prömiyere on dakika var ve Mert’in şapkası ortada yok.', 'İki rol, herkes oynayabilir · komedi'] },
  en: { act: (n) => `Act ${n}`, scene: (n) => `Scene ${n}` },
  it: { act: (n) => `Atto ${n}`, scene: (n) => `Scena ${n}` },
};
const pool = JSON.parse(readFileSync(src('pool.json'), 'utf8'));
const plain = (s) => String(s ?? '').replace(/<[^>]+>/g, '').replace(/&quot;/g, '"').replace(/&lt;/g, '<').replace(/&amp;/g, '&').replace(/\s+/g, ' ').trim();
const clean = (value) => Object.fromEntries(Object.entries(value).filter(([, v]) => v !== undefined && v !== '' && v !== false && !(Array.isArray(v) && !v.length)));
const id = (path) => path.split('/').filter(Boolean).pop();

const tone = (s) => (/komedi|comed|comic|commedia/i.test(s) ? 'comedy' : /traj|trag/i.test(s) ? 'tragedy' : /dram/i.test(s) ? 'drama' : undefined);
/** Who a monologue is for, from its label: a woman, a man, or anyone. */
const whoOf = (tags) => {
  const t = tags.join(' ');
  const w = /kadın|\bwoman|\bdonna/i.test(t), m = /erkek|\bman\b|\buomo/i.test(t);
  return w === m ? 'any' : w ? 'woman' : 'man';
};
/** Who plays a scene for two, from its label. */
const pairOf = (label) => pair(label.toLocaleLowerCase('tr'));
const pair = (s) => (/iki erkek|two men|due uomini|2 uomini/i.test(s) ? 'men' : /iki kadın|two women|due donne/i.test(s) ? 'women'
  : /(kadın ve|woman and man|donna e uomo|uomo e donna|anne ve oğul|kadın ve erkek)/i.test(s) ? 'mixed' : undefined);

const ROMAN = { I: 1, V: 5, X: 10 };
const roman = (r) => [...r].reduce((n, c, i, a) => n + (ROMAN[c] < ROMAN[a[i + 1]] ? -ROMAN[c] : ROMAN[c]), 0);

/** A line the app reads as one cue; brackets inside a direction are the direction's own. */
const oneLine = (x) => plain(Array.isArray(x) ? x.join(' ') : x);
const direction = (d) => `(${oneLine(d).replace(/[([]/g, '').replace(/[)\]]/g, '')})`;

/**
 * A name the way the app reads one: letters first ("1. MUHAFIZ" is "MUHAFIZ 1"), no commas, and all
 * in capitals where two speak together. PROLOG alone would be a heading.
 */
const AND = { tr: 'VE', en: 'AND', it: 'E' };
let lang = 'tr';
const roleName = (r) => r.replace(/\s+/g, ' ').trim().replace(/^(\d+)\.?\s+(.+)$/, '$2 $1')
  .replace(/, etc\.?$/i, ' AND OTHERS').replace(/, and /gi, ' AND ').replace(/ and /g, ' AND ').replace(/ e /g, ' E ').replace(/, /g, ` ${AND[lang]} `)
  .replace(/^PROLOG$/, 'PROLOG OYUNCUSU').replace(/^PROLOGUE$/, 'PROLOGUE PLAYER');
/** A turn with no words, only a gesture: the app has nothing to read there, so it is a direction. */
const silent = (text) => !text.replace(/\([^()]*\)/g, '').replace(/[\s.…!?—-]/g, '');

function playText(lang, p, acts) {
  const w = L[lang], sections = [];
  const rows = [], wordless = [];
  acts.forEach((act, a) => {
    if (acts.length > 1) rows.push('', p.parts ? `${w.act(a + 1)}: ${p.parts[a]}` : w.act(a + 1));
    let count = 0;
    act.scenes.forEach((s, k) => {
      const spoken = (i) => i.r && !silent(oneLine(i.x));
      const numbered = /^SCEN[EA] ([IVX0]+)\.?\s*(.*)$/.exec(s.title);
      const name = plain(numbered ? numbered[2].replace(/\.$/, '') : s.title);
      const lines = s.items.filter(spoken);
      if (!lines.length) {
        // A scene without words (a dance, a pantomime) opens the next one.
        wordless.push(...s.items.map((i) => direction(i.d ?? `${i.r}: ${oneLine(i.x)}`)));
        return;
      }
      count++;
      const number = numbered && numbered[1] !== '0' ? roman(numbered[1]) : count;
      rows.push('', `${w.scene(number)}${name ? `: ${name}` : ''}`);
      rows.push(...wordless.splice(0));
      for (const i of s.items) rows.push(i.d ? direction(i.d) : spoken(i) ? `${roleName(i.r)}: ${oneLine(i.x)}` : direction(`${i.r}: ${oneLine(i.x)}`));
      const cast = [...new Set(lines.map((i) => roleName(i.r)))];
      sections.push({ act: a + 1, at: `${a + 1}-${k + 1}`, number, title: name, lines: lines.length, cast });
    });
  });
  rows.push(...wordless);
  return { text: `${rows.join('\n').trim()}\n`, sections };
}

rmSync(out, { recursive: true, force: true });
const files = {};
const write = (file, data) => {
  mkdirSync(dirname(join(out, file)), { recursive: true });
  writeFileSync(join(out, file), data);
  files[file] = createHash('sha256').update(data).digest('hex');
};

for (lang of ['tr', 'en', 'it']) {
  const w = L[lang];
  const pages = (await import(pathToFileURL(src(`${lang}.mjs`)))).default;
  const mine = (all) => all.filter(([code]) => code === lang).map(([, x]) => x);

  const speeches = mine(texts).filter((t) => !t.lines).map((t) => {
    const tags = t.tags.map(plain);
    const minutes = tags.find((x) => /\d|minut/i.test(x)) ?? '';
    return clean({
      id: id(t.path), title: plain(t.h1), name: plain(t.name), quote: plain(t.quote) || (/[“«].+[”»]/.exec(plain(t.h1)) ?? [])[0], by: plain(t.by), tags,
      who: whoOf(tags), tone: tone(tags.join(' ')), short: !/(2|two|due|3|three|tre)\b/i.test(minutes.replace(/1[–-]1,5/, '1')), prose: !!t.prose,
      parts: t.parts.map(([name, lines]) => ({ name: plain(name), lines: lines.map(plain) })),
      happening: plain(t.happening), how: t.how.map((x) => x.map(plain)), two: t.two.map((x) => x.map(plain)),
      words: (t.words ?? []).map((x) => x.map(plain)), learn: t.learn.map(plain), source: plain(t.source),
    });
  });
  const speechIds = new Set(speeches.map((s) => s.id));
  const plays = [], byPath = new Map();
  for (const p of mine(playList)) {
    const { text, sections } = playText(lang, p, JSON.parse(readFileSync(src(`plays/${p.file}.json`), 'utf8')));
    write(`${lang}/plays/${p.slug}.txt`, text);
    const info = pool.find((x) => x.site?.[lang] && id(x.site[lang]) === p.slug);
    const total = info?.total ?? new Set(sections.flatMap((s) => s.cast)).size;
    const play = clean({
      slug: p.slug, title: plain(p.title), author: plain(p.author), short: plain(p.short), lead: plain(p.lead), tags: p.tags.map(plain).filter((x) => !GENERIC.test(x)),
      tone: tone(`${info?.genre ?? ''}`) ?? tone(p.tags.join(' ')), brief: (info?.duration ?? 999) <= 60, few: total <= 3,
      look: p.look, mark: markPath(p.mark), source: plain(p.source), parts: p.parts?.map(plain), sections,
      picks: p.picks.map((c) => (c.href ? (speechIds.has(id(c.href)) ? { speech: id(c.href) } : null) : { at: `${c.act}-${c.scene}` }) && clean({
        ...(c.href ? { speech: id(c.href) } : { section: sections.findIndex((s) => s.at === `${c.act}-${c.scene}`) }), title: plain(c.title), text: plain(c.text), meta: plain(c.meta) })).filter(Boolean),
    });
    if (play.picks.some((c) => c.section === -1)) throw new Error(`${p.slug}: a pick has no scene`);
    plays.push(play);
    byPath.set(p.slug, play);
  }
  for (const p of plays) for (const s of p.sections) if (!s.title) delete s.title;

  // Scenes: the site's own short scene, scenes that are texts of their own, and scenes picked from the plays.
  const scenes = [];
  const own = (slug, title, by, detail, meta, lines) => {
    write(`${lang}/scenes/${slug}.txt`, `${lines.map((l) => `${l.before ? `${direction(l.before)}\n` : ''}${roleName(l.role)}: ${l.note ? `(${plain(l.note)}) ` : ''}${plain(l.text)}`).join('\n')}\n`);
    scenes.push(clean({ id: slug, title, by, text: detail, meta, tone: tone(meta), who: pairOf(meta), lines: lines.length, cast: [...new Set(lines.map((l) => roleName(l.role)))] }));
  };
  if (lang === 'tr') own('ece-ile-mert', w.ece[0], w.sample, w.ece[1], w.ece[2], JSON.parse(readFileSync(src('scene-tr.json'), 'utf8')));
  for (const t of mine(texts).filter((x) => x.lines)) own(id(t.path), plain(t.h1), plain(t.by), plain(t.happening), t.tags.map(plain).join(' · '), t.lines);
  const list = pages.find((p) => ({ tr: '/tr/sahneler/', en: '/en/scenes/', it: '/it/scene/' })[lang] === p.path);
  for (const [, slug, at, title, detail, meta] of list.body().matchAll(/<a class="card" href="\/\w+\/\w+\/([\w-]+)\/[\w-]+\/#(\d+-\d+)"><h3>(.*?)<\/h3><p class="by">(.*?)<\/p><p class="meta">(.*?)<\/p>/g)) {
    const play = byPath.get(slug), section = play?.sections.findIndex((s) => s.at === at) ?? -1;
    if (section < 0) throw new Error(`${slug} ${at}: no such scene`);
    const name = plain(title).startsWith(`${play.title}: `) ? plain(title).slice(play.title.length + 2) : plain(title);
    scenes.push(clean({ id: `${slug}-${at}`, title: name, by: play.title, text: plain(detail), meta: plain(meta), tone: tone(meta) ?? play.tone, who: pairOf(meta), play: slug, section, lines: play.sections[section].lines, cast: play.sections[section].cast }));
  }
  for (const p of plays) for (const s of p.sections) delete s.at;

  // The best-known titles first, then the shelf order of the site.
  const first = { tr: ['marti', 'hamlet', 'ayi', 'macbeth', 'antigone', 'cimri'], en: [], it: [] }[lang];
  plays.sort((a, b) => ((first.indexOf(a.slug) + 1 || 99) - (first.indexOf(b.slug) + 1 || 99)));
  write(`${lang}/catalog.json`, JSON.stringify({ plays, scenes }));
  write(`${lang}/speeches.json`, JSON.stringify(speeches));
  console.log(lang, plays.length, 'plays', scenes.length, 'scenes', speeches.length, 'monologues');
}

// An app takes the texts of a later `made` than its own: when the site last changed, in seconds. `format` goes up
// when an app of today could not read the files any more.
const made = Number(execFileSync('git', ['-C', site, 'log', '-1', '--format=%ct'], { encoding: 'utf8' }));
writeFileSync(join(out, 'index.json'), JSON.stringify({ format: 1, made, files }));
