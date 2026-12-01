package com.mocuscuk.yoldaingilizce.data

/**
 * A short picture of the learner, sent with every AI request so the tutor can tailor
 * what it says and writes. Only a few numbers and lists, never the full history.
 */
data class StudentSummary(
    val wordLevel: String,
    val grammarLevel: String,
    val listeningLevel: String,
    /** At most 3 skills, weakest first, e.g. "listening (40%)". */
    val weakSkills: List<String>,
    /** At most 3 grammar topic titles, weakest first. */
    val weakTopics: List<String>,
    /** The grammar topic being studied now, empty when unknown. */
    val currentTopic: String,
    /** At most 5 recent mistakes from the notebook, newest first. */
    val recentErrors: List<Error>,
    /** At most 10 words the learner keeps missing. */
    val hardWords: List<String>,
) {
    data class Error(val said: String, val fixed: String, val rule: String)

    /** The shape the Cloud Function reads. Plain maps and lists only, so Firebase can send it. */
    fun toPayload(): Map<String, Any> = mapOf(
        "levels" to mapOf("words" to wordLevel, "grammar" to grammarLevel, "listening" to listeningLevel),
        "weakSkills" to weakSkills,
        "weakTopics" to weakTopics,
        "currentTopic" to currentTopic,
        "errors" to recentErrors.map { mapOf("said" to it.said, "fixed" to it.fixed, "rule" to it.rule) },
        "hardWords" to hardWords,
    )

    companion object {
        const val MAX_SKILLS = 3
        const val MAX_TOPICS = 3
        const val MAX_ERRORS = 5
        const val MAX_WORDS = 10
        private const val MAX_TEXT = 160

        private val skillNames = mapOf(
            Skill.VOCAB to "vocabulary",
            Skill.GRAMMAR to "grammar",
            Skill.LISTENING to "listening",
            Skill.SPEAKING to "speaking Turkish sentences in the target language",
            Skill.COMMUNICATION to "conversation",
        )

        /**
         * Builds the summary. [topics] is the grammar ladder (for titles and the current topic).
         * Plain function, so it can be tested without Android.
         */
        fun build(p: Progress, memory: MemoryState, topics: List<GrammarTopic>): StudentSummary {
            val byId = topics.associateBy { it.id }
            return StudentSummary(
                wordLevel = p.level,
                grammarLevel = p.grammarLevelOrWord,
                listeningLevel = p.listeningLevelOrWord,
                weakSkills = weakSkills(p),
                weakTopics = weakTopics(p).mapNotNull { byId[it]?.title },
                currentTopic = byId[p.grammarTopicId]?.title.orEmpty(),
                recentErrors = ErrorBook.focus(memory, MAX_ERRORS).map {
                    Error(it.said.take(MAX_TEXT), it.fixed.take(MAX_TEXT), it.rule.take(40))
                },
                hardWords = hardWords(p.words),
            )
        }

        /** Skills with a score, weakest first; only those below 70% count as weak. */
        fun weakSkills(p: Progress): List<String> =
            Skill.entries
                .mapNotNull { s -> SkillScores.score(p.skillRecent, s)?.let { s to it } }
                .filter { it.second < 0.7 }
                .sortedBy { it.second }
                .take(MAX_SKILLS)
                .map { (s, score) -> "${skillNames[s]} (${(score * 100).toInt()}%)" }

        /**
         * Grammar topic ids, weakest first: mistakes count most, then topics the learner
         * was moved past while stuck, and topics a checkpoint exam found weak.
         */
        fun weakTopics(p: Progress): List<String> {
            val ids = p.grammarMistakes.keys + p.grammarWeak + p.grammarReview.keys
            return ids
                .map { id ->
                    id to 3 * (p.grammarMistakes[id] ?: 0) +
                        (if (id in p.grammarWeak) 4 else 0) +
                        (if (id in p.grammarReview) 4 else 0)
                }
                .filter { it.second > 0 }
                .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })
                .take(MAX_TOPICS)
                .map { it.first }
        }

        /**
         * Words missed at least once that are still in a low Leitner box,
         * the most often missed first.
         */
        fun hardWords(words: Map<String, WordState>): List<String> =
            words.entries
                .filter { (_, s) -> s.seen > s.right && s.box <= 1 }
                .sortedWith(
                    compareByDescending<Map.Entry<String, WordState>> { it.value.seen - it.value.right }
                        .thenBy { it.value.box }
                        .thenBy { it.key },
                )
                .take(MAX_WORDS)
                .map { it.key.take(60) }
    }
}
