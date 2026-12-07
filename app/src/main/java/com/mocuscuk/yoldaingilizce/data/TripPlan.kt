package com.mocuscuk.yoldaingilizce.data

import kotlin.random.Random

/**
 * Success score per skill: the share of right answers among the last [KEEP] answers.
 * Plain functions on [Progress.skillRecent], so they can be tested without Android.
 */
object SkillScores {
    /** Answers kept per skill. */
    const val KEEP = 30

    /** Below this many answers a skill has no score yet. */
    const val MIN = 4

    /** Score used for skills without enough answers: in the middle, so they still come up. */
    const val UNKNOWN = 0.5

    /**
     * Right answers you get by guessing. Grammar and listening are mostly true/false
     * questions, so 50% right there means about nothing is known yet.
     */
    private fun chance(skill: Skill): Double = when (skill) {
        Skill.GRAMMAR, Skill.LISTENING -> 0.5
        else -> 0.0
    }

    /** Adds one answer to the skill's recent results, keeping the last [KEEP]. */
    fun add(recent: Map<String, List<Boolean>>, skill: Skill, ok: Boolean): Map<String, List<Boolean>> =
        recent + (skill.name to ((recent[skill.name].orEmpty()) + ok).takeLast(KEEP))

    /** 0 (weak) to 1 (strong), or null when there are fewer than [MIN] answers. */
    fun score(recent: Map<String, List<Boolean>>, skill: Skill): Double? {
        val r = recent[skill.name].orEmpty()
        if (r.size < MIN) return null
        val p = r.count { it }.toDouble() / r.size
        val c = chance(skill)
        return ((p - c) / (1 - c)).coerceIn(0.0, 1.0)
    }

    /** Which logged answers count towards the scores. Notes of mistakes are not answers. */
    fun counts(kind: String): Boolean = !kind.startsWith("mistake_")

    /** Builds the recent results from the event log, oldest event first. */
    fun fromEvents(events: List<LearningEvent>): Map<String, List<Boolean>> {
        var out = emptyMap<String, List<Boolean>>()
        for (e in events) {
            val ok = e.ok ?: continue
            if (!counts(e.kind)) continue
            out = add(out, e.skill, ok)
        }
        return out
    }
}

/**
 * Picks the next block of the journey. Weak skills get a higher chance, but every
 * skill keeps a share and none waits longer than two full turns of the others.
 */
object TripPlan {
    /**
     * Every skill keeps at least this weight, however strong it is. With 0.5 the weakest skill
     * comes about three times as often as the strongest (it was five times with 0.25, which felt
     * like the same weak skill again and again).
     */
    const val FLOOR = 0.5

    /** The chance weight of a skill: higher when the score is lower. */
    fun weight(score: Double?): Double = FLOOR + (1 - (score ?: SkillScores.UNKNOWN))

    /** How much weaker the weekly report's focus skill counts: it comes first and more often. */
    const val FOCUS_FACTOR = 0.5

    /** The scores with this week's [focus] skill made weaker, so the journey gives it more room. */
    fun withFocus(scores: Map<Skill, Double?>, focus: Skill?): Map<Skill, Double?> =
        if (focus == null) scores else scores + (focus to (scores[focus] ?: SkillScores.UNKNOWN) * FOCUS_FACTOR)

    /** The skill with the lowest score; unknown skills count as [SkillScores.UNKNOWN]. */
    fun weakest(skills: List<Skill>, scores: Map<Skill, Double?>): Skill? =
        skills.minByOrNull { scores[it] ?: SkillScores.UNKNOWN }

    /**
     * The next skill. [history] is the skills of the blocks played so far on this trip, oldest first.
     *  - The first block goes to the weakest skill.
     *  - A skill not played in the last `2 * skills.size` blocks comes now, so none is left out.
     *  - Otherwise a weighted draw, never the same skill twice in a row.
     */
    fun next(skills: List<Skill>, scores: Map<Skill, Double?>, history: List<Skill>, random: Random = Random): Skill? {
        if (skills.isEmpty()) return null
        if (history.isEmpty()) return weakest(skills, scores)
        val window = 2 * skills.size
        if (history.size >= window) {
            val recent = history.takeLast(window).toSet()
            skills.filter { it !in recent }
                .minByOrNull { s -> history.lastIndexOf(s) }
                ?.let { return it }
        }
        val pool = skills.filter { it != history.last() }.ifEmpty { skills }
        val weights = pool.map { weight(scores[it]) }
        var r = random.nextDouble() * weights.sum()
        for ((i, s) in pool.withIndex()) {
            r -= weights[i]
            if (r < 0) return s
        }
        return pool.last()
    }
}
