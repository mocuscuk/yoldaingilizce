package com.mocuscuk.yoldaingilizce.data

/**
 * Checks a dialogue before it joins the listening set: the right length for its level,
 * two speakers, three to five questions with both true and false answers, and nothing
 * that would sound odd when read aloud. AI dialogues that fail are dropped.
 */
object DialogueCheck {
    /** Allowed number of words for the whole dialogue at each level (about 30 to 60 seconds). */
    private val wordRange = mapOf(
        "A1" to 35..110,
        "A2" to 50..140,
        "B1" to 70..180,
        "B2" to 90..220,
        "C1" to 100..240,
    )

    private val badChars = Regex("[\\[\\]{}<>*#_|\\\\/@]")

    fun words(d: Dialogue): Int = d.lines.sumOf { line -> line.t.split(Regex("\\s+")).count { it.isNotBlank() } }

    fun isValid(d: Dialogue): Boolean {
        if (d.id.isBlank() || d.tr.isBlank() || d.lv !in LEVELS) return false
        if (d.lines.size !in 4..16) return false
        if (d.lines.any { it.t.isBlank() || it.t.length > 400 || it.who !in 0..1 || badChars.containsMatchIn(it.t) }) return false
        if (d.lines.map { it.who }.toSet().size < 2) return false
        val range = wordRange[d.lv] ?: return false
        if (words(d) !in range) return false
        if (d.qs.size !in 3..5) return false
        if (d.qs.any { it.s.isBlank() || it.s.length > 250 || it.at !in d.lines.indices || badChars.containsMatchIn(it.s) }) return false
        if (d.qs.none { it.ok } || d.qs.all { it.ok }) return false
        if (d.qs.map { it.s.trim().lowercase() }.toSet().size != d.qs.size) return false
        return true
    }
}
