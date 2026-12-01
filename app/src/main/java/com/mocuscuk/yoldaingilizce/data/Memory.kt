package com.mocuscuk.yoldaingilizce.data

import kotlinx.serialization.Serializable

/** The five skills the app follows. Each answer is logged under one of them. */
@Serializable
enum class Skill { VOCAB, GRAMMAR, LISTENING, SPEAKING, COMMUNICATION }

/** One answer, kept as one line in events/YYYY-MM.jsonl. */
@Serializable
data class LearningEvent(
    /** Epoch millis. */
    val t: Long,
    val skill: Skill,
    /** "word", "grammar", "chat_turn", "scenario_turn", "scenario", "chat_fix", "error_recall", "error_judge". */
    val kind: String,
    /** The word, the sentence or the topic id. */
    val item: String,
    /** Null when there was no answer. */
    val ok: Boolean? = null,
    /** Grammar topic id or word theme, when there is one. */
    val topic: String = "",
    /** Code of the language being learned (see [Languages]); answers from before languages are English. */
    val lang: String = Languages.EN.code,
)

/** One sentence in the error notebook: what the learner said and how to say it right. */
@Serializable
data class ErrorEntry(
    /** Normalised corrected sentence, so the same mistake is kept only once. */
    val id: String,
    val said: String,
    val fixed: String,
    /** Short Turkish explanation from the tutor. */
    val note: String = "",
    /** Turkish meaning of the corrected sentence, for the "say it in English" question. */
    val tr: String = "",
    /** Short label of the rule, e.g. "past simple". */
    val rule: String = "",
    /** How many times this mistake was made. */
    val count: Int = 1,
    /** 0 to [ErrorBook.MASTERED]; each right answer moves it one box up. */
    val box: Int = 0,
    /** Epoch day when it should be asked again. */
    val due: Long = 0,
    val firstDay: Long = 0,
    val lastDay: Long = 0,
) {
    val mastered: Boolean get() = box >= ErrorBook.MASTERED
}

/** A grammar sentence answered wrongly, asked again after [wait] other questions. */
@Serializable
data class RetryEntry(val item: GrammarItem, val wait: Int)

/** Everything kept in memory.json. */
@Serializable
data class MemoryState(
    val version: Int = 1,
    val errors: List<ErrorEntry> = emptyList(),
    /** Grammar sentences waiting to be asked again. */
    val grammarRetry: List<RetryEntry> = emptyList(),
    /** Grammar sentences asked lately, so they are not repeated straight away. */
    val grammarRecent: List<String> = emptyList(),
    /** The last trips, oldest first. */
    val trips: List<TripSummary> = emptyList(),
    /** Role play scenarios played, by scenario id. */
    val scenarios: Map<String, ScenarioResult> = emptyMap(),
) {
    val openErrors: Int get() = errors.count { !it.mastered }
    val masteredErrors: Int get() = errors.count { it.mastered }
}

/** Rules of the error notebook. Plain functions, so they can be tested without Android. */
object ErrorBook {
    /** Days until the next question, by box. */
    val INTERVALS = longArrayOf(1, 1, 3, 7, 21)

    /** A sentence answered right in every box counts as learned. */
    val MASTERED = INTERVALS.size

    const val MAX_OPEN = 500
    const val MAX_MASTERED = 300
    const val MAX_TRIPS = 90
    const val MAX_RETRY = 30
    const val MAX_RECENT = 60

    /** Lower case letters and digits only, single spaces. "Yesterday, I went!" -> "yesterday i went". */
    fun normalize(s: String): String =
        s.lowercase().replace("’", "'").replace(Regex("[^a-z0-9' ]"), " ").replace(Regex("\\s+"), " ").trim()

    /** True when the two sentences only differ in punctuation or capitals. */
    fun same(a: String, b: String): Boolean = normalize(a) == normalize(b)

    /**
     * Adds a correction, or counts it again when the same corrected sentence is already there
     * (it then starts over from the first box). Returns the state unchanged when there is nothing to learn.
     */
    fun add(
        state: MemoryState,
        said: String,
        fixed: String,
        note: String,
        tr: String,
        rule: String,
        today: Long,
    ): MemoryState {
        val id = normalize(fixed)
        if (id.isEmpty() || said.isBlank() || same(said, fixed)) return state
        val old = state.errors.firstOrNull { it.id == id }
        val entry = if (old == null) {
            ErrorEntry(
                id = id, said = said.trim(), fixed = fixed.trim(), note = note.trim(), tr = tr.trim(), rule = rule.trim(),
                due = today + INTERVALS[0], firstDay = today, lastDay = today,
            )
        } else {
            old.copy(
                said = said.trim(),
                note = note.trim().ifEmpty { old.note },
                tr = tr.trim().ifEmpty { old.tr },
                rule = rule.trim().ifEmpty { old.rule },
                count = old.count + 1,
                box = 0,
                due = today + INTERVALS[0],
                lastDay = today,
            )
        }
        val rest = state.errors.filter { it.id != id }
        return state.copy(errors = trim(rest + entry))
    }

    /** Sentences due today or earlier, most often made and oldest due first. */
    fun due(state: MemoryState, today: Long, limit: Int): List<ErrorEntry> =
        state.errors.filter { !it.mastered && it.due <= today }
            .sortedWith(compareBy({ it.due }, { -it.count }, { it.box }))
            .take(limit)

    /** Right moves one box up, wrong back to the first box, no answer leaves the box and asks tomorrow. */
    fun grade(state: MemoryState, id: String, ok: Boolean?, today: Long): MemoryState {
        val updated = state.errors.map { e ->
            if (e.id != id) return@map e
            val box = when (ok) {
                true -> (e.box + 1).coerceAtMost(MASTERED)
                false -> 0
                null -> e.box
            }
            e.copy(box = box, due = today + INTERVALS[box.coerceAtMost(INTERVALS.lastIndex)], lastDay = today)
        }
        return state.copy(errors = updated)
    }

    fun remove(state: MemoryState, id: String): MemoryState = state.copy(errors = state.errors.filter { it.id != id })

    /** The most recent open mistakes, newest first: what the tutor may bring up again. */
    fun focus(state: MemoryState, limit: Int): List<ErrorEntry> =
        state.errors.filter { !it.mastered }.sortedByDescending { it.lastDay }.take(limit)

    /** Adds a trip, or replaces the one with the same id (a trip saved again after it went on). */
    fun saveTrip(state: MemoryState, trip: TripSummary): MemoryState {
        val rest = if (trip.id != 0L) state.trips.filter { it.id != trip.id } else state.trips
        return state.copy(trips = (rest + trip).takeLast(MAX_TRIPS))
    }

    /** Keeps the notebook small: drops the oldest learned and, if ever needed, the oldest open sentences. */
    private fun trim(errors: List<ErrorEntry>): List<ErrorEntry> {
        val open = errors.filter { !it.mastered }.sortedBy { it.lastDay }.takeLast(MAX_OPEN)
        val done = errors.filter { it.mastered }.sortedBy { it.lastDay }.takeLast(MAX_MASTERED)
        val keep = (open + done).map { it.id }.toHashSet()
        return errors.filter { it.id in keep }
    }
}
