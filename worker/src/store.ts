/**
 * Checks purchases with the stores, so studio voices go to paying users only.
 * - Google Play: the Play Developer API with the service account (it needs access to the app in
 *   the Play Console): purchases.subscriptionsv2 for Premium and Premium Plus, purchases.products
 *   for the one-time extra play.
 * - App Store: the App Store Server API with an In-App Purchase key (ES256 JWT): the subscription
 *   statuses for Premium and Premium Plus, a transaction for the extra play.
 */
import { Tier, TIER_RANK } from "./allowance";
import { accessToken, PLAY_SCOPE, ServiceAccount } from "./vertex";

export type Fetcher = (input: string, init?: RequestInit) => Promise<Response>;

/** A store's answer about one purchase. */
export interface Checked {
  /**
   * A stable id of the purchase: the same across renewals of a subscription (Play's order id
   * without its "..N" renewal suffix, Apple's original transaction id), so a purchase is bound to
   * one user and an extra play is counted once.
   */
  id: string;
  product: string;
  /** For a subscription: its tier while it runs; "none" for a one-time product or once it ended. */
  tier: Tier;
  /** For a subscription: when it ends (ms); 0 when it is not active. */
  until: number;
  /** For a one-time product: whether it is paid and not refunded. */
  paid: boolean;
  /** Bought by a license tester (Play) or in the sandbox (TestFlight, App Store sandbox). */
  test: boolean;
}

/** A purchase the store refused or does not know (a definite answer, unlike a network error). */
export class StoreRefusal extends Error {}

/** Google Play subscriptions, each with "monthly" and "yearly" base plans. */
export const PLAY_TIERS: Record<string, Tier> = { memo_premium: "premium", memo_premium_plus: "plus" };
/** App Store subscriptions, all in one subscription group (Plus ranked above Premium). */
export const APPLE_TIERS: Record<string, Tier> = {
  memo_premium_monthly: "premium", memo_premium_yearly: "premium",
  memo_premium_plus_monthly: "plus", memo_premium_plus_yearly: "plus",
};
/** The consumable extra play; its id is kept from when it was called an extra script. */
export const EXTRA_PLAY = "memo_extra_script";

const PLAY = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications/";

async function playGet(account: ServiceAccount, url: string, fetcher: Fetcher): Promise<Response> {
  const response = await fetcher(url,
    { headers: { Authorization: `Bearer ${await accessToken(account, fetcher, undefined, PLAY_SCOPE)}` } });
  if (response.ok) {
    return response;
  }
  // 400/404/410: the token is unknown, for another app or long expired.
  if ([400, 404, 410].includes(response.status)) {
    throw new StoreRefusal(`Google Play does not know the purchase (${response.status})`);
  }
  throw new Error(`Google Play could not be asked about the purchase (${response.status})`);
}

/** The order id shared by every renewal: "GPA.1234-5678-9012-34567..3" -> "GPA.1234-5678-9012-34567". */
export function baseOrderId(orderId: string): string {
  return orderId.replace(/\.\.\d+$/, "");
}

/** States in which a subscription still gives access; a canceled one runs until it expires. */
const PLAY_ACTIVE = ["SUBSCRIPTION_STATE_ACTIVE", "SUBSCRIPTION_STATE_IN_GRACE_PERIOD", "SUBSCRIPTION_STATE_CANCELED"];

export async function checkPlaySubscription(account: ServiceAccount, packageName: string, token: string,
  fetcher: Fetcher = fetch, now = Date.now()): Promise<Checked> {
  const response = await playGet(account,
    `${PLAY}${packageName}/purchases/subscriptionsv2/tokens/${encodeURIComponent(token)}`, fetcher);
  const answer = (await response.json()) as {
    subscriptionState?: string; latestOrderId?: string; testPurchase?: unknown;
    lineItems?: { productId?: string; expiryTime?: string }[];
  };
  let best: { product: string; tier: Tier; until: number } = { product: "", tier: "none", until: 0 };
  for (const item of answer.lineItems ?? []) {
    const tier = PLAY_TIERS[item.productId ?? ""];
    const until = item.expiryTime ? Date.parse(item.expiryTime) : 0;
    if (tier && (TIER_RANK[tier] > TIER_RANK[best.tier] || (tier === best.tier && until > best.until))) {
      best = { product: item.productId!, tier, until };
    }
  }
  const active = PLAY_ACTIVE.includes(answer.subscriptionState ?? "") && best.until > now;
  return {
    id: answer.latestOrderId ? baseOrderId(answer.latestOrderId) : `token:${token.slice(0, 80)}`,
    product: best.product, tier: active ? best.tier : "none", until: active ? best.until : 0, paid: active,
    test: answer.testPurchase !== undefined,
  };
}

export async function checkPlayProduct(account: ServiceAccount, packageName: string, product: string, token: string,
  fetcher: Fetcher = fetch): Promise<Checked> {
  const response = await playGet(account,
    `${PLAY}${packageName}/purchases/products/${encodeURIComponent(product)}/tokens/${encodeURIComponent(token)}`, fetcher);
  const answer = (await response.json()) as { purchaseState?: number; orderId?: string; purchaseType?: number };
  return {
    id: answer.orderId ?? `token:${token.slice(0, 80)}`, product, tier: "none", until: 0,
    // purchaseState 0 is purchased (1 canceled or refunded, 2 pending); purchaseType 0 is a test.
    paid: answer.purchaseState === 0, test: answer.purchaseType === 0,
  };
}

export interface AppleKey {
  keyId: string;
  issuerId: string;
  privateKey: string;
  bundleId: string;
}

function base64Url(bytes: Uint8Array | string): string {
  const data = typeof bytes === "string" ? new TextEncoder().encode(bytes) : bytes;
  let binary = "";
  data.forEach((b) => (binary += String.fromCharCode(b)));
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

/** The App Store Server API's bearer token: an ES256 JWT for five minutes. */
export async function appleToken(key: AppleKey, nowSeconds = Math.floor(Date.now() / 1000)): Promise<string> {
  const der = Uint8Array.from(atob(key.privateKey.replace(/-----[^-]+-----/g, "").replace(/\s+/g, "")),
    (c) => c.charCodeAt(0));
  const signer = await crypto.subtle.importKey("pkcs8", der, { name: "ECDSA", namedCurve: "P-256" }, false, ["sign"]);
  const head = base64Url(JSON.stringify({ alg: "ES256", kid: key.keyId, typ: "JWT" }));
  const claims = base64Url(JSON.stringify({ iss: key.issuerId, iat: nowSeconds, exp: nowSeconds + 300,
    aud: "appstoreconnect-v1", bid: key.bundleId }));
  const signature = await crypto.subtle.sign({ name: "ECDSA", hash: "SHA-256" }, signer,
    new TextEncoder().encode(`${head}.${claims}`));
  return `${head}.${claims}.${base64Url(new Uint8Array(signature))}`;
}

/** The middle of a JWS, read as JSON. The answer comes straight from Apple over TLS. */
export function jwsPayload(jws: string): Record<string, unknown> {
  const part = jws.split(".")[1] ?? "";
  const text = atob(part.replace(/-/g, "+").replace(/_/g, "/"));
  return JSON.parse(new TextDecoder().decode(Uint8Array.from(text, (c) => c.charCodeAt(0))));
}

const APPLE_PRODUCTION = "api.storekit.itunes.apple.com";
const APPLE_SANDBOX = "api.storekit-sandbox.itunes.apple.com";

/**
 * Asks production, then (when sandbox purchases count) the sandbox, which holds purchases made in
 * TestFlight and by sandbox testers. Returns the answer and whether it came from the sandbox.
 */
async function appleGet(key: AppleKey, path: string, sandbox: boolean, fetcher: Fetcher)
  : Promise<{ body: unknown; test: boolean }> {
  const token = await appleToken(key);
  for (const host of sandbox ? [APPLE_PRODUCTION, APPLE_SANDBOX] : [APPLE_PRODUCTION]) {
    const response = await fetcher(`https://${host}${path}`, { headers: { Authorization: `Bearer ${token}` } });
    if (response.ok) {
      return { body: await response.json(), test: host === APPLE_SANDBOX };
    }
    if (response.status === 404 || response.status === 400) {
      continue;
    }
    throw new Error(`The App Store could not be asked about the purchase (${response.status})`);
  }
  throw new StoreRefusal("The App Store does not know the purchase");
}

/** Subscription statuses that give access: 1 active, 4 in the billing grace period. */
const APPLE_ACTIVE = [1, 4];

/**
 * Premium or Premium Plus from any transaction id of the subscription: the App Store answers with
 * the subscription group's latest state, so renewals and upgrades within the group are seen.
 */
export async function checkAppleSubscription(key: AppleKey, transactionId: string, sandbox: boolean,
  fetcher: Fetcher = fetch, now = Date.now()): Promise<Checked> {
  const { body, test } = await appleGet(key, `/inApps/v1/subscriptions/${encodeURIComponent(transactionId)}`,
    sandbox, fetcher);
  const answer = body as {
    bundleId?: string;
    data?: { lastTransactions?: { originalTransactionId?: string; status?: number; signedTransactionInfo?: string;
      signedRenewalInfo?: string }[] }[];
  };
  if (answer.bundleId !== key.bundleId) {
    throw new StoreRefusal("The purchase is for another app");
  }
  let best: Checked = { id: transactionId, product: "", tier: "none", until: 0, paid: false, test };
  for (const group of answer.data ?? []) {
    for (const last of group.lastTransactions ?? []) {
      const info = jwsPayload(last.signedTransactionInfo ?? "");
      const tier = APPLE_TIERS[String(info.productId ?? "")];
      if (!tier || info.bundleId !== key.bundleId || !APPLE_ACTIVE.includes(last.status ?? 0)
        || typeof info.revocationDate === "number") {
        continue;
      }
      let until = typeof info.expiresDate === "number" ? info.expiresDate : 0;
      if (last.status === 4 && last.signedRenewalInfo) {
        const grace = jwsPayload(last.signedRenewalInfo).gracePeriodExpiresDate;
        until = typeof grace === "number" ? Math.max(until, grace) : until;
      }
      if (until > now && (TIER_RANK[tier] > TIER_RANK[best.tier] || (tier === best.tier && until > best.until))) {
        best = { id: String(last.originalTransactionId ?? info.originalTransactionId ?? transactionId),
          product: String(info.productId), tier, until, paid: true, test };
      }
    }
  }
  return best;
}

/** One transaction, for the consumable extra play. */
export async function checkAppleTransaction(key: AppleKey, transactionId: string, sandbox: boolean,
  fetcher: Fetcher = fetch): Promise<Checked> {
  const { body, test } = await appleGet(key, `/inApps/v1/transactions/${encodeURIComponent(transactionId)}`,
    sandbox, fetcher);
  const info = jwsPayload((body as { signedTransactionInfo?: string }).signedTransactionInfo ?? "");
  if (info.bundleId !== key.bundleId) {
    throw new StoreRefusal("The purchase is for another app");
  }
  return {
    id: String(info.transactionId ?? transactionId), product: String(info.productId ?? ""), tier: "none", until: 0,
    paid: typeof info.revocationDate !== "number", test,
  };
}

/** The better of two subscriptions: the higher tier, then the later end. */
export function better(a: Checked | null, b: Checked): Checked {
  if (!a || TIER_RANK[b.tier] > TIER_RANK[a.tier] || (b.tier === a.tier && b.until > a.until)) {
    return b;
  }
  return a;
}
