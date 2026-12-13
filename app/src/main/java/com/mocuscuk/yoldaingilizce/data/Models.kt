package com.mocuscuk.yoldaingilizce.data

import kotlinx.serialization.Serializable

/** CEFR levels, easiest first. */
val LEVELS = listOf("A1", "A2", "B1", "B2", "C1")

fun levelIndex(level: String): Int = LEVELS.indexOf(level).coerceAtLeast(0)

@Serializable
data class Word(
    val w: String,
    val tr: String,
    val ex: String,
    val lv: String,
    /** Theme id from [WORD_TOPICS], empty for general words. */
    val tp: String = "",
    /** Turkish of [ex]; only the warm-up words have it. */
    val ext: String = "",
)

/** A word theme the learner can pick. */
data class WordTopic(val id: String, val tr: String, val en: String)

val WORD_TOPICS: List<WordTopic> get() = listOf(
    WordTopic("business", "İş ${learning.poss}", "work, office and business"),
    WordTopic("travel", "Seyahat", "travel, hotels, airports and getting around"),
    WordTopic("daily", "Günlük konuşma", "everyday conversation, shopping, home and friends"),
)

fun wordTopic(id: String): WordTopic? = WORD_TOPICS.firstOrNull { it.id == id }

@Serializable
data class GrammarTopic(
    val id: String,
    val title: String,
    val tr: String,
    val lv: String,
    val tip: String,
    /** Spoken explanation, played when the learner first reaches the topic. */
    val intro: List<IntroLine> = emptyList(),
)

/** One line of a topic explanation: Turkish, or an English example when [en]. */
@Serializable
data class IntroLine(val t: String, val en: Boolean = false)

/**
 * The grammar ladder before it grew past 30 topics. Old progress files saved only the
 * position in this list, so it is used once to find the topic by id.
 */
val LEGACY_GRAMMAR_ORDER = listOf(
    "be_present", "present_simple", "do_does", "there_is", "articles", "can",
    "present_continuous", "past_be", "past_simple", "going_to", "comparatives", "superlatives",
    "countable", "present_perfect", "will_future", "perfect_vs_past", "first_conditional",
    "second_conditional", "passive", "modals_obligation", "relative_clauses", "used_to",
    "gerund_infinitive", "past_perfect", "third_conditional", "reported_speech", "wish",
    "inversion", "cleft", "mixed_conditional",
)

@Serializable
data class GrammarItem(
    val topic: String,
    val s: String,
    val ok: Boolean,
    val fix: String = "",
    val why: String = "",
)

@Serializable
data class GrammarFile(
    val topics: List<GrammarTopic>,
    val items: List<GrammarItem>,
)

/** A sentence to build: the learner hears [tr] and says it in English; [en] is one good answer. */
@Serializable
data class BuildItem(
    val topic: String,
    val tr: String,
    val en: String,
)

/** A listening question: an English sentence, its Turkish meaning and two close but wrong meanings. */
@Serializable
data class ListenItem(
    val lv: String,
    val en: String,
    val tr: String,
    val wrong: List<String>,
)

/** One adaptive staircase of the placement test (words or grammar), saved so the test can resume. */
@Serializable
data class PlacementTrack(
    val level: Int = 1,
    val streak: Int = 0,
    val asked: List<Int> = List(LEVELS.size) { 0 },
    val right: List<Int> = List(LEVELS.size) { 0 },
)

/** A placement test in progress. Saved after every question, cleared when the test ends. */
@Serializable
data class PlacementState(
    val next: Int = 0,
    val words: PlacementTrack = PlacementTrack(),
    val grammar: PlacementTrack = PlacementTrack(),
    val listenAsked: Int = 0,
    val listenRight: Int = 0,
    val unanswered: Int = 0,
    val saidTrue: Int = 0,
    val saidFalse: Int = 0,
    val used: List<String> = emptyList(),
)

/** One line of a listening dialogue. [who] is 0 or 1, the two speakers get different voices. */
@Serializable
data class DialogueLine(val who: Int = 0, val t: String)

/** A true/false statement about a dialogue. [at] is the line that holds the answer. */
@Serializable
data class DialogueQuestion(val s: String, val ok: Boolean, val at: Int = -1, val why: String = "")

/** A short spoken dialogue with comprehension questions, for the listening mode. */
@Serializable
data class Dialogue(
    val id: String,
    val lv: String,
    /** Short Turkish title of the situation, said before the dialogue. */
    val tr: String,
    val lines: List<DialogueLine>,
    val qs: List<DialogueQuestion>,
)

/** Leitner box for one word. due is an epoch day. */
@Serializable
data class WordState(
    val box: Int = 0,
    val due: Long = 0,
    val seen: Int = 0,
    val right: Int = 0,
)

@Serializable
data class Progress(
    /** Data format, see [Migrations]. 1 in files saved before the field existed. */
    val schema: Int = 1,
    val placementDone: Boolean = false,
    /** Word level from the placement test. Sets where the word list starts. */
    val level: String = "A1",
    /** Grammar level from the placement test; empty in files saved before it was measured apart. */
    val grammarLevel: String = "",
    /** Listening score of the last placement test, e.g. "7 / 10"; empty before one was taken. */
    val listeningScore: String = "",
    /** The placement test that was stopped midway (e.g. the drive ended), or null. */
    val placement: PlacementState? = null,
    val words: Map<String, WordState> = emptyMap(),
    /** Position on the ladder. Kept in step with [grammarTopicId], which wins when they differ. */
    val grammarTopic: Int = 0,
    /** Topic id on the ladder; empty in files saved before topics had ids in progress. */
    val grammarTopicId: String = "",
    /** Topics whose spoken explanation was already played. */
    val grammarIntros: Set<String> = emptySet(),
    /** Mistakes per topic id. Mixed review asks the weak topics more often. */
    val grammarMistakes: Map<String, Int> = emptyMap(),
    /** True after the last topic: grammar becomes a mixed review of all topics. */
    val grammarMixed: Boolean = false,
    /** Hashes of AI sentences already asked, so mixed review prefers new ones. */
    val grammarAsked: List<Int> = emptyList(),
    /** Old ladder rule (answers in a row). Only read once, to seed [grammarRecent]. */
    val grammarStreak: Int = 0,
    val grammarMiss: Int = 0,
    /** Results on the current topic, oldest first, at most the last 10. */
    val grammarRecent: List<Boolean> = emptyList(),
    /** Answers given on the current topic since reaching it. */
    val grammarTopicAnswers: Int = 0,
    /** Correct sentences the learner judged right on the current topic. */
    val grammarOkRight: Int = 0,
    /** Wrong sentences the learner spotted on the current topic. */
    val grammarBadRight: Int = 0,
    /** The explanation and extra examples were already replayed because the learner was stuck. */
    val grammarHelped: Boolean = false,
    /** Topics the learner moved past after getting stuck. Mixed review asks them more. */
    val grammarWeak: Set<String> = emptySet(),
    /** Ladder sections (0 = topics 1 to 10) whose checkpoint exam was already taken. */
    val grammarCheckpoints: Set<Int> = emptySet(),
    /**
     * Topics missed in a checkpoint exam, with how many right answers are still needed
     * to clear them. The ladder mixes in questions from these topics until they are cleared.
     */
    val grammarReview: Map<String, Int> = emptyMap(),
    /** Listening level, moved by the listening mode; empty means start from the word level. */
    val listeningLevel: String = "",
    /** Dialogue ids already played, oldest first. */
    val listeningHeard: List<String> = emptyList(),
    /** Scores (percent right) of the last dialogues at the current listening level, oldest first. */
    val listeningRecent: List<Int> = emptyList(),
    /** Dialogues answered poorly, played again later. */
    val listeningRetry: List<String> = emptyList(),
    val listeningAnswered: Int = 0,
    val listeningCorrect: Int = 0,
    val listeningHintDone: Boolean = false,
    val grammarAnswered: Int = 0,
    val grammarCorrect: Int = 0,
    val xp: Int = 0,
    /** Old daily streak, which went back to 1 after a missed day. No longer counted; only read once, to seed [usedDays]. */
    val streakDays: Int = 0,
    /** Last day (epoch day) the app was used, in any language. Shared. */
    val lastActiveDay: Long = -1,
    /** Days the app was used, in any language. Never goes back: a day without driving is simply not counted. Shared. */
    val usedDays: Int = 0,
    /** True once [usedDays] and every language's [languageDays] were filled from the event log. Shared. */
    val daysSeeded: Boolean = false,
    /** Days this language was studied ("İngilizcenin 4. günü"). Kept per language. */
    val languageDays: Int = 0,
    /** Last day (epoch day) this language was studied. Kept per language. */
    val languageLastDay: Long = -1,
    val slow: Boolean = false,
    /** Answer by voice ("biliyorum", "bilmiyorum", "tekrar") as well as buttons. */
    val voice: Boolean = true,
    val voiceHintDone: Boolean = false,
    /** How long a pause inside a spoken answer may be before the answer counts as finished. */
    val answerPauseMs: Int = 2_500,
    /** Listen with the car's hands-free or a Bluetooth headset microphone when one is connected. */
    val carMic: Boolean = true,
    /** Recognise answers in the learned language with Google's cloud recognition (needs the internet). */
    val cloudSpeech: Boolean = false,
    /** The "I say the Turkish, you say the English" hint was played. */
    val speakHintDone: Boolean = false,
    /** Word theme id, empty means mixed. */
    val wordTopic: String = "",
    /** Hashes of Turkish sentences already given to build, so new ones come first. */
    val buildAsked: List<Int> = emptyList(),
    /** The last finished trip, shown on the phone. */
    val lastTrip: TripSummary? = null,
    /** Recent right/wrong answers per skill (Skill name), at most [SkillScores.KEEP] each. Drives the journey plan. */
    val skillRecent: Map<String, List<Boolean>> = emptyMap(),
    /** True once [skillRecent] was filled from the event log (answers from before the scores existed). */
    val skillSeeded: Boolean = false,
    /** AI use per day, oldest first, for the credit meter. See [AiCredits]. */
    val aiUsage: List<AiDay> = emptyList(),
    /** Daily AI credits for conversation and role play; 0 means no limit. */
    val aiDailyLimit: Int = AiCredits.DEFAULT_LIMIT,
    /** Code of the language being learned (see [Languages]). Shared: kept in the top level progress.json. */
    val language: String = Languages.EN.code,
    /**
     * Warm-up stage of this language, see [Warmup]: [Warmup.UNDECIDED] until the learner has a
     * level, [Warmup.ACTIVE] for a beginner who studies only words and short phrases for now,
     * [Warmup.DONE] once it is over (or was never needed).
     */
    val warmup: Int = Warmup.UNDECIDED,
) {
    /**
     * This language's progress with everything shared by all languages taken from [from]:
     * XP, the days the app was used, the settings, the last trip, the AI credits and the chosen language.
     */
    fun withShared(from: Progress): Progress = copy(
        schema = from.schema,
        xp = from.xp,
        streakDays = from.streakDays,
        lastActiveDay = from.lastActiveDay,
        usedDays = from.usedDays,
        daysSeeded = from.daysSeeded,
        slow = from.slow,
        voice = from.voice,
        voiceHintDone = from.voiceHintDone,
        answerPauseMs = from.answerPauseMs,
        carMic = from.carMic,
        cloudSpeech = from.cloudSpeech,
        speakHintDone = from.speakHintDone,
        listeningHintDone = from.listeningHintDone,
        wordTopic = from.wordTopic,
        lastTrip = from.lastTrip,
        aiUsage = from.aiUsage,
        aiDailyLimit = from.aiDailyLimit,
        language = from.language,
    )

    /** Which day of using the app [today] is, counting today even before the first answer: "8. gün". */
    fun usedDayNumber(today: Long): Int = usedDays + if (lastActiveDay == today) 0 else 1

    /** Which day of studying this language [today] is, counting today: "İngilizcenin 4. günü". */
    fun languageDayNumber(today: Long): Int = languageDays + if (languageLastDay == today) 0 else 1

    /** Counts [today] as a day of using the app and of studying this language. Nothing is ever reset. */
    fun markActive(today: Long): Progress {
        var p = this
        if (p.lastActiveDay != today) p = p.copy(usedDays = p.usedDays + 1, lastActiveDay = today)
        if (p.languageLastDay != today) p = p.copy(languageDays = p.languageDays + 1, languageLastDay = today)
        return p
    }

    /** Fills this language's day count from the days it has answers on, never lowering it. */
    fun withLanguageDays(days: Set<Long>): Progress =
        if (days.isEmpty()) this
        else copy(languageDays = maxOf(languageDays, days.size), languageLastDay = maxOf(languageLastDay, days.max()))

    /** Grammar level for display; old saves had one level for both. */
    val grammarLevelOrWord: String get() = grammarLevel.ifEmpty { level }

    /** Listening level; until the listening mode has been used it follows the word level. */
    val listeningLevelOrWord: String get() = listeningLevel.ifEmpty { level }

    val learnedWords: Int get() = words.values.count { it.box >= 3 }

    /** Moves to another grammar topic and clears the per-topic counters. */
    fun onGrammarTopic(index: Int, id: String): Progress = copy(
        grammarTopic = index,
        grammarTopicId = id,
        grammarStreak = 0,
        grammarMiss = 0,
        grammarRecent = emptyList(),
        grammarTopicAnswers = 0,
        grammarOkRight = 0,
        grammarBadRight = 0,
        grammarHelped = false,
    )
    val seenWords: Int get() = words.size

    /**
     * "Sıfırdan başla": skips the placement test and starts learning from A1 and the first
     * grammar topic, as if the test had put the learner there. Learning progress (words,
     * ladder, checkpoints, listening, journey scores) is cleared; XP, the usage days, the
     * last trip and the settings are kept. The placement test stays available.
     */
    fun startFromZero(firstTopicId: String): Progress = Progress(
        schema = schema,
        placementDone = true,
        level = LEVELS.first(),
        grammarLevel = LEVELS.first(),
        grammarTopicId = firstTopicId,
        // Already "seeded": old answers in the event log must not refill the journey scores.
        skillSeeded = true,
        xp = xp,
        streakDays = streakDays,
        lastActiveDay = lastActiveDay,
        usedDays = usedDays,
        daysSeeded = daysSeeded,
        languageDays = languageDays,
        languageLastDay = languageLastDay,
        slow = slow,
        voice = voice,
        voiceHintDone = voiceHintDone,
        answerPauseMs = answerPauseMs,
        carMic = carMic,
        cloudSpeech = cloudSpeech,
        speakHintDone = speakHintDone,
        listeningHintDone = listeningHintDone,
        wordTopic = wordTopic,
        lastTrip = lastTrip,
        aiUsage = aiUsage,
        aiDailyLimit = aiDailyLimit,
        language = language,
    )
}

/** What happened during one drive. */
@Serializable
data class TripSummary(
    /** Wall clock millis when the trip started; 0 in trips saved before trips had ids. */
    val id: Long = 0,
    val day: Long = 0,
    val minutes: Int = 0,
    val words: Int = 0,
    val known: Int = 0,
    val newWords: Int = 0,
    val grammar: Int = 0,
    val grammarRight: Int = 0,
    val chatTurns: Int = 0,
    /** Turkish sentences said in English, and how many were right. */
    val built: Int = 0,
    val builtRight: Int = 0,
    val listening: Int = 0,
    val listeningRight: Int = 0,
    /** Role play scenarios finished on this trip, and how many reached their goal. */
    val scenarios: Int = 0,
    val scenariosReached: Int = 0,
    /** Mistakes written into the error notebook on this trip. */
    val newErrors: Int = 0,
    /** Error notebook sentences asked again, and how many of them were right. */
    val errorReview: Int = 0,
    val errorRight: Int = 0,
    val xp: Int = 0,
    /** Seconds spent per journey block kind (a Skill name, or "ERRORS" for the error notebook). */
    val seconds: Map<String, Int> = emptyMap(),
    /** False when the trip ended without the spoken summary (e.g. the car was turned off). */
    val spoken: Boolean = false,
) {
    val empty: Boolean get() = words == 0 && grammar == 0 && chatTurns == 0 && built == 0 &&
        errorReview == 0 && listening == 0 && scenarios == 0
}
