// Sends the store texts in listings.json (and the Play full descriptions in docs/play-store.md)
// to Google Play and App Store Connect. Without --apply it only shows what would change.
//
// Google Play: title, short and full description per language, through the Play Developer API.
//   Needs PLAY_LISTING_SERVICE_ACCOUNT_JSON (a service account with "Edit store listing").
// App Store: name and subtitle (app information) and keywords (the version being prepared).
//   Needs ASC_KEY_ID, ASC_ISSUER_ID, ASC_KEY_P8 (an App Manager key). Apple only lets these
//   change on a version that is not yet in review, and they go live with that version.
//
// node marketing/aso/publish.ts [--apply] [--store=play|ios]

import { createSign, sign as signData, createPrivateKey } from 'node:crypto';
import { appendFileSync, readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = join(dirname(fileURLToPath(import.meta.url)), '..', '..');
const APP_ID = 'com.memoeverything.app';
const APPLY = process.argv.includes('--apply');
const ONLY = process.argv.find((a) => a.startsWith('--store='))?.slice(8);

// Our language keys → store locales (and the heading of that language in docs/play-store.md).
const LOCALES: Record<string, { play: string; ios: string[]; heading: string }> = {
  en: { play: 'en-US', ios: ['en-US'], heading: '### English (en-US)' },
  tr: { play: 'tr-TR', ios: ['tr'], heading: '### Türkçe (tr-TR)' },
  es: { play: 'es-ES', ios: ['es-ES', 'es-MX'], heading: '### Español (es-ES)' },
  de: { play: 'de-DE', ios: ['de-DE'], heading: '### Deutsch (de-DE)' },
  fr: { play: 'fr-FR', ios: ['fr-FR'], heading: '### Français (fr-FR)' },
  pt: { play: 'pt-BR', ios: ['pt-BR'], heading: '### Português (pt-BR)' },
  it: { play: 'it-IT', ios: ['it'], heading: '### Italiano (it-IT)' },
};

interface Listing {
  ios: { name: string; subtitle: string; keywords: string };
  play: { title: string; short: string };
}
const listings: Record<string, Listing> = JSON.parse(
  readFileSync(join(ROOT, 'marketing/aso/listings.json'), 'utf8'),
);
delete (listings as Record<string, unknown>)._comment;

/** The full description of a language: the first code block under its heading. */
function playFullDescription(heading: string): string {
  const doc = readFileSync(join(ROOT, 'docs/play-store.md'), 'utf8');
  const start = doc.indexOf(`\n${heading}\n`);
  if (start < 0) throw new Error(`No "${heading}" in docs/play-store.md`);
  const block = doc.slice(start).match(/```\n([\s\S]*?)\n```/);
  if (!block) throw new Error(`No full description under "${heading}"`);
  return block[1];
}

// ---------- report ----------

const lines: string[] = [];
const out = (s = '') => {
  console.log(s);
  lines.push(s);
};
const flush = () => {
  if (process.env.GITHUB_STEP_SUMMARY) appendFileSync(process.env.GITHUB_STEP_SUMMARY, lines.join('\n') + '\n');
};
const cell = (s: string | undefined) => (s ?? '—').replace(/\|/g, '\\|').replace(/\n/g, ' ');
function compare(field: string, now: string | undefined, next: string): boolean {
  const same = (now ?? '') === next;
  const show = (s: string | undefined) => (s && s.length > 90 ? `${s.slice(0, 87)}… (${s.length})` : s);
  out(`| ${field} | ${cell(show(now))} | ${same ? '(same)' : cell(show(next))} |`);
  return !same;
}

// ---------- Google Play ----------

const b64url = (b: Buffer | string) => Buffer.from(b).toString('base64url');

async function googleToken(): Promise<string> {
  const sa = JSON.parse(process.env.PLAY_LISTING_SERVICE_ACCOUNT_JSON!);
  const now = Math.floor(Date.now() / 1000);
  const head = b64url(JSON.stringify({ alg: 'RS256', typ: 'JWT' }));
  const body = b64url(JSON.stringify({
    iss: sa.client_email, scope: 'https://www.googleapis.com/auth/androidpublisher',
    aud: 'https://oauth2.googleapis.com/token', iat: now, exp: now + 3600,
  }));
  const signature = createSign('RSA-SHA256').update(`${head}.${body}`).sign(sa.private_key);
  const res = await fetch('https://oauth2.googleapis.com/token', {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({
      grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer',
      assertion: `${head}.${body}.${b64url(signature)}`,
    }),
  });
  if (!res.ok) throw new Error(`Google sign-in failed: ${res.status} ${await res.text()}`);
  return (await res.json()).access_token;
}

async function play() {
  out('## Google Play\n');
  if (!process.env.PLAY_LISTING_SERVICE_ACCOUNT_JSON) {
    out('Skipped: the PLAY_LISTING_SERVICE_ACCOUNT_JSON secret is not set.\n');
    return;
  }
  const token = await googleToken();
  const base = `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${APP_ID}/edits`;
  const call = async (method: string, path: string, body?: unknown) => {
    const res = await fetch(`${base}${path}`, {
      method,
      headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
      body: body ? JSON.stringify(body) : undefined,
    });
    const text = await res.text();
    if (!res.ok) {
      const hint = res.status === 403
        ? ' (the service account lacks "Edit store listing" for this app, or the permission has not reached the API yet; that can take a day)'
        : '';
      throw new Error(`Google Play ${method} ${path}: ${res.status}${hint} ${text}`);
    }
    return text ? JSON.parse(text) : {};
  };

  const edit = await call('POST', '');
  try {
    const current: { language: string; title: string; shortDescription: string; fullDescription: string }[] =
      (await call('GET', `/${edit.id}/listings`)).listings ?? [];
    let changes = 0;
    for (const [lang, loc] of Object.entries(LOCALES)) {
      const l = listings[lang];
      const now = current.find((c) => c.language === loc.play);
      const next = { title: l.play.title, shortDescription: l.play.short, fullDescription: playFullDescription(loc.heading) };
      out(`### ${loc.play}${now ? '' : ' (new language)'}\n\n| Field | In the store | Change to |\n| --- | --- | --- |`);
      const changed = [
        compare('Title', now?.title, next.title),
        compare('Short description', now?.shortDescription, next.shortDescription),
        compare('Full description', now?.fullDescription, next.fullDescription),
      ].some(Boolean);
      out();
      if (changed) {
        changes++;
        if (APPLY) await call('PATCH', `/${edit.id}/listings/${loc.play}`, { language: loc.play, ...next });
      }
    }
    if (APPLY && changes) {
      // Committing sends the listings for review; they go live once Google approves them.
      await call('POST', `/${edit.id}:commit`);
      out(`**Sent ${changes} language(s) to Google Play.** They go live after Google's review.\n`);
      return;
    }
    out(changes ? `${changes} language(s) would change. Run with apply to send them.\n` : 'Nothing to change.\n');
  } finally {
    if (!APPLY) await call('DELETE', `/${edit.id}`).catch(() => {});
  }
}

// ---------- App Store ----------

function appleToken(): string {
  const now = Math.floor(Date.now() / 1000);
  const head = b64url(JSON.stringify({ alg: 'ES256', kid: process.env.ASC_KEY_ID, typ: 'JWT' }));
  const body = b64url(JSON.stringify({ iss: process.env.ASC_ISSUER_ID, iat: now, exp: now + 1200, aud: 'appstoreconnect-v1' }));
  const key = createPrivateKey(process.env.ASC_KEY_P8!);
  const signature = signData('sha256', Buffer.from(`${head}.${body}`), { key, dsaEncoding: 'ieee-p1363' });
  return `${head}.${body}.${b64url(signature)}`;
}

// Versions in these states can still have their texts changed.
const EDITABLE = ['PREPARE_FOR_SUBMISSION', 'DEVELOPER_REJECTED', 'REJECTED', 'METADATA_REJECTED', 'INVALID_BINARY'];

async function ios() {
  out('## App Store\n');
  if (!process.env.ASC_KEY_P8 || !process.env.ASC_KEY_ID || !process.env.ASC_ISSUER_ID) {
    out('Skipped: the ASC_KEY_ID, ASC_ISSUER_ID and ASC_KEY_P8 secrets are not set.\n');
    return;
  }
  const token = appleToken();
  const call = async (method: string, path: string, body?: unknown) => {
    const res = await fetch(`https://api.appstoreconnect.apple.com${path}`, {
      method,
      headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
      body: body ? JSON.stringify(body) : undefined,
    });
    const text = await res.text();
    if (!res.ok) throw new Error(`App Store Connect ${method} ${path}: ${res.status} ${text}`);
    return text ? JSON.parse(text) : {};
  };

  const app = (await call('GET', `/v1/apps?filter[bundleId]=${APP_ID}`)).data[0];
  if (!app) throw new Error(`No app with bundle ID ${APP_ID} in App Store Connect`);

  // App information (name, subtitle): the record that is not the live one.
  const infos = (await call('GET', `/v1/apps/${app.id}/appInfos`)).data as { id: string; attributes: Record<string, string> }[];
  const info = infos.find((i) => !['READY_FOR_SALE', 'READY_FOR_DISTRIBUTION'].includes(i.attributes.state ?? i.attributes.appStoreState));
  // Version (keywords): one still being prepared.
  const versions = (await call('GET', `/v1/apps/${app.id}/appStoreVersions?filter[platform]=IOS&limit=10`)).data as
    { id: string; attributes: { versionString: string; appStoreState: string; appVersionState?: string } }[];
  const version = versions.find((v) => EDITABLE.includes(v.attributes.appStoreState));

  if (!info || !version) {
    out('No editable version: the name, subtitle and keywords can only change on a version that is not yet in review. Create the next version in App Store Connect, then run this again.\n');
    out(`Versions: ${versions.map((v) => `${v.attributes.versionString} (${v.attributes.appStoreState})`).join(', ') || 'none'}\n`);
    return;
  }
  out(`Version ${version.attributes.versionString} (${version.attributes.appStoreState}).\n`);

  const infoLocs = (await call('GET', `/v1/appInfos/${info.id}/appInfoLocalizations?limit=50`)).data as
    { id: string; attributes: { locale: string; name?: string; subtitle?: string } }[];
  const versionLocs = (await call('GET', `/v1/appStoreVersions/${version.id}/appStoreVersionLocalizations?limit=50`)).data as
    { id: string; attributes: { locale: string; keywords?: string } }[];

  let changes = 0;
  const missing: string[] = [];
  for (const [lang, loc] of Object.entries(LOCALES)) {
    const l = listings[lang];
    for (const locale of loc.ios) {
      const il = infoLocs.find((x) => x.attributes.locale === locale);
      const vl = versionLocs.find((x) => x.attributes.locale === locale);
      if (!il || !vl) {
        // Adding a language also needs its description and screenshots: done in App Store Connect.
        missing.push(locale);
        continue;
      }
      out(`### ${locale}\n\n| Field | In the store | Change to |\n| --- | --- | --- |`);
      const infoChanged = [compare('Name', il.attributes.name, l.ios.name), compare('Subtitle', il.attributes.subtitle, l.ios.subtitle)].some(Boolean);
      const kwChanged = compare('Keywords', vl.attributes.keywords, l.ios.keywords);
      out();
      if (infoChanged) {
        changes++;
        if (APPLY) await call('PATCH', `/v1/appInfoLocalizations/${il.id}`, {
          data: { type: 'appInfoLocalizations', id: il.id, attributes: { name: l.ios.name, subtitle: l.ios.subtitle } },
        });
      }
      if (kwChanged) {
        changes++;
        if (APPLY) await call('PATCH', `/v1/appStoreVersionLocalizations/${vl.id}`, {
          data: { type: 'appStoreVersionLocalizations', id: vl.id, attributes: { keywords: l.ios.keywords } },
        });
      }
    }
  }
  if (missing.length) out(`Not in App Store Connect yet (add the language there first): ${missing.join(', ')}\n`);
  if (APPLY && changes) out(`**Saved in App Store Connect.** They go live with version ${version.attributes.versionString} once Apple approves it.\n`);
  else out(changes ? 'Run with apply to save these.\n' : 'Nothing to change.\n');
}

// ---------- main ----------

out(APPLY ? '# Store texts: sending\n' : '# Store texts: preview (nothing is sent)\n');
let failed = false;
for (const [name, run] of [['play', play], ['ios', ios]] as const) {
  if (ONLY && ONLY !== name) continue;
  try {
    await run();
  } catch (e) {
    failed = true;
    out(`**Error:** ${(e as Error).message}\n`);
  }
}
flush();
if (failed) process.exit(1);
