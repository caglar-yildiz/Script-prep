// Fetches public App Store and Google Play data: search order, autocomplete
// suggestions and the size of the apps in the results. No API key is needed.

export type Store = 'ios' | 'android';

export interface App {
  id: string; // iOS bundle ID or Android package name
  name: string;
  ratings: number; // rating count
  installs: number | null; // Android only
}

const UA =
  'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Safari/605.1.15';

// App Store storefront IDs, needed by the suggestion endpoint.
const STOREFRONTS: Record<string, number> = {
  us: 143441, gb: 143444, tr: 143480, de: 143443, fr: 143442, es: 143454,
  it: 143450, br: 143503, mx: 143468, pt: 143453, ca: 143455, au: 143460,
};

// Google Play interface language for a market.
const PLAY_LANG: Record<string, string> = {
  us: 'en', gb: 'en', ca: 'en', au: 'en', tr: 'tr', de: 'de', fr: 'fr',
  es: 'es', mx: 'es', it: 'it', br: 'pt-BR', pt: 'pt-PT',
};

const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms));

async function get(url: string, init: RequestInit = {}): Promise<string> {
  for (let attempt = 0; ; attempt++) {
    const res = await fetch(url, {
      ...init,
      headers: { 'User-Agent': UA, ...(init.headers ?? {}) },
    });
    if (res.ok) return res.text();
    if (attempt >= 6 || ![429, 500, 502, 503].includes(res.status)) {
      throw new Error(`${res.status} ${url}`);
    }
    // Apple answers 429 when asked too often; wait as told, or back off up to a minute.
    const retryAfter = Number(res.headers.get('retry-after'));
    await sleep(retryAfter > 0 ? retryAfter * 1000 : Math.min(60_000, 5000 * 2 ** attempt));
  }
}

const decodeXml = (s: string) =>
  s.replace(/&amp;/g, '&').replace(/&lt;/g, '<').replace(/&gt;/g, '>')
    .replace(/&quot;/g, '"').replace(/&#39;/g, "'");

/** Autocomplete suggestions, in the order the store shows them. */
export async function suggest(store: Store, country: string, term: string): Promise<string[]> {
  if (store === 'ios') {
    const front = STOREFRONTS[country];
    if (!front) throw new Error(`No App Store storefront ID for "${country}"; add it to STOREFRONTS.`);
    const xml = await get(
      `https://search.itunes.apple.com/WebObjects/MZSearchHints.woa/wa/hints?clientApplication=Software&term=${encodeURIComponent(term)}`,
      { headers: { 'X-Apple-Store-Front': `${front}-1,29` } },
    );
    return [...xml.matchAll(/<key>term<\/key>\s*<string>([^<]*)<\/string>/g)].map((m) =>
      decodeXml(m[1]).toLowerCase(),
    );
  }
  const hl = PLAY_LANG[country] ?? 'en';
  const req = JSON.stringify([[['IJ4APc', JSON.stringify([[null, [term], [10], [2], 4]]), null, 'generic']]]);
  const body = await get(
    `https://play.google.com/_/PlayStoreUi/data/batchexecute?rpcids=IJ4APc&hl=${hl}&gl=${country.toUpperCase()}`,
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded;charset=UTF-8' },
      body: `f.req=${encodeURIComponent(req)}`,
    },
  );
  const line = body.split('\n').find((l) => l.startsWith('[["wrb.fr"'));
  if (!line) return [];
  const inner = JSON.parse(JSON.parse(line)[0][2]);
  const rows: unknown[] = inner?.[0]?.[0] ?? [];
  return rows.map((r) => String((r as unknown[])[0]).toLowerCase());
}

/**
 * Search results in the store's own order: numeric track IDs on iOS, package names on
 * Android. The App Store web search lists results in the same order as the iPhone App
 * Store, up to about 50; Google Play's search page holds about 30.
 */
export async function searchIds(store: Store, country: string, term: string): Promise<string[]> {
  if (store === 'ios') {
    const html = await get(`https://apps.apple.com/${country}/iphone/search?term=${encodeURIComponent(term)}`);
    return [...new Set([...html.matchAll(/\/id(\d{6,12})/g)].map((m) => m[1]))];
  }
  const hl = PLAY_LANG[country] ?? 'en';
  const html = await get(
    `https://play.google.com/store/search?q=${encodeURIComponent(term)}&c=apps&hl=${hl}&gl=${country}`,
  );
  return [...new Set([...html.matchAll(/details\?id=([A-Za-z0-9._]+)/g)].map((m) => m[1]))];
}

interface ItunesApp { trackId: number; bundleId: string; trackName: string; userRatingCount?: number }

async function itunesLookup(ids: string[], country: string): Promise<Map<string, ItunesApp>> {
  if (ids.length === 0) return new Map();
  const json = JSON.parse(
    await get(`https://itunes.apple.com/lookup?id=${ids.join(',')}&country=${country}`),
  ) as { results: ItunesApp[] };
  return new Map(json.results.map((r) => [String(r.trackId), r]));
}

/** Our app's place (1-based) in a search, or null if it is not in the results the store shows. */
export async function rankOf(store: Store, country: string, term: string, appId: string): Promise<number | null> {
  const ids = await searchIds(store, country, term);
  if (store === 'android') {
    const i = ids.indexOf(appId);
    return i >= 0 ? i + 1 : null;
  }
  const byId = await itunesLookup(ids, country);
  const i = ids.findIndex((id) => byId.get(id)?.bundleId === appId);
  return i >= 0 ? i + 1 : null;
}

/** The first `limit` apps for a search, in the store's own order. */
export async function search(store: Store, country: string, term: string, limit = 10): Promise<App[]> {
  const ids = (await searchIds(store, country, term)).slice(0, limit);
  if (store === 'ios') {
    const byId = await itunesLookup(ids, country);
    return ids.flatMap((id) => {
      const r = byId.get(id);
      return r ? [{ id: r.bundleId, name: r.trackName, ratings: r.userRatingCount ?? 0, installs: null }] : [];
    });
  }
  const apps: App[] = [];
  for (const id of ids) {
    apps.push(await playDetails(id, country));
    await sleep(150);
  }
  return apps;
}

async function playDetails(id: string, country: string): Promise<App> {
  // English page so that the "Downloads" and "reviews" labels can be found.
  const html = await get(`https://play.google.com/store/apps/details?id=${id}&hl=en&gl=${country}`);
  const name = decodeXml(html.match(/<title[^>]*>([^<]*?) - Apps on Google Play<\/title>/)?.[1] ?? id);
  const installsText = html.match(/>([0-9][0-9.,]*[KMB]?)\+<\/div><div[^>]*>Downloads/)?.[1];
  const ratingsText = html.match(/>([0-9][0-9.,]*[KMB]?) reviews/)?.[1];
  return { id, name, ratings: parseCount(ratingsText), installs: installsText ? parseCount(installsText) : null };
}

function parseCount(text: string | undefined): number {
  if (!text) return 0;
  const n = parseFloat(text.replace(/,/g, ''));
  const mult = { K: 1e3, M: 1e6, B: 1e9 }[text.slice(-1)] ?? 1;
  return Math.round(n * mult);
}

export { sleep };
