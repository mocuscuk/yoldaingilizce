package com.mocuscuk.yoldaingilizce.lesson

import com.mocuscuk.yoldaingilizce.data.Mistake
import com.mocuscuk.yoldaingilizce.data.ProgressStore

/** How many mistakes the notebook keeps. */
private const val MAX_MISTAKES = 300

/**
 * Writes a mistake into the error notebook. [kind] is "word" or "build",
 * [prompt] is what was asked in Turkish, [said] what the learner said,
 * [correct] the right answer and [why] a short Turkish note.
 */
fun LessonContext.noteMistake(kind: String, prompt: String, said: String, correct: String, why: String, topic: String = "") {
    val entry = Mistake(kind, prompt, said, correct, why, topic, ProgressStore.today())
    store.update { p ->
        val rest = p.mistakes.filterNot { it.kind == kind && it.prompt == prompt }
        p.copy(mistakes = (rest + entry).takeLast(MAX_MISTAKES))
    }
}
