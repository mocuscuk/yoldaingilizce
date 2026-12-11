package com.mocuscuk.yoldaingilizce.lesson

import com.mocuscuk.yoldaingilizce.data.Skill

/** [noteMistake] kind of a single word said wrongly. */
const val WORD_MISTAKE = "word"

/**
 * Writes a mistake into the error notebook, from any lesson. [prompt] is the Turkish
 * meaning (asked again later as "say it in English"), [said] what the learner said,
 * [correct] the right English, [why] a short Turkish explanation, [kind] a short label
 * such as "word", "build" or a grammar rule. Returns true when it was noted.
 */
fun LessonContext.noteMistake(
    kind: String,
    prompt: String,
    said: String,
    correct: String,
    why: String,
    topic: String = "",
): Boolean {
    val noted = memory.addFix(said = said, fixed = correct, note = why, tr = prompt, rule = kind)
    if (noted) {
        trip.newError()
        log(Skill.SPEAKING, "mistake_$kind", correct, ok = false, topic = topic)
    }
    return noted
}
