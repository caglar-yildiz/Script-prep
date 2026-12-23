/**
 * Who may prepare studio voices for which play, and how many lines. Kept apart from the Durable
 * Object so the rules can be tested on their own.
 *
 * - Premium gives PREMIUM_PLAYS plays (scripts) each calendar month (UTC), Premium Plus PLUS_PLAYS.
 * - An extra play, bought once, adds one play to the month it was counted in; unused ones end with
 *   the month. It needs an active Premium or Premium Plus, like the monthly plays.
 * - A play opened this month stays open for the rest of the month. Plays opened for good with the
 *   earlier "extra script" (before tiers existed) stay open.
 * - Each play may have at most PLAY_LINE_CAP lines directed and as many voiced each month, and all
 *   plays together at most the monthly line totals, which are sized for 5 plays and grow with plays
 *   beyond 5.
 */

export type Tier = "none" | "premium" | "plus";

/** Tiers from lowest to highest, to pick the best of several purchases. */
export const TIER_RANK: Record<Tier, number> = { none: 0, premium: 1, plus: 2 };

export interface Plays {
  premium: number;
  plus: number;
}

export interface AllowanceState {
  /** Plays opened this month. */
  month: string[];
  /** Plays opened for good with an extra script bought before tiers existed. */
  kept: string[];
  /** Extra plays counted this month. */
  extras: number;
  tier: Tier;
  /** When the tier ends, in milliseconds since 1970; 0 without one. */
  until: number;
}

export type Refusal = "premium_required" | "extra_script_needed";

export type Decision =
  | { allowed: true; state: AllowanceState; changed: boolean }
  | { allowed: false; reason: Refusal };

/** The tier that counts now: none once it has ended. */
export function activeTier(state: Pick<AllowanceState, "tier" | "until">, now: number): Tier {
  return state.until > now ? state.tier : "none";
}

/** How many plays the user may open this month. */
export function playsAllowed(state: AllowanceState, plays: Plays, now: number): number {
  const tier = activeTier(state, now);
  return tier === "none" ? 0 : plays[tier] + state.extras;
}

/** The decision for a play and the state that follows from it. */
export function decide(state: AllowanceState, script: string, plays: Plays, now: number): Decision {
  if (state.kept.includes(script) || state.month.includes(script)) {
    return { allowed: true, state, changed: false };
  }
  if (activeTier(state, now) === "none") {
    return { allowed: false, reason: "premium_required" };
  }
  if (state.month.length < playsAllowed(state, plays, now)) {
    return { allowed: true, state: { ...state, month: [...state.month, script] }, changed: true };
  }
  return { allowed: false, reason: "extra_script_needed" };
}

export type LineKind = "directed" | "spoken";

/** Lines directed and voiced for each play this month. */
export type PlayLines = Record<string, Partial<Record<LineKind, number>>>;

export interface LineLimits {
  /** Lines of each kind one play may use in a month. */
  perPlay: number;
  /** Lines of each kind all plays may use in a month, for 5 plays. */
  monthly: Record<LineKind, number>;
}

/** The month's total for a kind: sized for 5 plays, more when the user may open more. */
export function monthlyLines(limits: LineLimits, kind: LineKind, allowedPlays: number): number {
  return Math.ceil(limits.monthly[kind] * Math.max(5, allowedPlays) / 5);
}

export type LineCheck = { allowed: true } | { allowed: false; code: "play_line_limit" | "monthly_limit"; limit: number };

/** Whether `amount` more lines of a kind fit the play's cap and the month's total. */
export function checkLines(lines: PlayLines, script: string, kind: LineKind, amount: number, limits: LineLimits,
  allowedPlays: number): LineCheck {
  const forPlay = lines[script]?.[kind] ?? 0;
  if (forPlay + amount > limits.perPlay) {
    return { allowed: false, code: "play_line_limit", limit: limits.perPlay };
  }
  const total = Object.values(lines).reduce((sum, play) => sum + (play[kind] ?? 0), 0);
  const monthly = monthlyLines(limits, kind, allowedPlays);
  if (total + amount > monthly) {
    return { allowed: false, code: "monthly_limit", limit: monthly };
  }
  return { allowed: true };
}

/** The lines after `amount` more of a kind for a play. */
export function addLines(lines: PlayLines, script: string, kind: LineKind, amount: number): PlayLines {
  const play = lines[script] ?? {};
  return { ...lines, [script]: { ...play, [kind]: (play[kind] ?? 0) + amount } };
}

/** Who holds a subscription purchase, so one purchase cannot serve many users. */
export interface Claim {
  owner: string;
  /** The month of the moves counted below. */
  month: string;
  /** Times the purchase moved to another user this month. */
  moves: number;
}

/** How often a purchase may move to another user in a month (a reinstall gives a new user id). */
export const MAX_MOVES = 3;

export type ClaimResult =
  | { allowed: true; claim: Claim; previous?: string }
  | { allowed: false };

/**
 * The first user to send a subscription holds it. Another user takes it over (a reinstall, a new
 * phone) at most MAX_MOVES times a month; the previous holder then loses it.
 */
export function claimFor(claim: Claim | undefined, uid: string, month: string): ClaimResult {
  if (!claim || claim.owner === uid) {
    return { allowed: true, claim: { owner: uid, month, moves: claim?.month === month ? claim.moves : 0 } };
  }
  const moves = claim.month === month ? claim.moves : 0;
  if (moves >= MAX_MOVES) {
    return { allowed: false };
  }
  return { allowed: true, claim: { owner: uid, month, moves: moves + 1 }, previous: claim.owner };
}
