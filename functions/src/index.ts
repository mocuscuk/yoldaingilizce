/**
 * Yolda İngilizce: Claude proxy.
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

const ANTHROPIC_API_KEY = defineSecret("ANTHROPIC_API_KEY");
const ALLOWED_UIDS = defineString("ALLOWED_UIDS", {
  description: "Comma separated Firebase user ids that may use the tutor (shown in the app).",
});

const MODEL = "claude-opus-5-5";
const LEVELS = ["A1", "A2", "B1", "B2", "C1"] as const;

const WordBatch = z.object({
  words: z.array(
    z.object({
      w: z.string().describe("English word or short phrase"),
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
    .describe("The learner's last sentence rewritten as natural, correct English; empty if it was already fine"),
  note: z.string().describe("One short Turkish sentence explaining the main correction; empty when fixed is empty"),
  reply: z.string().describe("Your next spoken line in English: react briefly and ask one simple question"),
  tr: z.string().describe("Natural Turkish meaning of the fixed sentence; empty when fixed is empty"),
  rule: z
    .string()
    .describe("Two to four English words naming the rule behind the correction, like past simple; empty when fixed is empty"),
});

const BuildBatch = z.object({
  items: z.array(
    z.object({
      tr: z.string().describe("Natural Turkish sentence, 5 to 10 words"),
      en: z.string().describe("A natural English translation that uses the grammar topic"),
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
          s: z.string().describe("An English statement about the dialogue"),
          ok: z.boolean().describe("true if the statement is true according to the dialogue"),
          at: z.number().int().describe("0-based index of the line that shows the answer"),
          why: z.string().describe("One short Turkish sentence giving the correct fact from the dialogue"),
        }),
      ),
    }),
  ),
});

const BuildCheck = z.object({
  ok: z.boolean().describe("true if the learner's English says the same thing correctly"),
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

/** Rough length of a listening dialogue at each level, about 30 to 60 seconds of speech. */
const DIALOGUE_WORDS: Record<(typeof LEVELS)[number], string> = {
  A1: "50 to 80 words, very short and simple sentences",
  A2: "70 to 100 words, short everyday sentences",
  B1: "100 to 140 words, natural everyday English",
  B2: "120 to 170 words, natural speech with some idioms and longer turns",
  C1: "140 to 190 words, fully natural, fast-moving speech with idioms, opinions and implied meaning",
};

const ScenarioTurn = z.object({
  fixed: z
    .string()
    .describe("The learner's last sentence rewritten as natural, correct English; empty if it was already fine"),
  note: z.string().describe("One short Turkish sentence explaining the main correction; empty when fixed is empty"),
  tr: z.string().describe("Natural Turkish meaning of the fixed sentence; empty when fixed is empty"),
  rule: z
    .string()
    .describe("Two to four English words naming the rule behind the correction, like past simple; empty when fixed is empty"),
  reply: z.string().describe("Your next spoken line in character, in English, one or two short sentences"),
  hint: z
    .string()
    .describe("One short English sentence the learner could say next to move toward the goal, at their level"),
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
        fixed: z.string().describe("A correct English sentence the learner should remember"),
        note: z.string().describe("One short Turkish sentence explaining it"),
      }),
    )
    .describe("At most two of the most useful corrections; empty if there were none"),
});

const SYSTEM =
  "You write content for a Turkish adult learning English by listening while driving. " +
  "Everything will be read aloud by text-to-speech, so avoid symbols, brackets, abbreviations " +
  "and anything that only makes sense on screen. Keep sentences short, natural and everyday.";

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

    switch (data.task) {
      case "words":
        return { json: JSON.stringify(await words(client, data)) };
      case "grammar":
        return { json: JSON.stringify(await grammar(client, data)) };
      case "sentences":
        return { json: JSON.stringify(await sentences(client, data)) };
      case "check":
        return { json: JSON.stringify(await check(client, data)) };
      case "listening":
        return { json: JSON.stringify(await listening(client, data)) };
      case "chat":
        return { json: JSON.stringify(await chat(client, data)) };
      case "scenario":
        return { json: JSON.stringify(await scenario(client, data)) };
      case "scenario_end":
        return { json: JSON.stringify(await scenarioEnd(client, data)) };
      default:
        throw new HttpsError("invalid-argument", "Unknown task.");
    }
  },
);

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

async function words(client: Anthropic, data: Record<string, unknown>) {
  const lv = level(data.level);
  const n = count(data.count, 40);
  const exclude = Array.isArray(data.exclude)
    ? data.exclude.filter((w): w is string => typeof w === "string").slice(-1500)
    : [];
  const topic = text(data.topic, 100);
  const theme = topic
    ? `that are most useful for the theme "${topic}" (words, phrasal verbs or short set phrases), most useful first. `
    : `that belong to the 3000 most frequently used words of everyday English, most frequent first. `;
  const prompt =
    `List ${n} English words or common phrasal verbs at CEFR level ${lv} ` +
    theme +
    `Do not include any of these words the learner already has: ${exclude.join(", ")}.\n` +
    `For each give: w (the word), tr (its most common Turkish meaning, 1 to 3 words), ` +
    `ex (an example sentence of at most 10 words at level ${lv}, ` +
    `${topic ? `about ${topic}` : "useful in daily or office life"}), ` +
    `lv ("${lv}").`;
  return ask(client, prompt, WordBatch);
}

async function grammar(client: Anthropic, data: Record<string, unknown>) {
  const lv = level(data.level);
  const n = count(data.count, 20);
  const topic = text(data.topic);
  const topicTr = text(data.topicTr);
  const prompt =
    `Write ${n} short spoken English sentences that test the grammar topic "${topic}" ` +
    `(Turkish: ${topicTr}) at CEFR level ${lv}. The learner hears one sentence and says whether it is ` +
    `correct. Make about half of them correct and half contain exactly one typical mistake a Turkish ` +
    `speaker makes on this topic. Sentences at most 12 words, about work, commuting, family and daily life. ` +
    `For each give: s, ok, fix (the corrected sentence, empty if ok), ` +
    `why (one short Turkish sentence explaining the mistake, empty if ok).`;
  return ask(client, prompt, GrammarBatch);
}

async function sentences(client: Anthropic, data: Record<string, unknown>) {
  const lv = level(data.level);
  const n = count(data.count, 20);
  const topic = text(data.topic);
  const topicTr = text(data.topicTr);
  const exclude = Array.isArray(data.exclude)
    ? data.exclude.filter((s): s is string => typeof s === "string").slice(-60).map((s) => s.slice(0, 120))
    : [];
  const prompt =
    `Write ${n} short Turkish sentences for a Turkish adult at CEFR level ${lv} to say in English out loud ` +
    `while driving. Each sentence must practise the grammar topic "${topic}" (Turkish: ${topicTr}) and be ` +
    `5 to 10 words long, about work, commuting, family and daily life, with words at level ${lv} or easier. ` +
    `Use plain, natural Turkish that has one clear English translation. ` +
    (exclude.length ? `Do not repeat these: ${exclude.join(" | ")}.\n` : "") +
    `For each give: tr (the Turkish sentence) and en (the most natural English translation, using the topic).`;
  return ask(client, prompt, BuildBatch);
}

async function check(client: Anthropic, data: Record<string, unknown>) {
  const lv = level(data.level);
  const tr = text(data.tr, 300);
  const en = text(data.en, 300);
  const topic = text(data.topic);
  const said = Array.isArray(data.said)
    ? data.said.filter((s): s is string => typeof s === "string").slice(0, 3).map((s) => s.slice(0, 300))
    : [];
  const prompt =
    `A Turkish learner of English at CEFR level ${lv} heard this Turkish sentence and said it in English.\n` +
    `Turkish: ${tr}\n` +
    `One good answer: ${en}\n` +
    (topic ? `Grammar topic being practised: ${topic}\n` : "") +
    `What speech recognition heard (best guess first, the others are alternatives of the same speech):\n` +
    said.map((s, i) => `${i + 1}. ${s}`).join("\n") +
    `\n\nDecide if the learner's English correctly says the same thing. Any natural, correct wording counts, ` +
    `it does not have to match the good answer. Ignore punctuation, capital letters and obvious speech ` +
    `recognition slips (if any alternative is right, it is right). If it is wrong, put the learner's sentence ` +
    `corrected, staying as close to their words as possible, in "fixed", and explain the main mistake in one ` +
    `short, simple Turkish sentence in "note". If it is right, set ok to true and leave fixed and note empty.`;
  return ask(client, prompt, BuildCheck);
}

/**
 * Writes listening dialogues, then has a second, independent pass answer every statement
 * from the dialogue alone. Only dialogues where every answer matches are returned.
 */
async function listening(client: Anthropic, data: Record<string, unknown>) {
  const lv = level(data.level);
  const n = count(data.count, 4);
  const avoid = Array.isArray(data.avoid)
    ? data.avoid.filter((t): t is string => typeof t === "string").slice(-60).map((t) => t.slice(0, 60))
    : [];
  const prompt =
    `Write ${n} different two-person English dialogues for listening practice at CEFR level ${lv}. ` +
    `Each is ${DIALOGUE_WORDS[lv]} in total, 6 to 12 lines, speakers alternate between 0 and 1. ` +
    `Situations an adult meets at work, while travelling, shopping, at home, with friends or on the phone. ` +
    `Never use names that need spelling, numbers written as digits, symbols or anything that only makes sense on screen; ` +
    `write numbers and times as words. ` +
    (avoid.length ? `Choose situations different from these Turkish titles: ${avoid.join(", ")}. ` : "") +
    `For each dialogue give tr (a 2 to 4 word Turkish title), lines, and qs: exactly 4 short English statements ` +
    `about details in the dialogue, 2 true and 2 false, in mixed order, each clearly answerable from one line ` +
    `(give its 0-based index in at). False statements must change one detail heard in the dialogue (a time, place, ` +
    `person, reason or opinion), never something that was simply not mentioned. ` +
    `why is one short Turkish sentence stating the correct fact.`;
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

async function chat(client: Anthropic, data: Record<string, unknown>) {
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
  const focus = Array.isArray(data.focus)
    ? data.focus.map((f) => text(f, 200)).filter(Boolean).slice(0, 3)
    : [];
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
    `You are a friendly English conversation partner for a Turkish adult at CEFR level ${lv}. ` +
    `The learner is driving, so everything is spoken: keep it light and easy, never ask them to look ` +
    `at, read or write anything, and avoid stressful or emotional subjects. ` +
    (topic ? `Prefer the theme: ${topic}. ` : `Talk about everyday life: work, commuting, family, plans, hobbies. `) +
    `Use simple words for level ${lv} and at most two short sentences per reply, ending with one easy question. ` +
    memory +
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
  const lv = level(data.level);
  const { role, setting, goal } = scene(data);
  const history = turns(data.history, 20);
  const done = Math.max(0, Number(data.turns) || 0);
  const max = Math.max(2, Math.min(12, Number(data.maxTurns) || 8));
  const transcript = history.length
    ? history.map((t) => `${t.who === "Learner" ? "Learner" : "You"}: ${t.text}`).join("\n")
    : "(The scene has not started yet.)";
  const lastIsLearner = history.length > 0 && history[history.length - 1].who === "Learner";
  const focus = Array.isArray(data.focus)
    ? data.focus.map((f) => text(f, 200)).filter(Boolean).slice(0, 3)
    : [];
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
    `Role play for a Turkish adult learning English at CEFR level ${lv}. They are driving, so everything is ` +
    `spoken: never ask them to look at, read or write anything.\n` +
    `You play: ${role}. Situation: ${setting}\n` +
    `The learner's goal (they know it): ${goal}.\n` +
    `Stay in character. Use simple words for level ${lv}, at most two short sentences per reply, and usually ` +
    `end with a question or a prompt so the learner knows what to say. Be realistic but helpful: let them reach ` +
    `the goal when they ask clearly, add at most one small complication. ` +
    pacing +
    memory +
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
  const lv = level(data.level);
  const { role, setting, goal } = scene(data);
  const history = turns(data.history, 24);
  const fixes = Array.isArray(data.fixes) ? data.fixes.map((f) => text(f, 200)).filter(Boolean).slice(0, 8) : [];
  const transcript = history.map((t) => `${t.who}: ${t.text}`).join("\n") || "(nothing was said)";
  const prompt =
    `A Turkish adult at CEFR level ${lv} just did a spoken English role play while driving. ` +
    `The partner played ${role}. Situation: ${setting} The learner's goal: ${goal}.\n\n` +
    `Transcript (the learner's lines come from speech recognition):\n${transcript}\n\n` +
    (fixes.length
      ? `Corrections already given during the scene: ${fixes.map((f) => `"${f}"`).join("; ")}.\n`
      : `No corrections were needed during the scene.\n`) +
    `Say in "reached" whether the goal was reached. Write "feedback" in Turkish, one or two short warm sentences ` +
    `to be spoken aloud: say clearly if the goal was reached, and one thing that went well. In "tips" pick at most ` +
    `two of the most useful corrections from the list above (fixed sentence and a short Turkish note); ` +
    `if the list is empty, give at most one natural sentence that would have been useful in this scene.`;
  return ask(client, prompt, ScenarioEnd);
}

async function ask<T extends z.ZodType>(client: Anthropic, prompt: string, schema: T): Promise<z.infer<T>> {
  try {
    const response = await client.beta.messages.parse({
      model: MODEL,
      max_tokens: 16000,
      betas: ["server-side-fallback-2026-07-01"],
      fallbacks: "default",
      system: SYSTEM,
      output_config: { effort: "low", format: betaZodOutputFormat(schema) },
      messages: [{ role: "user", content: prompt }],
    });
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
