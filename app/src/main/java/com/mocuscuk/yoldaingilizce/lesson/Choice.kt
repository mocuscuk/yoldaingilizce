package com.mocuscuk.yoldaingilizce.lesson

import com.mocuscuk.yoldaingilizce.audio.Lang
import com.mocuscuk.yoldaingilizce.data.GrammarItem
import com.mocuscuk.yoldaingilizce.data.GrammarTopic

/** Pause after each option, so a press that comes a little late still picks it. */
private const val OPTION_WINDOW_MS = 1_400L

/** Waiting time after the last option, for a spoken "bir", "iki" or "üç". */
private const val ANSWER_WAIT_MS = 7_000L

private val NUMBER_WORDS = listOf("Bir", "İki", "Üç")

/** The outcome of a three option question. */
sealed interface Choice {
    data class Picked(val index: Int) : Choice
    /** "Bilmiyorum", the back button, or no answer at all. */
    data object DontKnow : Choice
}

/**
 * How to answer a three option question in the car, said once before a test.
 * The options are read one by one; pressing Next while (or right after) an option
 * is read picks it. With voice on, the driver can also say "bir", "iki" or "üç".
 */
suspend fun LessonContext.explainChoices() {
    tr("Her soruda üç seçenek duyacaksın. Doğru seçeneği duyunca hemen ileri tuşuna bas.")
    if (voiceOn) {
        tr("Ya da seçenekler bitince bir, iki ya da üç de. Tekrar dersen seçenekleri yeniden okurum.")
        tr("Bilmiyorsan geri tuşuna bas ya da bilmiyorum de.")
    } else {
        tr("Bilmiyorsan geri tuşuna bas. Hiçbirine basmazsan seçenekleri bir kez daha okurum.")
    }
}

/**
 * Asks one three option question. [prompt] says the question itself. The options are
 * read in [lang]; a press during an option's number counts for the option before it,
 * since the driver was still reacting to that one. Two rounds at most.
 */
suspend fun LessonContext.askChoice(
    title: String,
    options: List<String>,
    lang: Lang,
    prompt: suspend () -> Unit,
): Choice {
    require(options.size == 3)
    val shown = options.mapIndexed { i, o -> "${i + 1}) $o" }.joinToString("\n")
    acceptChoice = true
    try {
        repeat(2) { round ->
            clearInput()
            show(title, shown)
            if (round == 0) prompt() else tr("Seçenekleri tekrar okuyorum.")
            clearInput() // a press during the question itself does not pick anything
            for ((k, option) in options.withIndex()) {
                tr("${NUMBER_WORDS[k]}.", interruptible = true)
                if (hasPendingInput) {
                    val early = takeInput()
                    if (k > 0 && early == Input.NEXT) return Choice.Picked(k - 1)
                    if (early == Input.PREV) return Choice.DontKnow
                }
                if (lang == Lang.EN) say(option, Lang.EN, 0.9f, interruptible = true) else tr(option, interruptible = true)
                when (awaitButton(OPTION_WINDOW_MS)) {
                    Input.NEXT -> return Choice.Picked(k)
                    Input.PREV -> return Choice.DontKnow
                    else -> Unit
                }
            }
            if (voiceOn) tr("Hangisi?", interruptible = true)
            when (awaitInput(ANSWER_WAIT_MS)) {
                Input.ONE -> return Choice.Picked(0)
                Input.TWO -> return Choice.Picked(1)
                Input.THREE -> return Choice.Picked(2)
                Input.PREV -> return Choice.DontKnow
                else -> Unit // Next, "tekrar", "anlat" or silence: read the options again
            }
        }
        return Choice.DontKnow
    } finally {
        acceptChoice = false
        clearInput()
    }
}

/** One correct sentence and two wrong ones from [topic], shuffled, or null when there are too few. */
fun LessonContext.sentenceOptions(topic: GrammarTopic, avoid: Set<String> = emptySet()): Pair<GrammarItem, List<GrammarItem>>? {
    val items = content.itemsFor(topic.id)
    val right = items.filter { it.ok && it.s !in avoid }.ifEmpty { items.filter { it.ok } }.randomOrNull() ?: return null
    val wrong = items.filter { !it.ok && it.s !in avoid && it.fix != right.s }.shuffled().take(2)
    if (wrong.size < 2) return null
    return right to (wrong + right).shuffled()
}

/**
 * "Which sentence is correct?" on one grammar topic. Returns whether the answer was right
 * and the correct sentence, or null when the topic has too few sentences.
 */
suspend fun LessonContext.correctSentenceQuestion(
    topic: GrammarTopic,
    title: String,
    avoid: Set<String> = emptySet(),
): Pair<Boolean, GrammarItem>? {
    val (right, options) = sentenceOptions(topic, avoid) ?: return null
    val answer = askChoice(title, options.map { it.s }, Lang.EN) {
        tr("Hangi cümle doğru?", interruptible = true)
    }
    val correct = answer is Choice.Picked && options[answer.index] === right
    return correct to right
}
