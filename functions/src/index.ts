/**
 * Yolda Öğren: Claude proxy.
 *
 * The app never holds the Claude API key. It calls this function with a
 * Firebase anonymous sign-in, and only phones listed in ALLOWED_UIDS get in.
 */
import { onCall, HttpsError } from "firebase-functions/v2/https";
import { defineSecret, defineString } from "firebase-functions/params";
import * as logger from "firebase-functions/logger";
import Anthropic from "@anthropic-ai/sdk";
import { betaZodOutputFormat } from "@anthropic-ai/sdk/helpers/beta/zod";
import { z } from "zod";
import { AsyncLocalStorage } from "node:async_hooks";
import { SPEECH_PRICE_PER_MINUTE, transcribe } from "./speech.js";

const ANTHROPIC_API_KEY = defineSecret("ANTHROPIC_API_KEY");
const ALLOWED_UIDS = defineString("ALLOWED_UIDS", {
  description: "Comma separated Firebase user ids that may use the tutor (shown in the app).",
});

const MODEL = "claude-opus-5-5";

/** Dollars per million input and output tokens, to tell the app what each request cost. */
const PRICES: Record<string, [number, number]> = {
  "claude-opus-5-5": [4, 20],
  "claude-opus-5": [5, 25],
  "claude-opus-4-8": [5, 25],
  "claude-sonnet-5-5": [2, 10],
  "claude-sonnet-5": [2, 10],
};

/** Tokens and dollars spent while answering one call of the app. */
type Usage = { input: number; output: number; cost: number };
/** What one call of the app needs everywhere: the language being learned, and the money spent so far. */
type Call = { language: string; usage: Usage };
const current = new AsyncLocalStorage<Call>();

function record(model: string, input: number, output: number) {
  const u = current.getStore()?.usage;
  if (!u) return;
  const [inPrice, outPrice] = PRICES[model] ?? PRICES[MODEL];
  u.input += input;
  u.output += output;
  u.cost += (input * inPrice + output * outPrice) / 1_000_000;
}
const LEVELS = ["A1", "A2", "B1", "B2", "C1"] as const;

const WordBatch = z.object({
  words: z.array(
    z.object({
      w: z.string().describe("Word or short phrase in the target language"),
      tr: z.string().describe("Short Turkish meaning, 1-3 words"),
      ex: z.string().describe("Short natural example sentence"),
      lv: z.enum(LEVELS),
    }),
  ),
});

const GrammarBatch = z.object({
  items: z.array(
    z.object({
      s: z.string().describe("The sentence the learner hears"),
      ok: z.boolean().describe("true if the sentence is grammatically correct"),
      fix: z.string().describe("Corrected sentence; empty when ok is true"),
      why: z.string().describe("One short Turkish explanation of the error; empty when ok is true"),
    }),
  ),
});

const ChatTurn = z.object({
  fixed: z
    .string()
    .describe("The learner's last sentence rewritten as natural, correct target language; empty if it was already fine"),
  note: z.string().describe("One short Turkish sentence explaining the main correction; empty when fixed is empty"),
  reply: z.string().describe("Your next spoken line in the target language: react briefly and ask one simple question"),
  tr: z.string().describe("Natural Turkish meaning of the fixed sentence; empty when fixed is empty"),
  rule: z
    .string()
    .describe("Two to four English words naming the rule behind the correction, like past simple; empty when fixed is empty"),
});

const BuildBatch = z.object({
  items: z.array(
    z.object({
      tr: z.string().describe("Natural Turkish sentence, 5 to 10 words"),
      en: z.string().describe("A natural translation into the target language that uses the grammar topic"),
    }),
  ),
});

const DialogueBatch = z.object({
  dialogues: z.array(
    z.object({
      tr: z.string().describe("Short Turkish title of the situation, 2 to 4 words"),
      lines: z.array(
        z.object({
          who: z.number().int().describe("Speaker: 0 or 1"),
          t: z.string().describe("What this speaker says"),
        }),
      ),
      qs: z.array(
        z.object({
          s: z.string().describe("A statement in the target language about the dialogue"),
          ok: z.boolean().describe("true if the statement is true according to the dialogue"),
          at: z.number().int().describe("0-based index of the line that shows the answer"),
          why: z.string().describe("One short Turkish sentence giving the correct fact from the dialogue"),
        }),
      ),
    }),
  ),
});

const BuildCheck = z.object({
  ok: z.boolean().describe("true if the learner's sentence in the target language says the same thing correctly"),
  fixed: z
    .string()
    .describe("The learner's sentence corrected (as close to their words as possible); empty when ok is true"),
  note: z.string().describe("One short Turkish sentence on the main mistake; empty when ok is true"),
});

const DialogueCheck = z.object({
  answers: z.array(
    z.object({
      dialogue: z.number().int().describe("0-based dialogue number"),
      question: z.number().int().describe("0-based statement number"),
      answer: z.enum(["true", "false", "unclear"]),
    }),
  ),
});

const WordCheck = z.object({
  results: z.array(
    z.object({
      index: z.number().int().describe("0-based word number"),
      meaning: z.boolean().describe("true if tr is a correct, common Turkish meaning of the word"),
      example: z
        .boolean()
        .describe("true if ex is correct, natural target language and uses the word with that meaning"),
      level: z.boolean().describe("true if the word fits the stated CEFR level or one level next to it"),
    }),
  ),
});

const SentenceJudge = z.object({
  results: z.array(
    z.object({
      index: z.number().int().describe("0-based sentence number"),
      verdict: z.enum(["correct", "wrong", "unclear"]),
    }),
  ),
});

const TranslationCheck = z.object({
  results: z.array(
    z.object({
      index: z.number().int().describe("0-based pair number"),
      turkish: z.boolean().describe("true if the Turkish is natural and has one clear meaning"),
      english: z.boolean().describe("true if the translation is correct, natural and says the same thing"),
      topic: z.boolean().describe("true if the translation uses the grammar topic"),
    }),
  ),
});

/** Rough length of a listening dialogue at each level, about 30 to 60 seconds of speech. */
const DIALOGUE_WORDS: Record<(typeof LEVELS)[number], string> = {
  A1: "50 to 80 words, very short and simple sentences",
  A2: "70 to 100 words, short everyday sentences",
  B1: "100 to 140 words, natural everyday language",
  B2: "120 to 170 words, natural speech with some idioms and longer turns",
  C1: "140 to 190 words, fully natural, fast-moving speech with idioms, opinions and implied meaning",
};

const ScenarioTurn = z.object({
  fixed: z
    .string()
    .describe("The learner's last sentence rewritten as natural, correct target language; empty if it was already fine"),
  note: z.string().describe("One short Turkish sentence explaining the main correction; empty when fixed is empty"),
  tr: z.string().describe("Natural Turkish meaning of the fixed sentence; empty when fixed is empty"),
  rule: z
    .string()
    .describe("Two to four English words naming the rule behind the correction, like past simple; empty when fixed is empty"),
  reply: z.string().describe("Your next spoken line in character, in the target language, one or two short sentences"),
  hint: z
    .string()
    .describe("One short sentence in the target language the learner could say next to move toward the goal, at their level"),
  goalMet: z.boolean().describe("true when the learner has now fully reached the goal of the scene"),
  unclear: z.boolean().describe("true when the learner's last line makes no sense, probably a speech recognition error"),
});

const ScenarioEnd = z.object({
  reached: z.boolean().describe("true if the learner reached the goal of the scene"),
  feedback: z
    .string()
    .describe("One or two short, warm Turkish sentences: whether the goal was reached and what went well"),
  tips: z
    .array(
      z.object({
        fixed: z.string().describe("A correct sentence in the target language the learner should remember"),
        note: z.string().describe("One short Turkish sentence explaining it"),
      }),
    )
    .describe("At most two of the most useful corrections; empty if there were none"),
});

/** Languages the app teaches, by the code it sends. Older apps send none: English. */
const LANGUAGES: Record<string, string> = {
  en: "English",
  it: "Italian",
  el: "Greek",
  es: "Spanish",
  de: "German",
};

/** Name of the language being learned in this request. */
function target(data: Record<string, unknown>): string {
  return LANGUAGES[typeof data.language === "string" ? data.language : "en"] ?? "English";
}

function system(language: string): string {
  return (
    `You write content for a Turkish adult learning ${language} by listening while driving. ` +
    `"The target language" always means ${language}; explanations for the learner are in Turkish. ` +
    "Everything will be read aloud by text-to-speech, so avoid symbols, brackets, abbreviations " +
    "and anything that only makes sense on screen. Keep sentences short, natural and everyday."
  );
}

export const tutor = onCall(
  {
    region: "europe-west1",
    secrets: [ANTHROPIC_API_KEY],
    maxInstances: 2,
    timeoutSeconds: 300,
    memory: "512MiB",
  },
  async (request) => {
    const uid = request.auth?.uid;
    if (!uid) throw new HttpsError("unauthenticated", "Sign-in required.");
    const allowed = ALLOWED_UIDS.value()
      .split(",")
      .map((s) => s.trim())
      .filter(Boolean);
    if (!allowed.includes(uid)) {
      logger.warn("Rejected uid", { uid });
      throw new HttpsError("permission-denied", `This phone is not allowed yet. UID: ${uid}`);
    }

    const data = (request.data ?? {}) as Record<string, unknown>;
    const client = new Anthropic({ apiKey: ANTHROPIC_API_KEY.value() });

    const used: Usage = { input: 0, output: 0, cost: 0 };
    const json = await current.run({ language: target(data), usage: used }, () => run(client, data));
    return { json, usage: used };
  },
);

/** Runs one task of the app and returns its answer as JSON text. */
async function run(client: Anthropic, data: Record<string, unknown>): Promise<string> {
  switch (data.task) {
    case "words":
      return JSON.stringify(await words(client, data));
    case "grammar":
      return JSON.stringify(await grammar(client, data));
    case "sentences":
      return JSON.stringify(await sentences(client, data));
    case "check":
      return JSON.stringify(await check(client, data));
    case "listening":
      return JSON.stringify(await listening(client, data));
    case "chat":
      return JSON.stringify(await chat(client, data));
    case "scenario":
      return JSON.stringify(await scenario(client, data));
    case "scenario_end":
      return JSON.stringify(await scenarioEnd(client, data));
    case "transcribe": {
      const t = await transcribe(data);
      const u = current.getStore()?.usage;
      if (u) u.cost += (t.seconds / 60) * SPEECH_PRICE_PER_MINUTE;
      return JSON.stringify({ alternatives: t.alternatives });
    }
    default:
      throw new HttpsError("invalid-argument", "Unknown task.");
  }
}

function level(value: unknown): (typeof LEVELS)[number] {
  return LEVELS.find((l) => l === value) ?? "A1";
}

function count(value: unknown, max: number): number {
  const n = Number(value);
  return Number.isFinite(n) ? Math.max(1, Math.min(max, Math.round(n))) : 10;
}

function text(value: unknown, max = 200): string {
  return typeof value === "string" ? value.slice(0, max) : "";
}

/** The short learner summary the app sends with every request. Everything is optional. */
type Learner = {
  levels: string;
  weakSkills: string[];
  weakTopics: string[];
  currentTopic: string;
  errors: { said: string; fixed: string; rule: string }[];
  hardWords: string[];
};

function line(value: unknown, max: number): string {
  return text(value, max).replace(/[\r\n"]+/g, " ").trim();
}

function lines(value: unknown, maxItems: number, maxLen: number): string[] {
  return Array.isArray(value) ? value.map((v) => line(v, maxLen)).filter(Boolean).slice(0, maxItems) : [];
}

function learner(data: Record<string, unknown>): Learner | null {
  const raw = data.learner;
  if (!raw || typeof raw !== "object") return null;
  const l = raw as Record<string, unknown>;
  const lv = (l.levels ?? {}) as Record<string, unknown>;
  const parts = (["words", "grammar", "listening"] as const)
    .map((k) => (LEVELS.find((x) => x === lv[k]) ? `${k} ${lv[k]}` : ""))
    .filter(Boolean);
  const errors = Array.isArray(l.errors)
    ? l.errors
        .slice(0, 5)
        .map((e) => (e ?? {}) as Record<string, unknown>)
        .map((e) => ({ said: line(e.said, 160), fixed: line(e.fixed, 160), rule: line(e.rule, 40) }))
        .filter((e) => e.fixed)
    : [];
  return {
    levels: parts.join(", "),
    weakSkills: lines(l.weakSkills, 3, 60),
    weakTopics: lines(l.weakTopics, 3, 80),
    currentTopic: line(l.currentTopic, 100),
    errors,
    hardWords: lines(l.hardWords, 10, 60),
  };
}

/** The learner summary as a few plain sentences. [withErrors] adds the recent mistakes. */
function profile(l: Learner | null, withErrors = true): string {
  if (!l) return "";
  const out: string[] = [];
  if (l.levels) out.push(`Levels: ${l.levels}.`);
  if (l.weakSkills.length) out.push(`Weakest skills: ${l.weakSkills.join(", ")}.`);
  if (l.weakTopics.length) out.push(`Weak grammar topics: ${l.weakTopics.join(", ")}.`);
  if (l.currentTopic) out.push(`Grammar topic studied now: ${l.currentTopic}.`);
  if (withErrors && l.errors.length) {
    out.push(
      `Recent mistakes (what they said, then the correct form): ` +
        l.errors.map((e) => `"${e.said}" to "${e.fixed}"${e.rule ? ` (${e.rule})` : ""}`).join("; ") +
        `.`,
    );
  }
  if (l.hardWords.length) out.push(`Words they keep forgetting: ${l.hardWords.join(", ")}.`);
  return out.length ? `\n\nAbout this learner (for you only, never read it out or mention it):\n${out.join("\n")}\n` : "";
}

/** Shuffled copy, so a checker cannot tell which items belong together. */
function shuffled<T>(items: T[]): T[] {
  const a = [...items];
  for (let i = a.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [a[i], a[j]] = [a[j], a[i]];
  }
  return a;
}

async function words(client: Anthropic, data: Record<string, unknown>) {
  const L = target(data);
  const lv = level(data.level);
  const n = count(data.count, 40);
  const exclude = Array.isArray(data.exclude)
    ? data.exclude.filter((w): w is string => typeof w === "string").slice(-1500)
    : [];
  const topic = text(data.topic, 100);
  const me = learner(data);
  const theme = topic
    ? `that are most useful for the theme "${topic}" (words, ${L === "${L}" ? "phrasal verbs" : "short expressions"} or short set phrases), most useful first. `
    : `that belong to the 3000 most frequently used words of everyday ${L}, most frequent first. `;
  const prompt =
    `List ${n} ${L} words or common ${L === "${L}" ? "phrasal verbs" : "short set phrases"} at CEFR level ${lv} ` +
    theme +
    `Do not include any of these words the learner already has: ${exclude.join(", ")}.\n` +
    `For each give: w (the word), tr (its most common Turkish meaning, 1 to 3 words), ` +
    `ex (an example sentence of at most 10 words at level ${lv}, ` +
    `${topic ? `about ${topic}` : "useful in daily or office life"}), ` +
    `lv ("${lv}").` +
    personal(
      me,
      `Where it fits naturally, let some example sentences use one of the weak grammar topics or ` +
        `one of the words they keep forgetting, so they meet them again; the new words still come from the list above.`,
    );
  const batch = await ask(client, prompt, WordBatch);
  const list = batch.words.slice(0, n);
  if (list.length === 0) return { words: [] };

  const table = list.map((w, i) => `${i}. word: ${w.w} | Turkish: ${w.tr} | example: ${w.ex}`).join("\n");
  const verdict = await ask(
    client,
    `Check these vocabulary cards for a Turkish learner of ${L} at CEFR level ${lv}. For each card say ` +
      `whether the Turkish is a correct, common meaning of the word, whether the example sentence is correct, ` +
      `natural ${L} that uses the word with that meaning, and whether the word fits level ${lv} or one level ` +
      `next to it. Be strict: if in doubt, answer false.\n\n${table}`,
    WordCheck,
  );
  const good = new Set(verdict.results.filter((r) => r.meaning && r.example && r.level).map((r) => r.index));
  const kept = list.filter((_, i) => good.has(i));
  logger.info("Words", { level: lv, written: list.length, kept: kept.length });
  return { words: kept };
}

/** The learner summary plus what to do with it, or nothing when the app sent no summary. */
function personal(me: Learner | null, use: string, withErrors = true): string {
  const p = profile(me, withErrors);
  return p ? `${p}${use}` : "";
}

async function grammar(client: Anthropic, data: Record<string, unknown>) {
  const L = target(data);
  const lv = level(data.level);
  const n = count(data.count, 20);
  const topic = text(data.topic);
  const topicTr = text(data.topicTr);
  const me = learner(data);
  const prompt =
    `Write ${n} short spoken ${L} sentences that test the grammar topic "${topic}" ` +
    `(Turkish: ${topicTr}) at CEFR level ${lv}. The learner hears one sentence and says whether it is ` +
    `correct. Make about half of them correct and half contain exactly one typical mistake a Turkish ` +
    `speaker makes on this topic. Sentences at most 12 words, about work, commuting, family and daily life. ` +
    `For each give: s, ok, fix (the corrected sentence, empty if ok), ` +
    `why (one short Turkish sentence explaining the mistake, empty if ok).` +
    personal(
      me,
      `Where it fits, let the wrong sentences contain the kinds of mistakes this learner really made on this ` +
        `topic, and use some of the words they keep forgetting in the sentences.`,
    );
  const batch = await ask(client, prompt, GrammarBatch);
  const list = batch.items.slice(0, n).filter((g) => g.s && (g.ok || g.fix));
  if (list.length === 0) return { items: [] };

  // Second pass: judge every sentence and every correction blind, in a shuffled list.
  const pool = shuffled([
    ...list.map((g, i) => ({ key: `s${i}`, text: g.s })),
    ...list.flatMap((g, i) => (g.ok ? [] : [{ key: `f${i}`, text: g.fix }])),
  ]);
  const judged = await ask(
    client,
    `Is each of these spoken ${L} sentences grammatically correct and natural? Answer "correct", "wrong", ` +
      `or "unclear" if it depends on context or reasonable speakers would disagree. Ignore missing punctuation.\n\n` +
      pool.map((p, k) => `${k}. ${p.text}`).join("\n"),
    SentenceJudge,
  );
  const verdict = new Map(judged.results.map((r) => [pool[r.index]?.key, r.verdict]));
  const kept = list.filter((g, i) =>
    g.ok ? verdict.get(`s${i}`) === "correct" : verdict.get(`s${i}`) === "wrong" && verdict.get(`f${i}`) === "correct",
  );
  logger.info("Grammar items", { topic, written: list.length, kept: kept.length });
  return { items: kept.map((g) => (g.ok ? { ...g, fix: "", why: "" } : g)) };
}

async function sentences(client: Anthropic, data: Record<string, unknown>) {
  const L = target(data);
  const lv = level(data.level);
  const n = count(data.count, 20);
  const topic = text(data.topic);
  const topicTr = text(data.topicTr);
  const exclude = Array.isArray(data.exclude)
    ? data.exclude.filter((s): s is string => typeof s === "string").slice(-60).map((s) => s.slice(0, 120))
    : [];
  const me = learner(data);
  const prompt =
    `Write ${n} short Turkish sentences for a Turkish adult at CEFR level ${lv} to say in ${L} out loud ` +
    `while driving. Each sentence must practise the grammar topic "${topic}" (Turkish: ${topicTr}) and be ` +
    `5 to 10 words long, about work, commuting, family and daily life, with words at level ${lv} or easier. ` +
    `Use plain, natural Turkish that has one clear ${L} translation. ` +
    (exclude.length ? `Do not repeat these: ${exclude.join(" | ")}.\n` : "") +
    `For each give: tr (the Turkish sentence) and en (the most natural ${L} translation, using the topic).` +
    personal(
      me,
      `Where it fits naturally, build some sentences around the words they keep forgetting and around the ` +
        `correct forms of their recent mistakes on this topic.`,
    );
  const batch = await ask(client, prompt, BuildBatch);
  const list = batch.items.slice(0, n).filter((b) => b.tr && b.en);
  if (list.length === 0) return { items: [] };

  const pairs = list.map((b, i) => `${i}. Turkish: ${b.tr}\n   ${L}: ${b.en}`).join("\n");
  const verdict = await ask(
    client,
    `Check these Turkish sentences and their ${L} translations, written for a learner practising the grammar ` +
      `topic "${topic}". For each pair say whether the Turkish is natural with one clear meaning, whether the ` +
      `${L} is correct, natural and says the same thing, and whether the ${L} uses the topic. ` +
      `Be strict: if in doubt, answer false.\n\n${pairs}`,
    TranslationCheck,
  );
  const good = new Set(verdict.results.filter((r) => r.turkish && r.english && r.topic).map((r) => r.index));
  const kept = list.filter((_, i) => good.has(i));
  logger.info("Build sentences", { topic, written: list.length, kept: kept.length });
  return { items: kept };
}

async function check(client: Anthropic, data: Record<string, unknown>) {
  const L = target(data);
  const lv = level(data.level);
  const tr = text(data.tr, 300);
  const en = text(data.en, 300);
  const topic = text(data.topic);
  const said = Array.isArray(data.said)
    ? data.said.filter((s): s is string => typeof s === "string").slice(0, 3).map((s) => s.slice(0, 300))
    : [];
  const prompt =
    `A Turkish learner of ${L} at CEFR level ${lv} heard this Turkish sentence and said it in ${L}.\n` +
    `Turkish: ${tr}\n` +
    `One good answer: ${en}\n` +
    (topic ? `Grammar topic being practised: ${topic}\n` : "") +
    `What speech recognition heard (best guess first, the others are alternatives of the same speech):\n` +
    said.map((s, i) => `${i + 1}. ${s}`).join("\n") +
    `\n\nDecide if the learner's ${L} correctly says the same thing. Any natural, correct wording counts, ` +
    `it does not have to match the good answer. Ignore punctuation, capital letters and obvious speech ` +
    `recognition slips (if any alternative is right, it is right). If it is wrong, put the learner's sentence ` +
    `corrected, staying as close to their words as possible, in "fixed", and explain the main mistake in one ` +
    `short, simple Turkish sentence in "note". If it is right, set ok to true and leave fixed and note empty.` +
    personal(
      learner(data),
      `If the main mistake is one this learner has made before, say so gently in the note, in a few words.`,
    );
  return ask(client, prompt, BuildCheck);
}

/**
 * Writes listening dialogues, then has a second, independent pass answer every statement
 * from the dialogue alone. Only dialogues where every answer matches are returned.
 */
async function listening(client: Anthropic, data: Record<string, unknown>) {
  const L = target(data);
  const lv = level(data.level);
  const n = count(data.count, 4);
  const avoid = Array.isArray(data.avoid)
    ? data.avoid.filter((t): t is string => typeof t === "string").slice(-60).map((t) => t.slice(0, 60))
    : [];
  const prompt =
    `Write ${n} different two-person ${L} dialogues for listening practice at CEFR level ${lv}. ` +
    `Each is ${DIALOGUE_WORDS[lv]} in total, 6 to 12 lines, speakers alternate between 0 and 1. ` +
    `Situations an adult meets at work, while travelling, shopping, at home, with friends or on the phone. ` +
    `Never use names that need spelling, numbers written as digits, symbols or anything that only makes sense on screen; ` +
    `write numbers and times as words. ` +
    (avoid.length ? `Choose situations different from these Turkish titles: ${avoid.join(", ")}. ` : "") +
    `For each dialogue give tr (a 2 to 4 word Turkish title), lines, and qs: exactly 4 short ${L} statements ` +
    `about details in the dialogue, 2 true and 2 false, in mixed order, each clearly answerable from one line ` +
    `(give its 0-based index in at). False statements must change one detail heard in the dialogue (a time, place, ` +
    `person, reason or opinion), never something that was simply not mentioned. ` +
    `why is one short Turkish sentence stating the correct fact.` +
    personal(
      learner(data),
      `Where it fits naturally, let the dialogues use two or three of the words they keep forgetting, ` +
        `and now and then one of their weak grammar topics, without going above level ${lv}.`,
      false,
    );
  const batch = await ask(client, prompt, DialogueBatch);
  const dialogues = batch.dialogues.slice(0, n);
  if (dialogues.length === 0) return { dialogues: [] };

  const transcript = dialogues
    .map((d, i) => {
      const lines = d.lines.map((l) => `${l.who === 1 ? "B" : "A"}: ${l.t}`).join("\n");
      const qs = d.qs.map((q, k) => `  ${k}. ${q.s}`).join("\n");
      return `Dialogue ${i}:\n${lines}\nStatements:\n${qs}`;
    })
    .join("\n\n");
  const check = await ask(
    client,
    `For each statement below, answer only from what is said in its dialogue: "true", "false", or "unclear" ` +
      `if the dialogue does not settle it or it could be read both ways.\n\n${transcript}`,
    DialogueCheck,
  );
  const verdict = new Map(check.answers.map((a) => [`${a.dialogue}:${a.question}`, a.answer]));
  const kept = dialogues.filter((d, i) =>
    d.qs.every((q, k) => verdict.get(`${i}:${k}`) === (q.ok ? "true" : "false")),
  );
  logger.info("Listening dialogues", { level: lv, written: dialogues.length, kept: kept.length });
  return { dialogues: kept };
}

/** Corrected sentences the tutor should give a chance to use: the app's focus list plus the summary's mistakes. */
function mergeFocus(value: unknown, me: Learner | null): string[] {
  const own = Array.isArray(value) ? value.map((f) => line(f, 200)).filter(Boolean) : [];
  const seen = new Set<string>();
  return [...own, ...(me?.errors.map((e) => e.fixed) ?? [])]
    .filter((f) => {
      const k = f.toLowerCase().replace(/[^a-z0-9' ]/g, "").trim();
      if (!k || seen.has(k)) return false;
      seen.add(k);
      return true;
    })
    .slice(0, 5);
}

async function chat(client: Anthropic, data: Record<string, unknown>) {
  const L = target(data);
  const lv = level(data.level);
  const topic = text(data.topic, 100);
  const history = Array.isArray(data.history)
    ? data.history
        .slice(-16)
        .map((t) => (t ?? {}) as Record<string, unknown>)
        .map((t) => ({ who: t.who === "learner" ? "Learner" : "Tutor", text: text(t.text, 400) }))
        .filter((t) => t.text)
    : [];
  const transcript = history.length
    ? history.map((t) => `${t.who}: ${t.text}`).join("\n")
    : "(The conversation has not started yet.)";
  const lastIsLearner = history.length > 0 && history[history.length - 1].who === "Learner";
  const me = learner(data);
  const focus = mergeFocus(data.focus, me);
  const grammarTopic = text(data.grammar, 100);
  const memory =
    (focus.length
      ? `Earlier the learner made mistakes that were corrected to: ${focus.map((f) => `"${f}"`).join("; ")}. ` +
        `When it fits naturally, ask questions that give them a chance to use these correct forms, ` +
        `but never mention the old mistakes. `
      : "") +
    (grammarTopic
      ? `They are currently studying the grammar topic "${grammarTopic}"; now and then ask a question that invites it. `
      : "");
  const prompt =
    `You are a friendly ${L} conversation partner for a Turkish adult at CEFR level ${lv}. ` +
    `The learner is driving, so everything is spoken: keep it light and easy, never ask them to look ` +
    `at, read or write anything, and avoid stressful or emotional subjects. ` +
    (topic ? `Prefer the theme: ${topic}. ` : `Talk about everyday life: work, commuting, family, plans, hobbies. `) +
    `Use simple words for level ${lv} and at most two short sentences per reply, ending with one easy question. ` +
    memory +
    personal(
      me,
      `Use this to make the talk personal: now and then use one of the words they keep forgetting in your reply, ` +
        `so they hear it again, and steer toward their weak grammar topics. At most one such focus per reply, ` +
        `and never mention scores, lists or old mistakes.`,
      false,
    ) +
    `\n\n` +
    `Conversation so far:\n${transcript}\n\n` +
    (lastIsLearner
      ? `The learner's last line comes from speech recognition, so ignore missing punctuation, capital letters ` +
        `and obvious recognition mistakes. If it has a real grammar or word choice mistake, put the natural ` +
        `correct version in "fixed" and explain the main point in one short Turkish sentence in "note". ` +
        `Then put the natural Turkish meaning of the fixed sentence in "tr" and name the rule in two to four ` +
        `English words in "rule". If it is fine or only slightly unnatural, leave all four empty. Then write your reply.`
      : `Start the conversation: greet the learner in one short sentence and ask one easy question. ` +
        `Leave "fixed", "note", "tr" and "rule" empty.`);
  return ask(client, prompt, ChatTurn);
}

type Turn = { who: "Learner" | "Partner"; text: string };

function turns(value: unknown, max: number): Turn[] {
  return Array.isArray(value)
    ? value
        .slice(-max)
        .map((t) => (t ?? {}) as Record<string, unknown>)
        .map((t): Turn => ({ who: t.who === "learner" ? "Learner" : "Partner", text: text(t.text, 400) }))
        .filter((t) => t.text)
    : [];
}

function scene(data: Record<string, unknown>) {
  const role = text(data.role, 200);
  const setting = text(data.setting, 300);
  const goal = text(data.goal, 200);
  if (!role || !goal) throw new HttpsError("invalid-argument", "Scenario needs a role and a goal.");
  return { role, setting, goal };
}

async function scenario(client: Anthropic, data: Record<string, unknown>) {
  const L = target(data);
  const lv = level(data.level);
  const { role, setting, goal } = scene(data);
  const history = turns(data.history, 20);
  const done = Math.max(0, Number(data.turns) || 0);
  const max = Math.max(2, Math.min(12, Number(data.maxTurns) || 8));
  const transcript = history.length
    ? history.map((t) => `${t.who === "Learner" ? "Learner" : "You"}: ${t.text}`).join("\n")
    : "(The scene has not started yet.)";
  const lastIsLearner = history.length > 0 && history[history.length - 1].who === "Learner";
  const me = learner(data);
  const focus = mergeFocus(data.focus, me);
  const grammarTopic = text(data.grammar, 100);
  const memory =
    (focus.length
      ? `Earlier the learner made mistakes that were corrected to: ${focus.map((f) => `"${f}"`).join("; ")}. ` +
        `When it fits the scene, say things that give them a chance to use these correct forms, ` +
        `but never mention the old mistakes. `
      : "") +
    (grammarTopic ? `They are studying "${grammarTopic}"; invite it now and then if it fits. ` : "");
  const left = max - done;
  const pacing =
    left <= 1
      ? `This is the learner's last turn: whatever happened, close the scene politely in your reply. `
      : `The learner has about ${left} more turns, so move the scene along and do not drag it out. `;
  const prompt =
    `Role play for a Turkish adult learning ${L} at CEFR level ${lv}. They are driving, so everything is ` +
    `spoken: never ask them to look at, read or write anything.\n` +
    `You play: ${role}. Situation: ${setting}\n` +
    `The learner's goal (they know it): ${goal}.\n` +
    `Stay in character. Use simple words for level ${lv}, at most two short sentences per reply, and usually ` +
    `end with a question or a prompt so the learner knows what to say. Be realistic but helpful: let them reach ` +
    `the goal when they ask clearly, add at most one small complication. ` +
    pacing +
    memory +
    personal(
      me,
      `When it fits the scene, use one of the words they keep forgetting in your line or in the hint, and give ` +
        `chances to use their weak grammar topics. Never step out of character to mention them.`,
      false,
    ) +
    `\n\nScene so far:\n${transcript}\n\n` +
    (lastIsLearner
      ? `The learner's last line comes from speech recognition, so ignore missing punctuation, capital letters ` +
        `and obvious recognition mistakes. If it makes no sense at all, set "unclear" to true, leave the four ` +
        `correction fields empty and ask them in character to say it again. Otherwise, if it has a real grammar ` +
        `or word choice mistake, put the natural correct version in "fixed", explain the main point in one short ` +
        `Turkish sentence in "note", give the Turkish meaning of the fixed sentence in "tr" and name the rule in ` +
        `two to four English words in "rule"; if it is fine leave those four empty. Set "goalMet" to true only ` +
        `when the whole goal is now reached; then close the scene warmly in "reply" without a new question. ` +
        `Then write your reply and a "hint": one short sentence the learner could say next.`
      : `Start the scene in character with one or two short sentences that make the situation clear and invite ` +
        `the learner to speak. Leave the four correction fields empty, goalMet and unclear false, and give a "hint": ` +
        `one short sentence the learner could say first.`);
  return ask(client, prompt, ScenarioTurn);
}

async function scenarioEnd(client: Anthropic, data: Record<string, unknown>) {
  const L = target(data);
  const lv = level(data.level);
  const { role, setting, goal } = scene(data);
  const history = turns(data.history, 24);
  const fixes = Array.isArray(data.fixes) ? data.fixes.map((f) => text(f, 200)).filter(Boolean).slice(0, 8) : [];
  const transcript = history.map((t) => `${t.who}: ${t.text}`).join("\n") || "(nothing was said)";
  const prompt =
    `A Turkish adult at CEFR level ${lv} just did a spoken ${L} role play while driving. ` +
    `The partner played ${role}. Situation: ${setting} The learner's goal: ${goal}.\n\n` +
    `Transcript (the learner's lines come from speech recognition):\n${transcript}\n\n` +
    (fixes.length
      ? `Corrections already given during the scene: ${fixes.map((f) => `"${f}"`).join("; ")}.\n`
      : `No corrections were needed during the scene.\n`) +
    `Say in "reached" whether the goal was reached. Write "feedback" in Turkish, one or two short warm sentences ` +
    `to be spoken aloud: say clearly if the goal was reached, and one thing that went well. In "tips" pick at most ` +
    `two of the most useful corrections from the list above (fixed sentence and a short Turkish note); ` +
    `if the list is empty, give at most one natural sentence that would have been useful in this scene.` +
    personal(
      learner(data),
      `When choosing tips, prefer the ones that match their recent mistakes or weak grammar topics.`,
    );
  return ask(client, prompt, ScenarioEnd);
}

async function ask<T extends z.ZodType>(client: Anthropic, prompt: string, schema: T): Promise<z.infer<T>> {
  try {
    const response = await client.beta.messages.parse({
      model: MODEL,
      max_tokens: 16000,
      betas: ["server-side-fallback-2026-07-01"],
      fallbacks: "default",
      system: system(current.getStore()?.language ?? "English"),
      output_config: { effort: "low", format: betaZodOutputFormat(schema) },
      messages: [{ role: "user", content: prompt }],
    });
    record(response.model, response.usage.input_tokens, response.usage.output_tokens);
    if (response.stop_reason === "refusal") {
      throw new HttpsError("failed-precondition", "The model declined this request.");
    }
    if (response.parsed_output == null) {
      throw new HttpsError("internal", `No structured output (stop_reason: ${response.stop_reason}).`);
    }
    return response.parsed_output as z.infer<T>;
  } catch (err) {
    if (err instanceof HttpsError) throw err;
    if (err instanceof Anthropic.RateLimitError) {
      throw new HttpsError("resource-exhausted", "Claude rate limit, try again soon.");
    }
    if (err instanceof Anthropic.APIError) {
      logger.error("Claude API error", { status: err.status, message: err.message });
      throw new HttpsError("unavailable", `Claude API error ${err.status ?? ""}`.trim());
    }
    logger.error("Unexpected error", err);
    throw new HttpsError("internal", "Unexpected error.");
  }
}
