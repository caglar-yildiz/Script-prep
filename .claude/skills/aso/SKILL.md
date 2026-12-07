---
name: aso
description: App Store and Google Play search optimisation (ASO) for Memo Everything. Use when the user asks to check or improve the store listing, measure keywords, see where the app ranks, compare with competitors, find new search terms, or send store texts to Google Play or App Store Connect. Triggers include "ASO", "mağaza metni", "anahtar kelime", "sıralama", "store listing", "keywords", "rank".
---

# ASO for Memo Everything

Everything here runs from the repository root with Node 22 (no install needed). The tools are in
`marketing/aso/`; read `marketing/aso/README.md` for what each column means.

## Files

- `marketing/aso/listings.json`: per language (`en tr es de fr pt it`), the texts store search reads
  (iOS `name`, `subtitle`, `keywords`; Play `title`, `short`) and `targets`, the searches we want to
  be found for. This is the source of truth that is sent to the stores.
- `docs/play-store.md` §7: the same Play texts plus the full description of each language (the first
  code block under `### <Language> (<locale>)`). The full description is sent from here.
- `docs/app-store.md` §8: the same iOS texts. Keep all three in step when you change a text.
- `marketing/aso/history.csv`: every measurement, by date. Commit it after measuring.

## Commands

```sh
node marketing/aso/aso.ts check [lang ...]                         # rules check, no network
node marketing/aso/aso.ts audit [lang ...] [--store=ios|android]   # check + measure every target
node marketing/aso/aso.ts keywords <ios|android> <country> "kw" ... # measure given keywords
node marketing/aso/aso.ts suggest <ios|android> <country> "seed" [--deep]  # store autocomplete
```

`check` and `audit` take `--listings=<file>` to try a draft without touching `listings.json`.
Countries: en→us, tr→tr, es→es, de→de, fr→fr, pt→br, it→it. A full `audit` of one language takes
2–4 minutes; run it in the background for several languages.

**Never run two measurements at the same time**: the App Store answers 429 and the run fails. Run
languages one after another in a single command.

## Workflows

### "How are we doing?" (rank check)
1. `node marketing/aso/aso.ts audit` (all languages, background, sequential).
2. Compare with earlier rows in `history.csv` (column `our_rank`, by keyword). Report: where we rank
   now, what moved since the last measurement, keywords where we are not in the results at all.
3. Commit `history.csv`.

### "Improve the listing" (new texts)
1. Measure: `audit` for the language, and `suggest` with the language's main seed words to find
   terms not yet in `targets`; measure promising ones with `keywords`.
2. Choose: prefer high popularity with low-to-medium difficulty and a weak spot in the top 10.
   Skip terms with difficulty above ~70 (big apps). Popularity is relative: compare within the
   language, never across languages or with paid tools' numbers. Terms at 5 are not searched.
   Watch for false friends (e.g. Portuguese "decorar" is mostly searched as "decorate").
3. Draft into a copy of `listings.json` and run `check --listings=<draft>` until there is no `✗`.
   App Store rules: name and subtitle ≤ 30, keywords ≤ 100, no spaces after commas, never repeat a
   word of the name or subtitle in keywords (Apple counts each word once), description is not
   indexed. Play rules: title ≤ 30, short ≤ 80, full ≤ 4000; exact phrases help.
4. Show the user a table of old vs new texts with the measured reasons. Change the files only after
   they agree, then update `listings.json`, `docs/app-store.md`, `docs/play-store.md` (including the
   length table in §7) together.

### "Send it to the stores"
The `Store listing` workflow (`.github/workflows/store-listing.yml`) sends `main`'s texts. Only
`main` can be dispatched, so the text changes must be merged first.

```sh
# Preview (sends nothing): what is in the store now vs what would change
gh api -X POST repos/caglar-yildiz/Script-prep/actions/workflows/store-listing.yml/dispatches \
  -f ref=main -F 'inputs[apply]=false' -f 'inputs[store]=both'
# Send, only after the user has seen the preview and said to send
gh api -X POST repos/caglar-yildiz/Script-prep/actions/workflows/store-listing.yml/dispatches \
  -f ref=main -F 'inputs[apply]=true' -f 'inputs[store]=play'   # or ios, both
```

Read the result from the run's job log (`# Store texts` to `Post job`). Always preview first and get
the user's explicit go-ahead before `apply=true`: it changes the public store page. After sending,
preview again; every field should read `(same)`.

- Play: listings go live after Google's review (usually hours).
- App Store: name, subtitle and keywords can only change on a version that is not in review
  (Prepare for Submission). If the preview says "No editable version", tell the user to create the
  next version in App Store Connect; the texts then go live with that version.
- The workflow cannot upload builds or screenshots; the Play service account may only edit the
  store listing.

## Sonar ASO

If the Sonar ASO connector is available, use `sonar_keyword_metrics` to confirm a few key terms
with Apple's real popularity (free tier: 5 keywords a day). Do the bulk measuring with the tools
above.

## Reporting

Answer in the user's language (usually Turkish). Lead with what to do, then the evidence table.
Say plainly which numbers are estimates (popularity) and where data is thin (e.g. the Italian App
Store returned almost no suggestions in December 2026).
