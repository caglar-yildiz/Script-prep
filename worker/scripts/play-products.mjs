// Lists and creates the app's Google Play subscriptions through the Play Developer API, so a new
// tier does not need clicking through the Play Console. Run on CI (.github/workflows/play-products.yml)
// with the GCP_SERVICE_ACCOUNT_JSON secret, or locally with the key's path in PLAY_KEY_FILE.
//
//   node scripts/play-products.mjs list    -> every subscription, its base plans, state and price in Türkiye
//   node scripts/play-products.mjs plan    -> what "apply" would create (nothing is changed)
//   node scripts/play-products.mjs apply   -> creates the missing subscriptions in play-products.json
//                                             and activates their base plans
//
// A new subscription copies the regions, tax settings and listing languages of the template
// subscription ("template" in play-products.json). Its price is set in the given currency for the
// country of that currency (TRY: Türkiye); Play converts it for the other countries, as the Play
// Console does. Existing subscriptions are never changed.
//
// The service account needs, in the Play Console (Users and permissions, app permissions), "Manage
// store presence" to create products; "View app information" is enough for list and plan.
import { createSign } from "node:crypto";
import { readFileSync } from "node:fs";

const mode = process.argv[2] ?? "list";
if (!["list", "plan", "apply"].includes(mode)) {
  console.error("Usage: node scripts/play-products.mjs list|plan|apply");
  process.exit(2);
}
const config = JSON.parse(readFileSync(new URL("./play-products.json", import.meta.url), "utf8"));
const keyJson = process.env.PLAY_KEY_FILE ? readFileSync(process.env.PLAY_KEY_FILE, "utf8") : process.env.GCP_SERVICE_ACCOUNT_JSON;
if (!keyJson) {
  console.error("Set GCP_SERVICE_ACCOUNT_JSON or PLAY_KEY_FILE");
  process.exit(2);
}
const account = JSON.parse(keyJson);
const API = `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${config.packageName}`;
/** Countries whose price is set as given rather than converted, by currency. */
const HOME_REGION = { TRY: "TR", USD: "US", EUR: "DE" };

const b64 = (v) => Buffer.from(v).toString("base64").replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");

async function accessToken() {
  const now = Math.floor(Date.now() / 1000);
  const head = b64(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claims = b64(JSON.stringify({ iss: account.client_email, scope: "https://www.googleapis.com/auth/androidpublisher",
    aud: "https://oauth2.googleapis.com/token", iat: now, exp: now + 3600 }));
  const signer = createSign("RSA-SHA256");
  signer.update(`${head}.${claims}`);
  const response = await fetch("https://oauth2.googleapis.com/token", { method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: `grant_type=${encodeURIComponent("urn:ietf:params:oauth:grant-type:jwt-bearer")}&assertion=${head}.${claims}.${b64(signer.sign(account.private_key))}` });
  if (!response.ok) {
    throw new Error(`Google refused the service account (${response.status})`);
  }
  return (await response.json()).access_token;
}

const token = await accessToken();

async function call(method, path, body) {
  const response = await fetch(API + path, { method,
    headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
    body: body === undefined ? undefined : JSON.stringify(body) });
  const text = await response.text();
  if (!response.ok) {
    throw new Error(`${method} ${path}: ${response.status} ${text.replace(/\s+/g, " ").slice(0, 600)}`);
  }
  return text ? JSON.parse(text) : {};
}

/** "299.99" in TRY -> Money { currencyCode, units: "299", nanos: 990000000 }. */
function money(price) {
  const [units, fraction = ""] = price.amount.split(".");
  return { currencyCode: price.currencyCode, units, nanos: Number((fraction + "000000000").slice(0, 9)) };
}

const show = (m) => (m ? `${m.units}.${String(Math.round((m.nanos ?? 0) / 1e7)).padStart(2, "0")} ${m.currencyCode}` : "-");

async function listAll() {
  const found = [];
  let pageToken = "";
  do {
    const page = await call("GET", `/subscriptions?pageSize=100${pageToken ? `&pageToken=${pageToken}` : ""}`);
    found.push(...(page.subscriptions ?? []));
    pageToken = page.nextPageToken ?? "";
  } while (pageToken);
  return found;
}

/** A new subscription like the template: its regions and tax settings, this one's listings and prices. */
async function newSubscription(wanted, template) {
  const templatePlan = template.basePlans?.[0] ?? {};
  const regions = (templatePlan.regionalConfigs ?? []).map((r) => r.regionCode);
  const languages = new Set([...(template.listings ?? []).map((l) => l.languageCode), ...Object.keys(wanted.listings)]);
  const fallback = wanted.listings["en-US"];
  const listings = [...languages].map((languageCode) => ({ languageCode, ...(wanted.listings[languageCode] ?? fallback) }));
  const basePlans = [];
  for (const [index, plan] of wanted.basePlans.entries()) {
    const home = HOME_REGION[plan.price.currencyCode];
    const converted = await call("POST", "/pricing:convertRegionPrices", { price: money(plan.price) });
    const prices = converted.convertedRegionPrices ?? {};
    const regionalConfigs = regions.filter((code) => code === home || prices[code]).map((regionCode) => ({
      regionCode, newSubscriberAvailability: true, price: regionCode === home ? money(plan.price) : prices[regionCode].price,
    }));
    basePlans.push({
      basePlanId: plan.basePlanId,
      autoRenewingBasePlanType: {
        billingPeriodDuration: plan.period,
        // Older Billing Library versions see one base plan per subscription: the first.
        legacyCompatible: index === 0,
        resubscribeState: "RESUBSCRIBE_STATE_ACTIVE",
        prorationMode: "SUBSCRIPTION_PRORATION_MODE_CHARGE_ON_NEXT_BILLING_DATE",
      },
      regionalConfigs,
      ...(templatePlan.otherRegionsConfig && converted.convertedOtherRegionsPrice ? { otherRegionsConfig: {
        usdPrice: converted.convertedOtherRegionsPrice.usdPrice, eurPrice: converted.convertedOtherRegionsPrice.eurPrice,
        newSubscriberAvailability: true } } : {}),
    });
  }
  return { subscription: { packageName: config.packageName, productId: wanted.productId, listings, basePlans,
    ...(template.taxAndComplianceSettings ? { taxAndComplianceSettings: template.taxAndComplianceSettings } : {}) },
  regionsVersion: (await call("POST", "/pricing:convertRegionPrices", { price: money(wanted.basePlans[0].price) }))
    .regionVersion?.version ?? "2022/02" };
}

const existing = await listAll();
for (const sub of existing) {
  console.log(sub.productId);
  for (const plan of sub.basePlans ?? []) {
    const tr = (plan.regionalConfigs ?? []).find((r) => r.regionCode === "TR");
    console.log(`  ${plan.basePlanId}: ${plan.state}, ${plan.autoRenewingBasePlanType?.billingPeriodDuration ?? ""}, `
      + `${(plan.regionalConfigs ?? []).length} countries, Türkiye ${show(tr?.price)}`);
  }
}
if (mode === "list") {
  process.exit(0);
}

const template = existing.find((s) => s.productId === config.template);
if (!template) {
  throw new Error(`The template subscription ${config.template} was not found`);
}
for (const wanted of config.subscriptions) {
  if (existing.some((s) => s.productId === wanted.productId)) {
    console.log(`${wanted.productId} already exists; left as it is`);
    continue;
  }
  const { subscription, regionsVersion } = await newSubscription(wanted, template);
  console.log(`${mode === "apply" ? "Creating" : "Would create"} ${wanted.productId} (${subscription.listings.length} listings):`);
  for (const plan of subscription.basePlans) {
    const tr = plan.regionalConfigs.find((r) => r.regionCode === "TR");
    console.log(`  ${plan.basePlanId}: ${plan.autoRenewingBasePlanType.billingPeriodDuration}, ${plan.regionalConfigs.length} countries, `
      + `Türkiye ${show(tr?.price)}, legacy ${plan.autoRenewingBasePlanType.legacyCompatible}`);
  }
  if (mode !== "apply") {
    continue;
  }
  await call("POST", `/subscriptions?productId=${encodeURIComponent(wanted.productId)}`
    + `&regionsVersion.version=${encodeURIComponent(regionsVersion)}`, subscription);
  for (const plan of subscription.basePlans) {
    await call("POST", `/subscriptions/${wanted.productId}/basePlans/${plan.basePlanId}:activate`, {});
    console.log(`  ${plan.basePlanId} activated`);
  }
}
