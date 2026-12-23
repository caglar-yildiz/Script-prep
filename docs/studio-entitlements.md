# Studio voices: who gets them, and what you set up

Studio voices (director's notes and acted voices) go to paying users only. The Worker in `worker/` checks every purchase with Google Play or the App Store itself, so a modified app cannot get them for free. The bundled sample scene makes no requests and needs no purchase.

## The rules

| What they bought | Plays (scripts) a month |
|---|---|
| Premium (monthly or yearly) | 2 (`PREMIUM_PLAYS`) |
| Premium Plus (monthly or yearly) | 5 (`PLUS_PLAYS`) |
| Each extra play (one-time) | +1 for the month it is counted in; unused ones end with the month |

- A month is a calendar month in UTC. A play opened this month stays open until the month ends.
- An extra play needs an active Premium or Premium Plus, like the monthly plays. The apps offer it only when the month's plays are used.
- Cost guards that real rehearsals do not reach: one play may have at most `PLAY_LINE_CAP` (4,000) lines directed, and as many voiced, a month. All plays together may have at most `MONTHLY_DIRECTED_LINES` (7,500) and `MONTHLY_SPOKEN_LINES` (5,000) a month; these are sized for 5 plays and grow in step when extra plays take a user past 5.
- One purchase serves one user. A subscription is bound to the first app install that sends it. A reinstall or new phone takes it over (with the month's plays already used), at most 3 times a month. Each extra play is counted once, for one user.
- Plays opened for good with the earlier "extra script" stay open; extra scripts bought then and not yet used count as this month's extra plays.

All numbers are in `worker/wrangler.toml` `[vars]`. Change them there and push to `main`; the *Studio voice worker* workflow deploys the Worker.

## What the apps see

| Answer | Meaning | What the apps do |
|---|---|---|
| 402 `premium_required` | No active Premium or Premium Plus | Paywall |
| 402 `extra_script_needed` | The month's plays are used | Offer an extra play |
| 429 `play_line_limit` | This play reached its monthly line cap | "This month's studio voice limit is reached" |
| 429 `monthly_limit` | All plays reached the monthly total | Same message |
| 409 `purchase_in_use` (from `/v1/entitlement`) | The subscription moved to other installs too often this month | Studio voices stay refused; it frees up next month |
| 503 `store_unavailable` (from `/v1/entitlement`) | The store key is not set in the Worker | — |

The apps send their purchase proof to `POST /v1/entitlement`: Android sends Play purchase tokens, iOS sends StoreKit 2 transaction ids. `GET /v1/usage` answers with the tier, this month's plays and the limits.

## Setup you do

### 1. Google Play

1. **Play Console → Monetize with Play → Products → Subscriptions**: create `memo_premium_plus` with base plans `monthly` and `yearly` (details in [play-store.md §4](play-store.md)). `memo_premium` and `memo_extra_script` already exist.
2. **Service account** (already done for `memo-studio`; repeat only for a new one):
   1. Google Cloud Console → project *Memo Everything* → **APIs & Services → Library** → **Google Play Android Developer API** → *Enable*.
   2. **IAM & Admin → Service Accounts** → the account → **Keys → Add key → JSON**.
   3. Play Console → **Users and permissions → Invite new users** → the account's e-mail → **App permissions** → Memo Everything → **View financial data, orders and cancellation survey responses** and **Manage orders and subscriptions** → *Invite user*. It can take up to 24 hours to work.
   4. GitHub → repository → **Settings → Secrets and variables → Actions** → secret `GCP_SERVICE_ACCOUNT_JSON` = the whole JSON file. The same account voices lines through Google Cloud, so it also needs the **Vertex AI User** role.

### 2. App Store

1. **App Store Connect → your app → Monetization → Subscriptions**: in the *Memo Premium* group add `memo_premium_plus_monthly` and `memo_premium_plus_yearly`, on a higher level than Premium (details in [app-store.md §2](app-store.md)).
2. **In-App Purchase key**: App Store Connect → **Users and Access → Integrations → In-App Purchase** → *Generate In-App Purchase Key*. Download the `.p8` (only once) and note the **Key ID** and the **Issuer ID** at the top of the page.
3. GitHub secrets: `APPSTORE_KEY_ID` (Key ID), `APPSTORE_PRIVATE_KEY` (the whole `.p8` text) and `APPSTORE_ISSUER_ID` (or the existing `ASC_ISSUER_ID`, same account).

### 3. Deploy and switch on

- Push to `main` (or run GitHub → Actions → *Studio voice worker* → *Run workflow*). The workflow uploads only the secrets that are set.
- `ENFORCE_PURCHASES = "true"` refuses studio voices without a purchase. `"false"` lets every signed-in user in as if on Premium Plus, for testing.
- `ALLOW_TEST_PURCHASES = "true"` lets Play license-tester purchases and App Store sandbox purchases (TestFlight, sandbox testers) count. TestFlight purchases are free, so set it to `"false"` once public TestFlight testers should stop getting studio voices without paying.

### 4. Check it

1. With a license-test account (Android) or TestFlight (iOS), buy Premium monthly and prepare a script: it works for 2 different scripts, the third offers an extra play.
2. Buy the extra play: the third script prepares.
3. Upgrade to Premium Plus: 5 scripts this month in all.
4. Cancel the subscription in the store: studio voices keep working until the paid period ends, then show the paywall.
