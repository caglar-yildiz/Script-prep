/**
 * Asks Claude (Anthropic's API) for a JSON answer that follows a schema. Used for tidying scanned
 * pages when TIDY_MODEL names a Claude model; Gemini stays the fallback when this fails.
 */
import Anthropic from "@anthropic-ai/sdk";
import { jsonSchemaOutputFormat } from "@anthropic-ai/sdk/helpers/json-schema";

/** The Claude models the Worker may tidy with; anything else falls back to Gemini. */
export const CLAUDE_MODELS = ["claude-haiku-5-5", "claude-sonnet-5-6", "claude-opus-5-6"] as const;
export type ClaudeModel = (typeof CLAUDE_MODELS)[number];

export function isClaudeModel(model: string | undefined): model is ClaudeModel {
  return (CLAUDE_MODELS as readonly string[]).includes(model ?? "");
}

export interface JsonAnswer {
  value: unknown;
  model: string;
  /** Tokens read and written, thinking included, for comparing cost. */
  usage: { input: number; output: number };
}

export class ClaudeError extends Error {}

/**
 * One request with the instructions as the system prompt and the document as the user's turn.
 * Streams, so a long answer (several pages of a play) does not hit a request timeout, and keeps
 * effort low: the job is careful copying, not reasoning.
 */
export async function claudeJson(apiKey: string, model: ClaudeModel, instructions: string, document: string,
  schema: Record<string, unknown> & { type: "object" }, client?: Anthropic): Promise<JsonAnswer> {
  const anthropic = client ?? new Anthropic({ apiKey, maxRetries: 2 });
  const stream = anthropic.messages.stream({
    model,
    max_tokens: 64_000,
    system: instructions,
    messages: [{ role: "user", content: document }],
    output_config: { effort: "low", format: jsonSchemaOutputFormat(schema, { transform: false }) },
  });
  const message = await stream.finalMessage();
  if (message.stop_reason !== "end_turn") {
    throw new ClaudeError(`Claude stopped: ${message.stop_reason}`);
  }
  const text = message.content.map((block) => (block.type === "text" ? block.text : "")).join("");
  let value: unknown;
  try {
    value = JSON.parse(text);
  } catch {
    throw new ClaudeError("Claude's answer was not JSON");
  }
  return { value, model, usage: { input: message.usage.input_tokens, output: message.usage.output_tokens } };
}

/**
 * The model that tidies: TIDY_MODEL ("gemini" or a Claude model), or, for the user ids in
 * TIDY_TESTERS only, the model the request names, so models can be compared on the same pages.
 */
export function tidyModelFor(env: { TIDY_MODEL?: string; TIDY_TESTERS?: string }, uid: string, body: unknown): string {
  const asked = (body as { model?: unknown } | null)?.model;
  const testers = (env.TIDY_TESTERS ?? "").split(",").map((id) => id.trim()).filter(Boolean);
  if (typeof asked === "string" && testers.includes(uid) && (asked === "gemini" || isClaudeModel(asked))) {
    return asked;
  }
  return env.TIDY_MODEL || "gemini";
}
