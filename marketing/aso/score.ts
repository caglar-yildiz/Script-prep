// Popularity and difficulty estimates built from public store data.
//
// Popularity (5-100): how few letters a user has to type before the store suggests
// the keyword. Stores rank suggestions by how often people search them, so a term
// that shows up after two letters is searched far more than one that only shows up
// when typed in full. A term that never shows up gets 5, like Apple's own floor.
// It is a coarse, relative signal: compare keywords with each other (high, middle,
// low), not with the exact numbers of paid tools. Checked against Apple's own
// popularity for five US terms in December 2026: the order of the top three and
// the bottom two matched.
//
// Difficulty (0-100): how strong the apps already in the top 10 are (rating count,
// and installs on Google Play) and how many of them have the keyword in their name.

import { search, suggest, sleep, type App, type Store } from './stores.ts';

export interface PopularityResult {
  score: number;
  typed: string | null; // the shortest prefix that brought the term up
  position: number | null; // its place in that suggestion list (1-based)
}

export async function popularity(store: Store, country: string, keyword: string): Promise<PopularityResult> {
  const term = norm(keyword, country);
  const firstWord = term.split(' ')[0].length;
  for (let len = 1; len <= term.length; len++) {
    const prefix = term.slice(0, len);
    const list = await suggest(store, country, prefix);
    await sleep(120);
    const i = list.findIndex((s) => norm(s, country) === term);
    if (i >= 0) {
      // Share of the term still untyped, weighted down a little for lower positions.
      let score = 100 * ((term.length - len + 1) / term.length) * (1 - 0.04 * i);
      // Once letters of a later word are typed, few terms are left to compete with, so
      // even rarely searched terms show up (often because an app has that name): halve.
      if (len > firstWord + 1) score /= 2;
      return { score: Math.min(100, Math.max(6, Math.round(score))), typed: prefix, position: i + 1 };
    }
  }
  return { score: 5, typed: null, position: null };
}

export interface DifficultyResult {
  score: number;
  titleMatches: number; // top-10 apps with every word of the keyword in their name
  weakSpot: number | null; // first rank held by a small app (fewer than 100 ratings)
  top: App[];
}

export async function difficulty(store: Store, country: string, keyword: string): Promise<DifficultyResult> {
  const top = await search(store, country, keyword, 10);
  if (top.length === 0) return { score: 0, titleMatches: 0, weakSpot: null, top };
  const words = norm(keyword, country).split(' ').filter(Boolean);
  const strength = (a: App) => {
    const byRatings = Math.min(1, Math.log10(1 + a.ratings) / 5); // 100k ratings = 1
    if (a.installs == null) return byRatings;
    const byInstalls = Math.min(1, Math.log10(1 + a.installs) / 7); // 10M installs = 1
    return (byRatings + byInstalls) / 2;
  };
  const titleMatches = top.filter((a) => {
    const name = norm(a.name, country);
    return words.every((w) => name.includes(stem(w)));
  }).length;
  const mean = top.reduce((s, a) => s + strength(a), 0) / 10; // empty slots count as 0
  const weak = top.findIndex((a) => a.ratings < 100);
  return {
    score: Math.round(100 * (0.7 * mean + 0.3 * (titleMatches / 10))),
    titleMatches,
    weakSpot: weak >= 0 ? weak + 1 : top.length < 10 ? top.length + 1 : null,
    top,
  };
}

export function norm(s: string, country: string): string {
  const locale = country === 'tr' ? 'tr' : 'en';
  return s.toLocaleLowerCase(locale).replace(/[^\p{L}\p{N} ]+/gu, ' ').replace(/\s+/g, ' ').trim();
}

// "lines" should match "line", "memorize" should match "memorizing".
const stem = (w: string) => (w.length > 4 ? w.slice(0, w.length - 2) : w);
