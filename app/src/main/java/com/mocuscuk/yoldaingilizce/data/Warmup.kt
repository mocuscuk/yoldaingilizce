package com.mocuscuk.yoldaingilizce.data

/**
 * The warm-up stage: someone who starts a language from zero first studies only words and
 * 2-5 word phrases (warmup.json), taught before they are asked. Other skills open step by step
 * by how many words the learner has known at least once:
 *  - from the start: words, and saying known words from Turkish;
 *  - [GRAMMAR_AT] words: the grammar ladder;
 *  - [DONE_AT] words: the warm-up ends and listening, sentence building and role play open.
 * Learners placed above A1, or already past the first grammar topics, skip it.
 */
object Warmup {
    const val UNDECIDED = 0
    const val ACTIVE = 1
    const val DONE = 2

    const val GRAMMAR_AT = 100
    const val DONE_AT = 150

    /** New warm-up words per journey word round. */
    const val NEW_PER_ROUND = 4

    /** Words the learner knew at least once. */
    fun known(p: Progress): Int = p.words.values.count { it.right > 0 }

    /**
     * The warm-up state [p] should be in now. [topicIndex] is the learner's place on the grammar
     * ladder; [hasContent] is false for a language without warm-up words.
     */
    fun next(p: Progress, topicIndex: Int, hasContent: Boolean): Int = when {
        // No level yet (first drive, or a placement test in progress): decide later.
        !p.placementDone || p.placement != null -> p.warmup
        p.warmup == DONE -> DONE
        !hasContent -> DONE
        p.level != "A1" || p.grammarLevelOrWord != "A1" -> DONE
        known(p) >= DONE_AT -> DONE
        p.warmup == ACTIVE -> ACTIVE
        // A beginner who has not got far on the ladder yet.
        topicIndex <= 2 && !p.grammarMixed -> ACTIVE
        else -> DONE
    }

    /** True when the journey may play a block of [skill] for [p]. */
    fun allows(p: Progress, skill: Skill): Boolean {
        if (p.warmup != ACTIVE) return true
        return when (skill) {
            Skill.VOCAB, Skill.SPEAKING -> true
            Skill.GRAMMAR -> known(p) >= GRAMMAR_AT
            Skill.LISTENING, Skill.COMMUNICATION -> false
        }
    }
}
