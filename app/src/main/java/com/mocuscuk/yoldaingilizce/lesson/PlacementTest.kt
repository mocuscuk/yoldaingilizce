package com.mocuscuk.yoldaingilizce.lesson

import com.mocuscuk.yoldaingilizce.audio.Lang
import com.mocuscuk.yoldaingilizce.data.LEVELS

private const val QUESTIONS = 30

/** Right answers in a row needed to move one level up. One wrong answer moves one down. */
private const val CLIMB_STREAK = 3

/** A level counts as reached with at least this many questions asked on it... */
private const val PASS_MIN_ASKED = 3

/** ...and at least 3 of every 4 of them answered right. */
private const val PASS_RIGHT_OF_4 = 3

/**
 * One adaptive staircase: words (word meaning and listening) or grammar.
 * Starts at A2; 3 right in a row go up, a wrong answer goes down.
 */
private class Track {
    var level = 1
    private var streak = 0
    private val asked = IntArray(LEVELS.size)
    private val right = IntArray(LEVELS.size)

    fun record(correct: Boolean) {
        asked[level]++
        if (correct) {
            right[level]++
            streak++
            if (streak >= CLIMB_STREAK) {
                level = (level + 1).coerceAtMost(LEVELS.lastIndex)
                streak = 0
            }
        } else {
            level = (level - 1).coerceAtLeast(0)
            streak = 0
        }
    }

    /**
     * The highest level answered well enough: at least 3 questions, 75% right.
     * A level the learner only touched briefly at the end does not count, so the
     * result leans low rather than high. A1 when no level was passed.
     */
    fun result(): Int {
        for (l in LEVELS.indices.reversed()) {
            if (asked[l] >= PASS_MIN_ASKED && right[l] * 4 >= asked[l] * PASS_RIGHT_OF_4) return l
        }
        return 0
    }
}

/**
 * About fifteen minutes of adaptive three option questions. Words and grammar are measured
 * apart: word meaning and listening questions move the word level, "which sentence is correct"
 * questions move the grammar level. The word list starts from the word level, the grammar
 * ladder from the first topic of the grammar level.
 */
suspend fun LessonContext.placementTest() {
    show("Seviye tespiti", "Yaklaşık 15 dakika")
    tr("Seviye tespit testi. Otuz soru, yaklaşık on beş dakika sürecek. Kelime ve gramer seviyeni ayrı ayrı ölçeceğim.")
    tr("Soruların bir kısmında bir kelimenin anlamını, bir kısmında doğru cümleyi seçeceksin. Bazılarında da bir İngilizce cümle duyup Türkçe anlamını bulacaksın.")
    explainChoices()
    tr("Emin değilsen tahmin etme, bilmiyorum demek daha doğru sonuç verir. Başlıyoruz.")

    val words = Track()
    val grammar = Track()
    val usedWords = mutableSetOf<String>()
    val usedListening = mutableSetOf<String>()
    val usedTopics = mutableSetOf<String>()

    for (i in 0 until QUESTIONS) {
        val title = "Soru ${i + 1} / $QUESTIONS"
        // Word, grammar, listening, grammar: 15 grammar questions and 15 on words.
        when (i % 4) {
            0 -> wordChoice(LEVELS[words.level], usedWords, title)?.let { words.record(it) }
            2 -> listeningChoice(LEVELS[words.level], usedListening, title)
                ?.let { words.record(it) }
                ?: wordChoice(LEVELS[words.level], usedWords, title)?.let { words.record(it) }
            else -> grammarChoice(LEVELS[grammar.level], usedTopics, title)?.let { grammar.record(it) }
        }
        gap(300)
    }

    val wordLevel = LEVELS[words.result()]
    val grammarLevel = LEVELS[grammar.result()]
    val topicIndex = content.topics.indexOfFirst { it.lv == grammarLevel }.coerceAtLeast(0)
    store.update {
        it.copy(
            placementDone = true,
            level = wordLevel,
            grammarLevel = grammarLevel,
            grammarMixed = false,
            grammarReview = emptyMap(),
        ).onGrammarTopic(topicIndex, content.topics[topicIndex].id)
    }
    store.addXp(50)
    store.markActiveToday()
    show("Kelime $wordLevel · Gramer $grammarLevel", "Dersler bu seviyelerden başlayacak")
    if (wordLevel == grammarLevel) {
        tr("Test bitti. Kelime ve gramer seviyen aynı: $wordLevel. Dersler bu seviyeden başlayacak.")
    } else {
        tr("Test bitti. Kelime seviyen $wordLevel, gramer seviyen $grammarLevel.")
        tr("Kelimeler $wordLevel seviyesinden, gramer merdiveni $grammarLevel seviyesinin ilk konusundan başlayacak.")
    }
    tr("Gramer merdiveninde her on konuda bir kısa bir ara sınav olacak.")
}

/** "What does this word mean?" with three Turkish meanings. Null when there was nothing to ask. */
private suspend fun LessonContext.wordChoice(level: String, used: MutableSet<String>, title: String): Boolean? {
    val atLevel = content.wordsAt(level)
    val word = atLevel.filter { it.w !in used }.randomOrNull() ?: return null
    used.add(word.w)
    val others = atLevel.map { it.tr }.distinct().filter { it != word.tr && !it.equals(word.tr, ignoreCase = true) }
        .shuffled().take(2)
    if (others.size < 2) return null
    val options = (others + word.tr).shuffled()
    val answer = askChoice("$title · ${word.w}", options, Lang.TR) {
        say(word.w, Lang.EN, 0.9f, interruptible = true)
        tr("Anlamı ne?", interruptible = true)
    }
    val correct = answer is Choice.Picked && options[answer.index] == word.tr
    shortFeedback(correct, word.tr)
    return correct
}

/** Hear an English sentence and pick its Turkish meaning. */
private suspend fun LessonContext.listeningChoice(level: String, used: MutableSet<String>, title: String): Boolean? {
    val item = content.listeningAt(level).filter { it.en !in used }.randomOrNull() ?: return null
    used.add(item.en)
    val options = (item.wrong.take(2) + item.tr).shuffled()
    if (options.size < 3) return null
    val answer = askChoice("$title · Dinle", options, Lang.TR) {
        tr("Dinle.", interruptible = true)
        say(item.en, Lang.EN, 0.9f, interruptible = true)
        gap(300)
        say(item.en, Lang.EN, 0.9f, interruptible = true)
        tr("Ne demek?", interruptible = true)
    }
    val correct = answer is Choice.Picked && options[answer.index] == item.tr
    shortFeedback(correct, item.tr)
    return correct
}

/** "Which sentence is correct?" on a topic of this level not asked yet. */
private suspend fun LessonContext.grammarChoice(level: String, usedTopics: MutableSet<String>, title: String): Boolean? {
    val atLevel = content.topics.filter { it.lv == level }
    val topic = atLevel.filter { it.id !in usedTopics }.randomOrNull() ?: atLevel.randomOrNull() ?: return null
    usedTopics.add(topic.id)
    val (correct, right) = correctSentenceQuestion(topic, "$title · Gramer") ?: return null
    if (correct) {
        tr("Doğru.")
    } else {
        tr("Doğrusu:")
        say(right.s, Lang.EN, 0.9f)
    }
    return correct
}

private suspend fun LessonContext.shortFeedback(correct: Boolean, answer: String) {
    if (correct) tr("Doğru.") else tr("Doğrusu: $answer.")
}
