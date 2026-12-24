import { DurableObject } from "cloudflare:workers";
import { addLines, AllowanceState, checkLines, Claim, claimFor, decide, Decision, LineCheck, LineKind, LineLimits,
  PlayLines, Plays, playsAllowed, Tier } from "./allowance";

export type QuotaKind = "scanned";

export interface QuotaResult {
  allowed: boolean;
  used: number;
  limit: number;
}

/** What the stores said about a user's subscription. */
export interface Entitlement {
  tier: Tier;
  /** When it ends (ms); 0 without one. */
  until: number;
  /** The purchase's stable id (see store.ts), so it can be taken away when another user takes it over. */
  purchase: string;
}

/** A month's use that moves with a subscription to the user who takes it over. */
export interface HandedOver {
  month: string[];
  extras: number;
  lines: PlayLines;
}

/** The month a count belongs to, e.g. "2026-11"; counts start again each month (UTC). */
export function monthKey(now = new Date()): string {
  return now.toISOString().slice(0, 7);
}

/** Everyone a tier while purchases are not enforced (for testing): Premium Plus that does not end. */
const TESTING: Entitlement = { tier: "plus", until: Number.MAX_SAFE_INTEGER, purchase: "" };

/**
 * One per user: their subscription, the plays opened this month and their lines, extra plays
 * counted this month, and scanned pages read.
 */
export class Quota extends DurableObject {
  async check(kind: QuotaKind, amount: number, limit: number): Promise<QuotaResult> {
    const used = (await this.ctx.storage.get<number>(`${monthKey()}:${kind}`)) ?? 0;
    return { allowed: used + amount <= limit, used, limit };
  }

  async add(kind: QuotaKind, amount: number): Promise<number> {
    await this.forgetOldMonths();
    const key = `${monthKey()}:${kind}`;
    const used = ((await this.ctx.storage.get<number>(key)) ?? 0) + amount;
    await this.ctx.storage.put(key, used);
    return used;
  }

  /**
   * Deletes the monthly counts and play lists older than 13 months, as the privacy policy says.
   * Month keys ("2026-11:plays") sort before the lasting ones ("entitlement", "kept", ...).
   */
  private async forgetOldMonths(now = new Date()): Promise<void> {
    const end = monthKey(new Date(Date.UTC(now.getUTCFullYear(), now.getUTCMonth() - 13, 1)));
    const old = await this.ctx.storage.list({ end, limit: 128 });
    if (old.size > 0) {
      await this.ctx.storage.delete([...old.keys()]);
    }
  }

  private async storedEntitlement(): Promise<Entitlement> {
    const stored = await this.ctx.storage.get<Entitlement>("entitlement");
    if (stored) {
      return stored;
    }
    // Before tiers there was one Premium, kept as when it ends.
    const until = (await this.ctx.storage.get<number>("premiumUntil")) ?? 0;
    return { tier: until > 0 ? "premium" : "none", until, purchase: "" };
  }

  private async allowance(enforce: boolean): Promise<AllowanceState> {
    const month = monthKey();
    // Extra scripts bought before tiers existed and not yet used count as this month's extra plays.
    const credits = (await this.ctx.storage.get<number>("credits")) ?? 0;
    if (credits > 0) {
      await this.ctx.storage.put(`${month}:extras`, ((await this.ctx.storage.get<number>(`${month}:extras`)) ?? 0) + credits);
      await this.ctx.storage.delete("credits");
    }
    const entitlement = enforce ? await this.storedEntitlement() : TESTING;
    return {
      month: (await this.ctx.storage.get<string[]>(`${month}:scripts`)) ?? [],
      kept: (await this.ctx.storage.get<string[]>("kept")) ?? [],
      extras: enforce ? (await this.ctx.storage.get<number>(`${month}:extras`)) ?? 0 : 0,
      tier: entitlement.tier,
      until: entitlement.until,
    };
  }

  private async lines(): Promise<PlayLines> {
    return (await this.ctx.storage.get<PlayLines>(`${monthKey()}:plays`)) ?? {};
  }

  /** Lets a play use studio voices, by the rules of allowance.ts. */
  async openScript(script: string, plays: Plays, enforce: boolean): Promise<Decision> {
    const decision = decide(await this.allowance(enforce), script, plays, Date.now());
    if (decision.allowed && decision.changed) {
      await this.forgetOldMonths();
      await this.ctx.storage.put(`${monthKey()}:scripts`, decision.state.month);
    }
    return decision;
  }

  /** Whether `amount` more lines of a kind fit the play's cap and the month's total. */
  async checkLines(script: string, kind: LineKind, amount: number, limits: LineLimits, plays: Plays,
    enforce: boolean): Promise<LineCheck> {
    const allowed = playsAllowed(await this.allowance(enforce), plays, Date.now());
    return checkLines(await this.lines(), script, kind, amount, limits, allowed);
  }

  /** Counts lines directed or voiced for a play; returns the play's count of that kind. */
  async addLines(script: string, kind: LineKind, amount: number): Promise<number> {
    const lines = addLines(await this.lines(), script, kind, amount);
    await this.ctx.storage.put(`${monthKey()}:plays`, lines);
    return lines[script][kind] ?? 0;
  }

  /** What the stores said about the user's subscription. */
  async setEntitlement(entitlement: Entitlement): Promise<void> {
    await this.ctx.storage.put("entitlement", entitlement);
    await this.ctx.storage.delete("premiumUntil");
  }

  /** Adds an extra play to this month (its purchase was checked and claimed once before). */
  async addExtra(): Promise<number> {
    const key = `${monthKey()}:extras`;
    const extras = ((await this.ctx.storage.get<number>(key)) ?? 0) + 1;
    await this.ctx.storage.put(key, extras);
    return extras;
  }

  /**
   * Another user took over this user's subscription: it ends here, and this month's use goes
   * along, so a reinstall does not start the month's plays again.
   */
  async handOver(purchase: string): Promise<HandedOver> {
    const entitlement = await this.storedEntitlement();
    if (entitlement.purchase === purchase) {
      await this.setEntitlement({ tier: "none", until: 0, purchase: "" });
    }
    const month = monthKey();
    const handed: HandedOver = {
      month: (await this.ctx.storage.get<string[]>(`${month}:scripts`)) ?? [],
      extras: (await this.ctx.storage.get<number>(`${month}:extras`)) ?? 0,
      lines: await this.lines(),
    };
    await this.ctx.storage.delete([`${month}:scripts`, `${month}:extras`, `${month}:plays`]);
    return handed;
  }

  async takeOver(handed: HandedOver): Promise<void> {
    const month = monthKey();
    const scripts = (await this.ctx.storage.get<string[]>(`${month}:scripts`)) ?? [];
    await this.ctx.storage.put(`${month}:scripts`, [...new Set([...scripts, ...handed.month])]);
    await this.ctx.storage.put(`${month}:extras`, ((await this.ctx.storage.get<number>(`${month}:extras`)) ?? 0) + handed.extras);
    let lines = await this.lines();
    for (const [script, play] of Object.entries(handed.lines)) {
      for (const kind of ["directed", "spoken"] as const) {
        lines = play[kind] ? addLines(lines, script, kind, play[kind]!) : lines;
      }
    }
    await this.ctx.storage.put(`${month}:plays`, lines);
  }

  /** The user's tier and this month's plays, for the apps. */
  async summary(plays: Plays, enforce: boolean): Promise<{ tier: Tier; until: number; plays: number; used: number;
    extras: number }> {
    const state = await this.allowance(enforce);
    const now = Date.now();
    const tier = state.until > now ? state.tier : "none";
    return { tier, until: tier === "none" ? 0 : state.until, plays: playsAllowed(state, plays, now),
      used: state.month.length, extras: state.extras };
  }

  async usage(): Promise<{ directed: number; spoken: number; scanned: number; scripts: number }> {
    const month = monthKey();
    const lines = Object.values(await this.lines());
    return {
      directed: lines.reduce((sum, play) => sum + (play.directed ?? 0), 0),
      spoken: lines.reduce((sum, play) => sum + (play.spoken ?? 0), 0),
      scanned: (await this.ctx.storage.get<number>(`${month}:scanned`)) ?? 0,
      scripts: ((await this.ctx.storage.get<string[]>(`${month}:scripts`)) ?? []).length,
    };
  }
}

/**
 * One per purchase (named "sub:<id>" or "extra:<id>"): which user holds a subscription, and who
 * counted an extra play, so a purchase token passed around serves one user only.
 */
export class Purchase extends DurableObject {
  /** Binds a subscription to a user; see claimFor. */
  async claimSubscription(uid: string): Promise<{ allowed: boolean; previous?: string }> {
    const result = claimFor(await this.ctx.storage.get<Claim>("claim"), uid, monthKey());
    if (!result.allowed) {
      return { allowed: false };
    }
    await this.ctx.storage.put("claim", result.claim);
    return { allowed: true, previous: result.previous };
  }

  /** "new" the first time (count it), "mine" when this user counted it before, "other" otherwise. */
  async claimOnce(uid: string): Promise<"new" | "mine" | "other"> {
    const owner = await this.ctx.storage.get<string>("owner");
    if (owner) {
      return owner === uid ? "mine" : "other";
    }
    await this.ctx.storage.put("owner", uid);
    return "new";
  }
}
