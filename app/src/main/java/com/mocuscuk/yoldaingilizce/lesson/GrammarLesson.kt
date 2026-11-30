package com.mocuscuk.yoldaingilizce.lesson

import com.mocuscuk.yoldaingilizce.audio.Lang
import com.mocuscuk.yoldaingilizce.data.GrammarItem
import com.mocuscuk.yoldaingilizce.data.GrammarTopic
import kotlinx.coroutines.launch
import java.util.Collections
import kotlin.random.Random

/** Correct answers in a row needed to climb one step. */
private const val CLIMB_AFTER = 4

/** Wrong answers in a row that take you one step down. */
private const val DROP_AFTER = 2

/** How many asked AI sentences are remembered across drives. */
private const val MAX_ASKED = 3000

/** In mixed review, ask for new AI sentences when a topic has fewer unseen ones than this. */
private const val FRESH_AI_MIN = 4

/** Sentences already asked in this app session, to avoid repeats. */
private val recentlyAsked = ArrayDeque<String>()

/** Topics with an AI request in flight, so the same topic is not requested twice at once. */
private val generating: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())

private enum class Move { UP, DOWN, FINISHED }

/**
 * Grammar. You hear a sentence and judge it: Next = correct, Previous = wrong.
 * On the ladder you climb after a streak and step back after misses. Each new topic
 * starts with a short spoken explanation. After the last topic, it becomes a mixed
 * review of all topics, asking the ones with the most mistakes more often.
 * When [explain] is true, the explanation is played even if it was heard before.
 */
suspend fun LessonContext.grammarRound(questions: Int = 8, explain: Boolean = false) {
    acceptExplain = true
    try {
        if (store.value.grammarMixed) mixedReview(questions, explain) else ladder(questions, explain)
    } finally {
        acceptExplain = false
    }
    store.markActiveToday()
}

fun LessonContext.currentTopic(): GrammarTopic = content.topics[content.topicIndex(store.value)]

private suspend fun LessonContext.ladder(questions: Int, explain: Boolean) {
    var topic = currentTopic()
    show("Gramer", topic.title)
    tr("Gramer merdiveni, ${content.topicIndex(store.value) + 1}. basamak. Konu: ${topic.tr}.")
    introduce(topic, force = explain)
    howToAnswer()

    var asked = 0
    while (asked < questions) {
        val item = nextLadderItem(topic) ?: run {
            tr("Bu konu için soru kalmadı.")
            return
        }
        val answer = ask(topic, item)
        asked++
        if (answer == null) {
            tr("Cevap gelmedi, geçiyorum.")
            continue
        }
        val correct = (answer == Input.NEXT) == item.ok
        feedback(item, correct)
        when (recordLadder(topic, correct)) {
            Move.UP -> {
                topic = currentTopic()
                show("Gramer", topic.title)
                tr("Harika, bir basamak yukarı çıktın. Yeni konu: ${topic.tr}.")
                introduce(topic)
            }
            Move.DOWN -> {
                topic = currentTopic()
                show("Gramer", topic.title)
                tr("Bir basamak geri dönelim: ${topic.tr}.")
                introduce(topic)
            }
            Move.FINISHED -> {
                show("Gramer", "Merdiven bitti 🎉")
                tr("Tebrikler! Gramer merdiveninin son basamağını da bitirdin.")
                tr(
                    "Bundan sonra karışık tekrar yapacağız. Bütün konulardan sorular gelecek, " +
                        "en çok hata yaptığın konular daha sık çıkacak ve yeni cümleler de üretilecek."
                )
                if (asked < questions) mixedReview(questions - asked, explain = false, greet = false)
                return
            }
            null -> Unit
        }
        gap(500)
    }
}

/** Mixed review of every topic, weighted towards the topics with the most mistakes. */
private suspend fun LessonContext.mixedReview(questions: Int, explain: Boolean, greet: Boolean = true) {
    show("Gramer", "Karışık tekrar")
    if (greet) {
        tr("Gramer karışık tekrar. Bütün konulardan sorular geliyor, en çok zorlandığın konular daha sık çıkacak.")
    }
    if (explain) {
        val weakest = weakestTopic()
        tr("En çok zorlandığın konuyu anlatayım: ${weakest.tr}.")
        introduce(weakest, force = true)
    }
    howToAnswer()

    var last: String? = null
    repeat(questions) {
        val topic = pickWeighted(avoid = last)
        last = topic.id
        val item = nextMixedItem(topic) ?: return@repeat
        val answer = ask(topic, item)
        if (answer == null) {
            tr("Cevap gelmedi, geçiyorum.")
            return@repeat
        }
        val correct = (answer == Input.NEXT) == item.ok
        feedback(item, correct)
        if (!correct) tr("Bu soru şu konudandı: ${topic.tr}.")
        recordMixed(topic, correct)
        gap(500)
    }
}

/** Plays the topic's spoken explanation the first time (or always, when [force]); otherwise the short tip. */
private suspend fun LessonContext.introduce(topic: GrammarTopic, force: Boolean = false) {
    if (force || topic.id !in store.value.grammarIntros) explainTopic(topic) else tr(topic.tip)
}

/** The spoken explanation. A button press skips the rest of it. */
suspend fun LessonContext.explainTopic(topic: GrammarTopic) {
    if (topic.intro.isEmpty()) {
        tr(topic.tip)
        return
    }
    show(topic.title, "Konu anlatımı")
    clearInput()
    val firstTimes = store.value.grammarIntros.size < 3
    if (firstTimes) tr("Önce kısa bir konu anlatımı. Geçmek istersen ileri tuşuna bas.", interruptible = true)
    var skipped = hasPendingInput
    if (!skipped) {
        for (line in topic.intro) {
            if (line.en) say(line.t, Lang.EN, 0.9f, interruptible = true) else tr(line.t, interruptible = true)
            if (hasPendingInput) {
                skipped = true
                break
            }
            gap(if (line.en) 450 else 250)
        }
    }
    clearInput()
    if (skipped) tr("Anlatımı geçiyorum.")
    store.update { it.copy(grammarIntros = it.grammarIntros + topic.id) }
    if (firstTimes && voiceOn) tr("Konu anlatımını tekrar dinlemek istersen, soru sırasında anlat demen yeterli.")
    show(topic.title, "")
}

private suspend fun LessonContext.howToAnswer() {
    if (store.value.grammarAnswered < 10) {
        tr(
            if (voiceOn) "Cümle doğruysa ileri tuşuna bas ya da doğru de. Yanlışsa geri tuşuna bas ya da yanlış de."
            else "Cümle doğruysa ileri, yanlışsa geri tuşuna bas."
        )
    }
}

/** Asks one sentence. Saying "anlat" plays the topic explanation and asks again. */
private suspend fun LessonContext.ask(topic: GrammarTopic, item: GrammarItem): Input? {
    repeat(3) {
        val answer = askSentence(topic, item)
        if (answer != Input.EXPLAIN) return answer
        explainTopic(topic)
        tr("Şimdi soruya dönelim.")
    }
    return null
}

private suspend fun LessonContext.askSentence(topic: GrammarTopic, item: GrammarItem): Input? {
    clearInput()
    show(topic.title, item.s)
    say(item.s, Lang.EN, 0.9f, interruptible = true)
    tr("Doğru mu?", interruptible = true)
    val again: suspend () -> Unit = {
        say(item.s, Lang.EN, 0.8f)
        tr("Doğru mu?")
    }
    awaitAnswer(9_000, again)?.let { return it }
    say(item.s, Lang.EN, 0.8f, interruptible = true)
    return awaitAnswer(9_000, again)
}

private suspend fun LessonContext.feedback(item: GrammarItem, correct: Boolean) {
    trip.grammar(correct)
    if (correct) {
        store.addXp(10)
        tr("Doğru!")
        if (!item.ok && item.fix.isNotBlank()) {
            tr("Düzeltilmiş hali:")
            say(item.fix, Lang.EN, 0.9f)
        }
    } else {
        store.addXp(2)
        if (item.ok) {
            tr("Maalesef, bu cümle doğruydu.")
            say(item.s, Lang.EN, 0.9f)
        } else {
            tr("Maalesef, bu cümlede hata vardı. Doğrusu:")
            say(item.fix, Lang.EN, 0.9f)
            if (item.why.isNotBlank()) tr(item.why)
        }
    }
}

/** Updates the ladder and the mistake count. */
private fun LessonContext.recordLadder(topic: GrammarTopic, correct: Boolean): Move? {
    var moved: Move? = null
    val topics = content.topics
    val last = topics.lastIndex
    store.update { p ->
        moved = null
        var streak = if (correct) p.grammarStreak + 1 else 0
        var miss = if (correct) 0 else p.grammarMiss + 1
        var index = content.topicIndex(p)
        var mixed = p.grammarMixed
        if (streak >= CLIMB_AFTER && index < last) {
            index++; streak = 0; miss = 0; moved = Move.UP
        } else if (streak >= CLIMB_AFTER) {
            streak = 0; miss = 0; mixed = true; moved = Move.FINISHED
        } else if (miss >= DROP_AFTER && index > 0) {
            index--; streak = 0; miss = 0; moved = Move.DOWN
        }
        p.copy(
            grammarTopic = index,
            grammarTopicId = topics[index].id,
            grammarStreak = streak,
            grammarMiss = miss,
            grammarMixed = mixed,
            grammarMistakes = if (correct) p.grammarMistakes else p.grammarMistakes.bump(topic.id, +1),
            grammarAnswered = p.grammarAnswered + 1,
            grammarCorrect = p.grammarCorrect + if (correct) 1 else 0,
        )
    }
    return moved
}

/** In mixed review a mistake raises the topic's weight, a correct answer lowers it. */
private fun LessonContext.recordMixed(topic: GrammarTopic, correct: Boolean) {
    store.update { p ->
        p.copy(
            grammarMistakes = p.grammarMistakes.bump(topic.id, if (correct) -1 else +1),
            grammarAnswered = p.grammarAnswered + 1,
            grammarCorrect = p.grammarCorrect + if (correct) 1 else 0,
        )
    }
}

private fun Map<String, Int>.bump(id: String, by: Int): Map<String, Int> {
    val n = ((this[id] ?: 0) + by).coerceIn(0, 50)
    return if (n == 0) this - id else this + (id to n)
}

private fun LessonContext.weight(topic: GrammarTopic): Int = 1 + 3 * (store.value.grammarMistakes[topic.id] ?: 0)

private fun LessonContext.pickWeighted(avoid: String?): GrammarTopic {
    val pool = content.topics.filter { it.id != avoid }.ifEmpty { content.topics }
    val total = pool.sumOf { weight(it) }
    var r = Random.nextInt(total)
    for (t in pool) {
        r -= weight(t)
        if (r < 0) return t
    }
    return pool.last()
}

/** The topic with the most mistakes, or a random one when there are none. */
private fun LessonContext.weakestTopic(): GrammarTopic {
    val mistakes = store.value.grammarMistakes
    val id = mistakes.maxByOrNull { it.value }?.key
    return id?.let { content.topicById(it) } ?: content.topics.random()
}

private suspend fun LessonContext.nextLadderItem(topic: GrammarTopic): GrammarItem? {
    var fresh = content.itemsFor(topic.id).filter { it.s !in recentlyAsked }
    if (fresh.size < 3 && ai.configured) {
        quietly { content.expandGrammar(ai, topic) }
        fresh = content.itemsFor(topic.id).filter { it.s !in recentlyAsked }
    }
    val item = fresh.randomOrNull() ?: content.itemsFor(topic.id).randomOrNull() ?: return null
    remember(item)
    return item
}

/**
 * Mixed review prefers AI sentences never asked before, and asks for more in the
 * background when a topic runs low. The bundled sentences fill in meanwhile.
 */
private fun LessonContext.nextMixedItem(topic: GrammarTopic): GrammarItem? {
    val freshAi = unseenAi(topic)
    if (freshAi.size < FRESH_AI_MIN) requestMore(topic)
    val seeds = content.itemsFor(topic.id).filter { it.s !in recentlyAsked }
    val pool = when {
        freshAi.isNotEmpty() && (seeds.isEmpty() || Random.nextInt(10) < 7) -> freshAi
        seeds.isNotEmpty() -> seeds
        else -> content.itemsFor(topic.id)
    }
    val item = pool.randomOrNull() ?: return null
    remember(item)
    if (item in freshAi) {
        val h = item.s.hashCode()
        store.update { it.copy(grammarAsked = (it.grammarAsked + h).takeLast(MAX_ASKED)) }
    }
    return item
}

private fun LessonContext.unseenAi(topic: GrammarTopic): List<GrammarItem> {
    val asked = store.value.grammarAsked.toHashSet()
    return content.aiItemsFor(topic.id).filter { it.s.hashCode() !in asked && it.s !in recentlyAsked }
}

private fun LessonContext.requestMore(topic: GrammarTopic) {
    if (!ai.configured || !generating.add(topic.id)) return
    scope.launch {
        try {
            quietly { content.expandGrammar(ai, topic, count = 10) }
        } finally {
            generating.remove(topic.id)
        }
    }
}

private fun remember(item: GrammarItem) {
    recentlyAsked.addLast(item.s)
    while (recentlyAsked.size > 60) recentlyAsked.removeFirst()
}

/** Background top-up while there is signal: the ladder topic, or in mixed review the weakest topics. */
suspend fun LessonContext.prefetchGrammar() {
    if (!store.value.grammarMixed) {
        val topic = currentTopic()
        if (content.itemsFor(topic.id).size < 20) content.expandGrammar(ai, topic)
        return
    }
    val weakest = store.value.grammarMistakes.entries.sortedByDescending { it.value }.take(2)
        .mapNotNull { content.topicById(it.key) }
    for (topic in weakest.ifEmpty { listOf(content.topics.random()) }) {
        if (unseenAi(topic).size < FRESH_AI_MIN * 2) quietly { content.expandGrammar(ai, topic) }
    }
}
