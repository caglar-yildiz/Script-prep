/**
 * Memo Everything studio voices. The apps send a scene or a line with the user's Firebase ID
 * token; this Worker checks the user and their monthly allowance, asks Gemini and answers.
 *
 *   POST /v1/analyze the whole play     -> the director's reading: story, characters, relationships, scenes
 *   POST /v1/cast    a scene        -> the characters' likely genders, before the cast is chosen
 *   POST /v1/direct  a scene        -> performance notes per line and the characters' likely genders
 *   POST /v1/revise  one line and how the actor wants it -> that line's new direction
 *   POST /v1/speak   one noted line -> Gemini's answer: candidates with base64 WAV (Google Cloud) or
 *                                      PCM (older voices), or an interaction whose steps hold WAV
 *   POST /v1/tidy    text read from scanned pages -> which pages are the play, and their script rows
 *   POST /v1/tidy/cast the names that start speeches -> which are characters, the same one, or none
 *   POST /v1/entitlement what the stores gave the apps -> the user's tier and this month's plays
 *   GET  /v1/usage                  -> this month's counts and limits
 *
 * Studio voices (analyze, direct, revise, speak) need Premium (2 plays a month) or Premium Plus
 * (5), plus any extra plays bought this month; see allowance.ts. The bundled sample scene makes no
 * requests, so it needs nothing.
 */
import { ANALYSIS_SCHEMA, analyzePrompt, MAX_PLAY_CHARS, normalizeAnalysis, parseAnalyzeRequest } from "./analysis";
import { AuthError, verifyIdToken } from "./auth";
import { CAST_SCHEMA, castPrompt, DIRECTION_SCHEMA, directorPrompt, normalizeCast, normalizeDirections, parseDirectRequest, RequestError, scriptOf } from "./director";
import { answerText, audioAnswer, DIRECTOR_MODELS, TIDY_MODELS, VERTEX_TIDY_MODELS, generate, interact, LEGACY_VOICE_MODELS, UpstreamError, VERTEX_VOICE_MODELS,
  vertexGenerate, VOICE_MODELS } from "./gemini";
import { LEGAL_PAGES, LegalPage, legalPage, pageLanguage } from "./legal";
import { Entitlement, Purchase, Quota } from "./quota";
import { parseReviseRequest, revisedDirection, revisePrompt } from "./revise";
import { legacyPrompt, parseSpeakRequest, SpeakRequest, VoiceInput, voiceInput } from "./speak";
import { CAST_CHECK_PROMPT, CAST_CHECK_SCHEMA, castCheckDocument, CLAUDE_CAST_CHECK_SCHEMA, CLAUDE_TIDY_SCHEMA, normalizeCastCheck, normalizeTidy,
  parseCastCheckRequest, parseTidyRequest, TIDY_PROMPT, TIDY_SCHEMA, tidyDocument } from "./tidy";
import { claudeJson, isClaudeModel, type JsonAnswer, tidyModelFor } from "./claude";
import { accessToken, parseServiceAccount } from "./vertex";
import { AppleKey, better, Checked, checkAppleSubscription, checkAppleTransaction, checkPlayProduct,
  checkPlaySubscription, EXTRA_PLAY, StoreRefusal } from "./store";
import { LineKind, LineLimits, monthlyLines, Plays } from "./allowance";

export { Purchase, Quota };

export interface Env {
  GEMINI_API_KEY: string;
  /** A Google Cloud service account's JSON key (role Vertex AI User); optional. */
  GCP_SERVICE_ACCOUNT_JSON?: string;
  FIREBASE_PROJECT_ID: string;
  /** Lines directed, and lines voiced, in a month for all plays together, sized for 5 plays. */
  MONTHLY_DIRECTED_LINES: string;
  MONTHLY_SPOKEN_LINES: string;
  MONTHLY_SCANNED_PAGES: string;
  /** Plays (scripts) a month with Premium and with Premium Plus. */
  PREMIUM_PLAYS: string;
  PLUS_PLAYS: string;
  /** Lines one play may have directed, and voiced, in a month. */
  PLAY_LINE_CAP: string;
  /** "true" once the store products exist: only paying users get studio voices. */
  ENFORCE_PURCHASES?: string;
  /** "true": purchases by Play license testers and in the App Store sandbox (TestFlight) count. */
  ALLOW_TEST_PURCHASES?: string;
  ANDROID_PACKAGE?: string;
  IOS_BUNDLE?: string;
  /** App Store Connect In-App Purchase key, for the App Store Server API. */
  APPSTORE_KEY_ID?: string;
  APPSTORE_ISSUER_ID?: string;
  APPSTORE_PRIVATE_KEY?: string;
  QUOTA: DurableObjectNamespace<Quota>;
  /** Who holds each purchase, so one purchase serves one user. */
  PURCHASES: DurableObjectNamespace<Purchase>;
  /** The support address shown on the privacy, terms and support pages. */
  SUPPORT_EMAIL?: string;
  /** Anthropic API key; with it, TIDY_MODEL can name a Claude model. Optional. */
  ANTHROPIC_API_KEY?: string;
  /** "gemini" (the default) or a Claude model such as "claude-haiku-5-5": who tidies scanned pages. */
  TIDY_MODEL?: string;
  /** Comma-separated user ids that may name the tidying model per request, to compare models. */
  TIDY_TESTERS?: string;
}

const MAX_BODY_BYTES = 256 * 1024;

function json(body: unknown, status = 200, headers: Record<string, string> = {}): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json; charset=utf-8", ...headers },
  });
}

function problem(status: number, code: string, message: string, retryAfter?: number): Response {
  return json({ error: { code, message } }, status, retryAfter ? { "Retry-After": String(retryAfter) } : {});
}

async function readBody(request: Request): Promise<unknown> {
  const length = Number(request.headers.get("content-length") ?? "0");
  if (length > MAX_BODY_BYTES) {
    throw new RequestError("Request is too large");
  }
  const text = await request.text();
  if (text.length > MAX_BODY_BYTES) {
    throw new RequestError("Request is too large");
  }
  try {
    return JSON.parse(text);
  } catch {
    throw new RequestError("Body is not JSON");
  }
}

function scannedLimit(env: Env): number {
  return Number(env.MONTHLY_SCANNED_PAGES) || 0;
}

function plays(env: Env): Plays {
  return { premium: Number(env.PREMIUM_PLAYS) || 0, plus: Number(env.PLUS_PLAYS) || 0 };
}

function lineLimits(env: Env): LineLimits {
  return { perPlay: Number(env.PLAY_LINE_CAP) || 0,
    monthly: { directed: Number(env.MONTHLY_DIRECTED_LINES) || 0, spoken: Number(env.MONTHLY_SPOKEN_LINES) || 0 } };
}

function enforced(env: Env): boolean {
  return env.ENFORCE_PURCHASES === "true";
}

/**
 * Refuses a play the user may not prepare: without Premium or Premium Plus (402 premium_required),
 * or beyond the month's plays (402 extra_script_needed: an extra play can be bought). The apps turn
 * both into their paywall. Returns the play's id when it may go on.
 */
async function openScript(body: unknown, env: Env, quota: DurableObjectStub<Quota>)
  : Promise<{ script: string; refused?: undefined } | { refused: Response }> {
  const script = scriptOf(body);
  const decision = await quota.openScript(script, plays(env), enforced(env));
  if (decision.allowed) {
    return { script };
  }
  return { refused: decision.reason === "premium_required"
    ? problem(402, "premium_required", "Studio voices come with Premium or Premium Plus")
    : problem(402, "extra_script_needed", "This month's plays are used; an extra play can be added") };
}

/**
 * Refuses lines past the play's cap (429 play_line_limit) or the month's total (429 monthly_limit),
 * guards against abuse that no real rehearsal reaches.
 */
async function checkLines(quota: DurableObjectStub<Quota>, env: Env, script: string, kind: LineKind, amount: number)
  : Promise<Response | null> {
  const check = await quota.checkLines(script, kind, amount, lineLimits(env), plays(env), enforced(env));
  if (check.allowed) {
    return null;
  }
  return check.code === "play_line_limit"
    ? problem(429, "play_line_limit", `A play can have ${check.limit} lines ${kind} a month`, 86_400)
    : problem(429, "monthly_limit", `Monthly limit for ${kind === "directed" ? "performance notes" : "studio voices"} reached`, 86_400);
}

/**
 * The apps send what the stores gave them (Play purchase tokens, App Store transaction ids); the
 * Worker asks the store about each, keeps the best subscription (its tier and end) and counts paid
 * extra plays once. A subscription is bound to one user (see claimFor in allowance.ts). The answer
 * lists the extra plays it accepted, which the apps may then consume.
 */
async function entitlement(request: Request, env: Env, quota: DurableObjectStub<Quota>, uid: string): Promise<Response> {
  const body = (await readBody(request)) as Record<string, unknown>;
  const platform = body?.platform;
  const list = (value: unknown) => (Array.isArray(value) ? value : [])
    .filter((v): v is string => typeof v === "string" && v.length > 0 && v.length < 2000).slice(0, 5);
  const subscriptions = list(body?.subscriptions);
  const extras = list(body?.extras);
  const allowTest = env.ALLOW_TEST_PURCHASES === "true";
  let checkSubscription: (purchase: string) => Promise<Checked>;
  let checkExtra: (purchase: string) => Promise<Checked>;
  if (platform === "android") {
    const account = parseServiceAccount(env.GCP_SERVICE_ACCOUNT_JSON);
    const packageName = env.ANDROID_PACKAGE ?? "com.memoeverything.app";
    if (!account) {
      return problem(503, "store_unavailable", "Google Play purchases cannot be checked yet");
    }
    checkSubscription = (purchase) => checkPlaySubscription(account, packageName, purchase);
    checkExtra = (purchase) => checkPlayProduct(account, packageName, EXTRA_PLAY, purchase);
  } else if (platform === "ios") {
    if (!env.APPSTORE_KEY_ID || !env.APPSTORE_ISSUER_ID || !env.APPSTORE_PRIVATE_KEY) {
      return problem(503, "store_unavailable", "App Store purchases cannot be checked yet");
    }
    const key: AppleKey = { keyId: env.APPSTORE_KEY_ID, issuerId: env.APPSTORE_ISSUER_ID,
      privateKey: env.APPSTORE_PRIVATE_KEY, bundleId: env.IOS_BUNDLE ?? "com.memoeverything.app" };
    checkSubscription = (purchase) => checkAppleSubscription(key, purchase, allowTest);
    checkExtra = (purchase) => checkAppleTransaction(key, purchase, allowTest);
  } else {
    throw new RequestError("platform must be android or ios");
  }
  // The stored subscription changes only when a store answered; a network error keeps it.
  let answered = false;
  let best: Checked | null = null;
  let inUse = false;
  for (const purchase of subscriptions) {
    let checked: Checked;
    try {
      checked = await checkSubscription(purchase);
      answered = true;
    } catch (error) {
      answered ||= error instanceof StoreRefusal;
      console.error("A subscription could not be checked", error);
      continue;
    }
    if (checked.tier === "none" || (checked.test && !allowTest)) {
      continue;
    }
    const claim = await env.PURCHASES.get(env.PURCHASES.idFromName(`sub:${platform}:${checked.id}`))
      .claimSubscription(uid);
    if (!claim.allowed) {
      inUse = true;
      continue;
    }
    if (claim.previous) {
      await quota.takeOver(await env.QUOTA.get(env.QUOTA.idFromName(claim.previous)).handOver(checked.id));
    }
    best = better(best, checked);
  }
  if (answered) {
    const stored: Entitlement = best ? { tier: best.tier, until: best.until, purchase: best.id }
      : { tier: "none", until: 0, purchase: "" };
    await quota.setEntitlement(stored);
  }
  const accepted: string[] = [];
  for (const purchase of extras) {
    try {
      const checked = await checkExtra(purchase);
      if (!checked.paid || checked.product !== EXTRA_PLAY || (checked.test && !allowTest)) {
        continue;
      }
      const claim = await env.PURCHASES.get(env.PURCHASES.idFromName(`extra:${platform}:${checked.id}`)).claimOnce(uid);
      if (claim === "new") {
        await quota.addExtra();
      }
      if (claim !== "other") {
        accepted.push(purchase);
      }
    } catch (error) {
      console.error("An extra play could not be checked", error);
    }
  }
  const summary = await quota.summary(plays(env), enforced(env));
  if (inUse && !best) {
    return json({ error: { code: "purchase_in_use", message: "This purchase is used by another device" },
      ...summary, accepted }, 409);
  }
  return json({ ...summary, accepted, enforced: enforced(env) });
}

async function direct(request: Request, env: Env, quota: DurableObjectStub<Quota>): Promise<Response> {
  const body = await readBody(request);
  const scene = parseDirectRequest(body);
  const opened = await openScript(body, env, quota);
  if (opened.refused) {
    return opened.refused;
  }
  const overLimit = await checkLines(quota, env, opened.script, "directed", scene.lines.length);
  if (overLimit) {
    return overLimit;
  }
  const response = await generate(DIRECTOR_MODELS, {
    contents: [{ parts: [{ text: directorPrompt(scene) }] }],
    generationConfig: { responseMimeType: "application/json", responseSchema: DIRECTION_SCHEMA, temperature: 0.7 },
  }, env.GEMINI_API_KEY);
  let directions;
  let cast;
  try {
    const answer = JSON.parse(await answerText(response));
    directions = normalizeDirections(scene, answer);
    cast = normalizeCast(scene, answer);
  } catch (error) {
    throw error instanceof UpstreamError ? error : new UpstreamError("The director's answer could not be used", 502);
  }
  const used = await quota.addLines(opened.script, "directed", scene.lines.length);
  return json({ lines: directions, cast, usage: { directed: used, limit: lineLimits(env).perPlay } });
}

/**
 * The director reads the whole play once. It comes as plain text (see analysis.ts) with its
 * language, title and script id in headers, which keeps the Worker's own work small.
 */
async function analyze(request: Request, env: Env, quota: DurableObjectStub<Quota>): Promise<Response> {
  if (Number(request.headers.get("content-length") ?? "0") > MAX_PLAY_CHARS * 3) {
    throw new RequestError("The play is too long");
  }
  let title = "";
  try {
    title = decodeURIComponent(request.headers.get("x-memo-title") ?? "");
  } catch {
    // A title that cannot be read is left out.
  }
  const play = parseAnalyzeRequest(request.headers.get("x-memo-language"), title, await request.text());
  const opened = await openScript({ script: request.headers.get("x-memo-script") ?? undefined }, env, quota);
  if (opened.refused) {
    return opened.refused;
  }
  const response = await generate(DIRECTOR_MODELS, {
    contents: [{ parts: [{ text: analyzePrompt(play) }] }],
    generationConfig: { responseMimeType: "application/json", responseSchema: ANALYSIS_SCHEMA, temperature: 0.4 },
  }, env.GEMINI_API_KEY);
  try {
    return json(normalizeAnalysis(JSON.parse(await answerText(response))));
  } catch (error) {
    throw error instanceof UpstreamError ? error : new UpstreamError("The director's reading could not be used", 502);
  }
}

/** One line directed again the way the actor asked; counts as one directed line. */
async function revise(request: Request, env: Env, quota: DurableObjectStub<Quota>): Promise<Response> {
  const body = await readBody(request);
  const wish = parseReviseRequest(body);
  const opened = await openScript(body, env, quota);
  if (opened.refused) {
    return opened.refused;
  }
  const overLimit = await checkLines(quota, env, opened.script, "directed", 1);
  if (overLimit) {
    return overLimit;
  }
  const response = await generate(DIRECTOR_MODELS, {
    contents: [{ parts: [{ text: revisePrompt(wish) }] }],
    generationConfig: { responseMimeType: "application/json", responseSchema: DIRECTION_SCHEMA, temperature: 0.7 },
  }, env.GEMINI_API_KEY);
  let line;
  try {
    line = revisedDirection(wish, JSON.parse(await answerText(response)));
  } catch (error) {
    throw error instanceof UpstreamError ? error : new UpstreamError("The director's answer could not be used", 502);
  }
  await quota.addLines(opened.script, "directed", 1);
  return json({ line });
}

/**
 * Text the apps read from scanned pages, tidied by Gemini or Claude (TIDY_MODEL). It needs no
 * Premium (the apps keep their own reading when this is refused) but counts the pages against a
 * monthly allowance.
 */
async function tidy(request: Request, env: Env, quota: DurableObjectStub<Quota>, uid: string): Promise<Response> {
  const body = await readBody(request);
  const pages = parseTidyRequest(body);
  const limit = scannedLimit(env);
  if (!(await quota.check("scanned", pages.pages.length, limit)).allowed) {
    return problem(429, "monthly_limit", "Monthly limit for tidying scanned pages reached", 86_400);
  }
  const answer = await jsonAnswer(env, tidyModelFor(env, uid, body), TIDY_PROMPT, tidyDocument(pages),
    TIDY_SCHEMA, CLAUDE_TIDY_SCHEMA);
  let tidied;
  try {
    tidied = normalizeTidy(pages, answer.value);
  } catch {
    throw new UpstreamError("The pages could not be tidied", 502);
  }
  await quota.add("scanned", pages.pages.length);
  return json({ pages: tidied, model: answer.model, usage: answer.usage });
}

/**
 * The last step of tidying a play: which of the names that start speeches are characters, which
 * are the same character spelled another way, and which are no speaker. Counts as one page.
 */
async function tidyCast(request: Request, env: Env, quota: DurableObjectStub<Quota>, uid: string): Promise<Response> {
  const body = await readBody(request);
  const names = parseCastCheckRequest(body);
  if (!(await quota.check("scanned", 1, scannedLimit(env))).allowed) {
    return problem(429, "monthly_limit", "Monthly limit for tidying scanned pages reached", 86_400);
  }
  const answer = await jsonAnswer(env, tidyModelFor(env, uid, body), CAST_CHECK_PROMPT, castCheckDocument(names),
    CAST_CHECK_SCHEMA, CLAUDE_CAST_CHECK_SCHEMA);
  let decisions;
  try {
    decisions = normalizeCastCheck(names, answer.value);
  } catch {
    throw new UpstreamError("The names could not be checked", 502);
  }
  await quota.add("scanned", 1);
  return json({ names: decisions, model: answer.model, usage: answer.usage });
}

/**
 * A JSON answer from Claude when the model is one and its key is set, otherwise (or when Claude
 * fails) from Gemini, so tidying keeps working whichever service has trouble.
 */
async function jsonAnswer(env: Env, model: string, instructions: string, document: string,
  geminiSchema: unknown, claudeSchema: Record<string, unknown> & { type: "object" }): Promise<JsonAnswer> {
  if (isClaudeModel(model) && env.ANTHROPIC_API_KEY) {
    try {
      return await claudeJson(env.ANTHROPIC_API_KEY, model, instructions, document, claudeSchema);
    } catch (error) {
      console.error(`Claude ${model} could not answer; Gemini takes over`, error);
    }
  }
  const response = await tidyAnswer(env, {
    contents: [{ role: "user", parts: [{ text: instructions }, { text: document }] }],
    generationConfig: { responseMimeType: "application/json", responseSchema: geminiSchema, temperature: 0,
      // Thinking made the answer slower and no better.
      thinkingConfig: { thinkingBudget: 0 } },
  });
  const body = (await response.json()) as {
    candidates?: { content?: { parts?: { text?: string }[] } }[];
    usageMetadata?: { promptTokenCount?: number; candidatesTokenCount?: number; thoughtsTokenCount?: number };
  };
  const text = (body.candidates?.[0]?.content?.parts ?? []).map((p) => p.text ?? "").join("");
  let value: unknown;
  try {
    value = JSON.parse(text);
  } catch {
    throw new UpstreamError("The answer could not be read", 502);
  }
  const usage = body.usageMetadata ?? {};
  return { value, model: "gemini", usage: { input: usage.promptTokenCount ?? 0,
    output: (usage.candidatesTokenCount ?? 0) + (usage.thoughtsTokenCount ?? 0) } };
}

/**
 * A long play is a dozen or more requests in a few minutes, more than the Gemini API's free daily
 * quota lets through on a busy day. Google Cloud has no daily cap, so it comes first; each of its
 * models is tried in turn, then the Gemini API's.
 */
async function tidyAnswer(env: Env, body: unknown): Promise<Response> {
  const account = parseServiceAccount(env.GCP_SERVICE_ACCOUNT_JSON);
  if (account) {
    for (const model of VERTEX_TIDY_MODELS) {
      try {
        return await vertexGenerate([model], body, account.project_id, await accessToken(account));
      } catch (error) {
        console.error(`Google Cloud ${model} could not tidy pages`, error);
      }
    }
  }
  return generate(TIDY_MODELS, body, env.GEMINI_API_KEY);
}

/** The characters' genders only; cheap, so it counts against no allowance. */
async function cast(request: Request, env: Env): Promise<Response> {
  const scene = parseDirectRequest(await readBody(request));
  const response = await generate(DIRECTOR_MODELS, {
    contents: [{ parts: [{ text: castPrompt(scene) }] }],
    generationConfig: { responseMimeType: "application/json", responseSchema: CAST_SCHEMA, temperature: 0.2 },
  }, env.GEMINI_API_KEY);
  try {
    return json({ cast: normalizeCast(scene, JSON.parse(await answerText(response))) });
  } catch (error) {
    throw error instanceof UpstreamError ? error : new UpstreamError("The cast answer could not be used", 502);
  }
}

async function speak(request: Request, env: Env, quota: DurableObjectStub<Quota>): Promise<Response> {
  const body = await readBody(request);
  const line = parseSpeakRequest(body);
  const opened = await openScript(body, env, quota);
  if (opened.refused) {
    return opened.refused;
  }
  const overLimit = await checkLines(quota, env, opened.script, "spoken", 1);
  if (overLimit) {
    return overLimit;
  }
  const input = voiceInput(line);
  const { body: answer, source } = await voice(line, input, env);
  await quota.addLines(opened.script, "spoken", 1);
  // The audio answer is passed on as it came. What the voice was asked goes along in headers, so the
  // apps can show how a line was made.
  return new Response(answer, { headers: {
    "Content-Type": "application/json; charset=utf-8",
    "X-Memo-Source": source,
    "X-Memo-Style": encodeURIComponent(input.style),
    "X-Memo-Text": encodeURIComponent(source === "legacy" ? legacyPrompt(input) : input.text),
  } });
}

/**
 * The line's audio: first through Google Cloud, which has no daily request cap; then the Gemini
 * API's 3.8 voices; then, when those are used up for the day, its older voices.
 */
/**
 * The line's audio: first through Google Cloud, which has no daily request cap; then the Gemini
 * API's 3.8 voices; then, when those are used up for the day or give no audio, its older voices.
 */
async function voice(line: SpeakRequest, input: VoiceInput, env: Env): Promise<{ body: string; source: string }> {
  const speechConfig = { voiceConfig: { prebuiltVoiceConfig: { voiceName: line.voice } } };
  const account = parseServiceAccount(env.GCP_SERVICE_ACCOUNT_JSON);
  if (account) {
    try {
      const response = await vertexGenerate(VERTEX_VOICE_MODELS, {
        contents: [{ role: "user", parts: [{ text: input.text, speechMetadata: { style: input.style } }] }],
        generationConfig: { responseModalities: ["AUDIO"], speechConfig },
      }, account.project_id, await accessToken(account));
      return { body: await audioAnswer(response, "vertex"), source: "vertex" };
    } catch (error) {
      console.error("Google Cloud voice failed, using the Gemini API", error);
    }
  }
  try {
    const response = await interact(VOICE_MODELS, (model) => ({
      model,
      input: [{ type: "user_input", content: [{ type: "text", text: input.text,
        annotations: [{ type: "speech_metadata", style: input.style }] }] }],
      response_format: { type: "audio" },
      generation_config: { speech_config: [{ voice: line.voice }] },
    }), env.GEMINI_API_KEY);
    return { body: await audioAnswer(response, "gemini"), source: "gemini" };
  } catch (error) {
    const usedUp = error instanceof UpstreamError && error.status === 429;
    const noAudio = error instanceof UpstreamError && error.message.startsWith("The voice answered without audio");
    if (!usedUp && !noAudio) {
      throw error;
    }
    // Older voices answer in generateContent's form (candidates with raw PCM), which the apps read too.
    const response = await generate(LEGACY_VOICE_MODELS, {
      contents: [{ parts: [{ text: legacyPrompt(input) }] }],
      generationConfig: { responseModalities: ["AUDIO"], speechConfig },
    }, env.GEMINI_API_KEY);
    return { body: await audioAnswer(response, "legacy"), source: "legacy" };
  }
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);
    if (url.pathname === "/" || url.pathname === "/health") {
      return json({ ok: true });
    }
    if ((LEGAL_PAGES as readonly string[]).includes(url.pathname) && request.method === "GET") {
      return legalPage(url.pathname as LegalPage, pageLanguage(url, request.headers.get("accept-language")),
        env.SUPPORT_EMAIL ?? "");
    }
    const routes: Record<string, string> = { "/v1/entitlement": "POST", "/v1/analyze": "POST", "/v1/cast": "POST", "/v1/revise": "POST", "/v1/direct": "POST", "/v1/speak": "POST",
      "/v1/tidy": "POST", "/v1/tidy/cast": "POST", "/v1/usage": "GET" };
    const method = routes[url.pathname];
    if (!method) {
      return problem(404, "not_found", "Unknown path");
    }
    if (request.method !== method) {
      return problem(405, "method_not_allowed", `Use ${method}`);
    }
    try {
      const token = /^Bearer (.+)$/.exec(request.headers.get("authorization") ?? "")?.[1];
      if (!token) {
        return problem(401, "unauthenticated", "Sign in first");
      }
      const uid = await verifyIdToken(token, env.FIREBASE_PROJECT_ID);
      const quota = env.QUOTA.get(env.QUOTA.idFromName(uid));
      if (url.pathname === "/v1/usage") {
        const used = await quota.usage();
        const summary = await quota.summary(plays(env), enforced(env));
        const limits = lineLimits(env);
        return json({ used, tier: summary.tier, until: summary.until, extras: summary.extras,
          limits: { directed: monthlyLines(limits, "directed", summary.plays), spoken: monthlyLines(limits, "spoken", summary.plays),
            perPlay: limits.perPlay, scanned: scannedLimit(env), scripts: summary.plays } });
      }
      if (url.pathname === "/v1/analyze") {
        return await analyze(request, env, quota);
      }
      if (url.pathname === "/v1/entitlement") {
        return await entitlement(request, env, quota, uid);
      }
      if (url.pathname === "/v1/revise") {
        return await revise(request, env, quota);
      }
      if (url.pathname === "/v1/tidy") {
        return await tidy(request, env, quota, uid);
      }
      if (url.pathname === "/v1/tidy/cast") {
        return await tidyCast(request, env, quota, uid);
      }
      if (url.pathname === "/v1/cast") {
        return await cast(request, env);
      }
      return url.pathname === "/v1/direct" ? await direct(request, env, quota) : await speak(request, env, quota);
    } catch (error) {
      if (error instanceof AuthError) {
        return problem(401, "unauthenticated", error.message);
      }
      if (error instanceof RequestError) {
        return problem(400, "bad_request", error.message);
      }
      if (error instanceof UpstreamError) {
        return problem(error.status, error.status === 429 ? "daily_limit" : "upstream", error.message,
          error.retryAfterSeconds);
      }
      console.error(error);
      return problem(500, "internal", "Something went wrong");
    }
  },
} satisfies ExportedHandler<Env>;
