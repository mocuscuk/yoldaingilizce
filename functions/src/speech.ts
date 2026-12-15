/**
 * Speech to text with Google Cloud Speech-to-Text (v1), for the app's "Bulut ses tanıma".
 *
 * No key is needed: the function signs in as its own service account through the
 * metadata server. The Speech-to-Text API must be enabled in the Firebase project's
 * Google Cloud console once.
 */
import { HttpsError } from "firebase-functions/v2/https";
import * as logger from "firebase-functions/logger";

/** Dollars per minute of audio (standard model, without data logging). */
export const SPEECH_PRICE_PER_MINUTE = 0.016;

/** Recognition locales of the app's languages. */
const LOCALES = new Set(["en-US", "en-GB", "it-IT", "el-GR", "es-ES", "de-DE"]);

/** Longest audio accepted: 16 kHz, 16-bit mono, 55 seconds (the API takes up to 60). */
const MAX_BYTES = 16_000 * 2 * 55;

export type Transcript = { alternatives: string[]; seconds: number };

async function accessToken(): Promise<string> {
  const res = await fetch(
    "http://metadata.google.internal/computeMetadata/v1/instance/service-accounts/default/token",
    { headers: { "Metadata-Flavor": "Google" } },
  );
  if (!res.ok) throw new HttpsError("internal", "No service account token.");
  const body = (await res.json()) as { access_token?: string };
  if (!body.access_token) throw new HttpsError("internal", "No service account token.");
  return body.access_token;
}

type RecognizeResponse = {
  results?: { alternatives?: { transcript?: string }[] }[];
  totalBilledTime?: string;
};

async function recognize(
  token: string,
  audio: string,
  locale: string,
  hints: string[],
  model: string | null,
): Promise<Response> {
  const config: Record<string, unknown> = {
    encoding: "LINEAR16",
    sampleRateHertz: 16_000,
    languageCode: locale,
    maxAlternatives: 10,
    profanityFilter: false,
    enableAutomaticPunctuation: false,
  };
  if (model) config.model = model;
  if (hints.length > 0) config.speechContexts = [{ phrases: hints, boost: 10 }];
  return fetch("https://speech.googleapis.com/v1/speech:recognize", {
    method: "POST",
    headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
    body: JSON.stringify({ config, audio: { content: audio } }),
  });
}

/** Transcribes one spoken answer. Returns the candidates, best first. */
export async function transcribe(data: Record<string, unknown>): Promise<Transcript> {
  const audio = typeof data.audio === "string" ? data.audio : "";
  if (!audio) throw new HttpsError("invalid-argument", "No audio.");
  if ((audio.length * 3) / 4 > MAX_BYTES) throw new HttpsError("invalid-argument", "Audio too long.");
  const locale = typeof data.locale === "string" && LOCALES.has(data.locale) ? data.locale : "en-US";
  const hints = Array.isArray(data.hints)
    ? data.hints.filter((h): h is string => typeof h === "string" && h.trim() !== "").map((h) => h.slice(0, 100)).slice(0, 5)
    : [];

  const token = await accessToken();
  // "latest_short" is made for single words and short commands; not every language has it.
  const short = hints.length > 0 && hints.every((h) => h.split(/\s+/).length <= 3);
  let res = await recognize(token, audio, locale, hints, short ? "latest_short" : null);
  if (res.status === 400 && short) res = await recognize(token, audio, locale, hints, null);
  if (!res.ok) {
    const detail = await res.text();
    logger.error("Speech-to-Text failed", { status: res.status, detail: detail.slice(0, 500) });
    if (res.status === 403) {
      throw new HttpsError("failed-precondition", "Speech-to-Text API is not enabled in this project.");
    }
    throw new HttpsError("unavailable", "Speech recognition failed.");
  }
  const body = (await res.json()) as RecognizeResponse;
  const results = (body.results ?? []).filter((r) => (r.alternatives ?? []).length > 0);
  let alternatives: string[];
  if (results.length === 1) {
    alternatives = (results[0].alternatives ?? []).map((a) => (a.transcript ?? "").trim());
  } else {
    // A long answer comes in pieces: join the best of each.
    alternatives = [results.map((r) => (r.alternatives?.[0]?.transcript ?? "").trim()).join(" ")];
  }
  alternatives = [...new Set(alternatives.filter(Boolean))];
  const billed = Number.parseFloat((body.totalBilledTime ?? "0").replace("s", ""));
  return { alternatives, seconds: Number.isFinite(billed) ? billed : 0 };
}
