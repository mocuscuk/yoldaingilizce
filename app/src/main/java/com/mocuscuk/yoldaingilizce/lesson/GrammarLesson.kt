package com.mocuscuk.yoldaingilizce.lesson

import com.mocuscuk.yoldaingilizce.audio.Lang
import com.mocuscuk.yoldaingilizce.data.GrammarItem
import com.mocuscuk.yoldaingilizce.data.GrammarTopic
import com.mocuscuk.yoldaingilizce.data.RetryEntry
import com.mocuscuk.yoldaingilizce.data.Skill
import kotlinx.coroutines.launch
import java.util.Collections
import kotlin.random.Random

/** Climb when at least [CLIMB_RIGHT] of the last [CLIMB_WINDOW] answers on the topic are right... */
private const val CLIMB_WINDOW = 10
private const val CLIMB_RIGHT = 8

/** ...and at least this many correct sentences and this many wrong sentences were judged right. */
private const val CLIMB_EACH_KIND = 3

/** Step down when only [DROP_RIGHT] or fewer of the last [DROP_WINDOW] answers are right. */
private const val DROP_WINDOW = 6
private const val DROP_RIGHT = 2

/** After this many answers on one topic without climbing: replay the explanation with examples. */
private const val HELP_AFTER = 20

/** After this many: mark the topic weak and move on. */
private const val PASS_AFTER = 30

/** A sentence answered wrongly comes back after this many other questions. */
private const val RETRY_AFTER = 3

/** How many asked AI sentences are remembered across drives. */
private const val MAX_ASKED = 3000

/** In mixed review, ask for new AI sentences when a topic has fewer unseen ones than this. */
private const val FRESH_AI_MIN = 4

/** A checkpoint exam after every this many ladder topics. */
private const val SECTION = 10

/** Right answers out of the section's questions needed to pass a checkpoint (8 of 10). */
private const val CHECKPOINT_PASS_PERCENT = 80

/** A topic missed in a checkpoint needs this many right answers in review questions to clear. */
private const val REVIEW_RIGHT = 3

/** On the ladder, every this many questions one comes from a topic missed in a checkpoint. */
private const val REVIEW_EVERY = 4

/** Sentences already asked in this app session, to avoid repeats. */
private val recentlyAsked = ArrayDeque<String>()

/** Topics with an AI request in flight, so the same topic is not requested twice at once. */
private val generating: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())

/** Sentences answered wrongly, each with the number of questions still to wait. */
private val retryQueue = mutableListOf<Pair<GrammarItem, Int>>()

/** After the app was closed: the retry queue and recent sentences come back from memory.json. */
private fun LessonContext.restoreGrammarQueue() {
    if (retryQueue.isNotEmpty() || recentlyAsked.isNotEmpty()) return
    val m = memory.value
    m.grammarRetry.forEach { retryQueue.add(it.item to it.wait) }
    m.grammarRecent.forEach { recentlyAsked.addLast(it) }
}

/** Keeps the retry queue and recent sentences in memory.json, so closing the app loses nothing. */
private fun LessonContext.saveGrammarQueue() {
    val retry = retryQueue.takeLast(30).map { RetryEntry(it.first, it.second) }
    val recent = recentlyAsked.toList().takeLast(60)
    memory.update { it.copy(grammarRetry = retry, grammarRecent = recent) }
}

private enum class Move { UP, DOWN, FINISHED, HELP, PASSED, PASSED_LAST }

/**
 * Grammar. You hear a sentence and judge it: Next = correct, Previous = wrong.
 * On the ladder you climb after a streak and step back after misses. Each new topic
 * starts with a short spoken explanation. After the last topic, it becomes a mixed
 * review of all topics, asking the ones with the most mistakes more often.
 * When [explain] is true, the explanation is played even if it was heard before.
 */
suspend fun LessonContext.grammarRound(questions: Int = 8, explain: Boolean = false) {
    acceptExplain = true
    restoreGrammarQueue()
    try {
        if (store.value.grammarMixed) mixedReview(questions, explain) else ladder(questions, explain)
    } finally {
        acceptExplain = false
        saveGrammarQueue()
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
        if (asked % REVIEW_EVERY == REVIEW_EVERY - 1) {
            val review = reviewTopic(avoid = topic.id)
            if (review != null) {
                reviewQuestion(review)
                asked++
                show("Gramer", topic.title)
                gap(500)
                continue
            }
        }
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
        tickRetries()
        if (!correct) retryQueue.add(item to RETRY_AFTER)
        saveGrammarQueue()
        val before = content.topicIndex(store.value)
        val move = recordLadder(topic, item, correct)
        when (move) {
            Move.UP, Move.PASSED -> checkpointIfDue(before, finishedLadder = false)
            Move.FINISHED, Move.PASSED_LAST -> checkpointIfDue(before, finishedLadder = true)
            else -> Unit
        }
        when (move) {
            Move.HELP -> {
                tr("Bu konuda biraz zorlanıyorsun, hiç sorun değil. Konuyu bir kez daha anlatayım ve birkaç örneğe birlikte bakalım.")
                explainTopic(topic)
                workedExamples(topic)
                tr("Şimdi sorulara devam.")
            }
            Move.PASSED, Move.PASSED_LAST -> {
                tr(
                    "Bu konuda epey zaman geçirdik. ${topic.tr} konusunu zayıf konu olarak işaretliyorum. " +
                        "Bir sonraki konuya geçiyoruz, bu konu da karışık tekrarda daha sık karşına çıkacak."
                )
                retryQueue.clear()
                if (store.value.grammarMixed) {
                    show("Gramer", "Merdiven bitti 🎉")
                    tr("Gramer merdiveninin sonuna geldin. Bundan sonra karışık tekrar yapacağız.")
                    if (asked < questions) mixedReview(questions - asked, explain = false, greet = false)
                    return
                }
                topic = currentTopic()
                show("Gramer", topic.title)
                tr("Yeni konu: ${topic.tr}.")
                introduce(topic)
            }
            Move.UP -> {
                retryQueue.clear()
                topic = currentTopic()
                show("Gramer", topic.title)
                tr("Harika, bir basamak yukarı çıktın. Yeni konu: ${topic.tr}.")
                introduce(topic)
            }
            Move.DOWN -> {
                retryQueue.clear()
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
    log(Skill.GRAMMAR, "grammar", item.s, correct, item.topic)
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

/**
 * Updates the ladder. Climbing needs at least 8 of the last 10 answers right, with at least
 * 3 correct and 3 wrong sentences judged right, so pressing one button all the time never
 * climbs. Two or fewer right in the last 6 steps down. A learner stuck for 20 answers hears
 * the explanation again; after 30 the topic is marked weak and the ladder moves on.
 */
private fun LessonContext.recordLadder(topic: GrammarTopic, item: GrammarItem, correct: Boolean): Move? {
    var moved: Move? = null
    val topics = content.topics
    val last = topics.lastIndex
    store.update { p0 ->
        moved = null
        val base = p0.copy(
            grammarMistakes = if (correct) p0.grammarMistakes else p0.grammarMistakes.bump(topic.id, +1),
            grammarAnswered = p0.grammarAnswered + 1,
            grammarCorrect = p0.grammarCorrect + if (correct) 1 else 0,
        )
        val recent = (p0.grammarRecent + correct).takeLast(CLIMB_WINDOW)
        val answers = p0.grammarTopicAnswers + 1
        val okRight = p0.grammarOkRight + if (correct && item.ok) 1 else 0
        val badRight = p0.grammarBadRight + if (correct && !item.ok) 1 else 0
        val index = content.topicIndex(p0)
        val canClimb = recent.size >= CLIMB_WINDOW && recent.count { it } >= CLIMB_RIGHT &&
            okRight >= CLIMB_EACH_KIND && badRight >= CLIMB_EACH_KIND
        val lastSix = recent.takeLast(DROP_WINDOW)
        val shouldDrop = lastSix.size >= DROP_WINDOW && lastSix.count { it } <= DROP_RIGHT
        when {
            canClimb && index < last -> {
                moved = Move.UP
                base.onGrammarTopic(index + 1, topics[index + 1].id)
            }
            canClimb -> {
                moved = Move.FINISHED
                base.onGrammarTopic(index, topics[index].id).copy(grammarMixed = true)
            }
            answers >= PASS_AFTER -> {
                val weak = base.grammarWeak + topic.id
                if (index < last) {
                    moved = Move.PASSED
                    base.onGrammarTopic(index + 1, topics[index + 1].id).copy(grammarWeak = weak)
                } else {
                    moved = Move.PASSED_LAST
                    base.onGrammarTopic(index, topics[index].id).copy(grammarWeak = weak, grammarMixed = true)
                }
            }
            shouldDrop && index > 0 -> {
                moved = Move.DOWN
                base.onGrammarTopic(index - 1, topics[index - 1].id)
            }
            else -> {
                val help = answers >= HELP_AFTER && !p0.grammarHelped
                if (help) moved = Move.HELP
                // After a step down, a fresh window avoids dropping again straight away.
                base.copy(
                    grammarRecent = if (shouldDrop) emptyList() else recent,
                    grammarTopicAnswers = answers,
                    grammarOkRight = okRight,
                    grammarBadRight = badRight,
                    grammarHelped = p0.grammarHelped || help,
                )
            }
        }
    }
    return moved
}

/** Counts down the wait of each sentence that was answered wrongly. */
private fun tickRetries() {
    for (i in retryQueue.indices) retryQueue[i] = retryQueue[i].first to retryQueue[i].second - 1
}

/** A few wrong sentences of the topic, each with its correction and the reason. */
private suspend fun LessonContext.workedExamples(topic: GrammarTopic) {
    val examples = content.itemsFor(topic.id).filter { !it.ok && it.fix.isNotBlank() }.shuffled().take(3)
    for (ex in examples) {
        show(topic.title, ex.s)
        tr("Örnek. Şu cümle yanlış:")
        say(ex.s, Lang.EN, 0.85f)
        tr("Doğrusu:")
        say(ex.fix, Lang.EN, 0.85f)
        if (ex.why.isNotBlank()) tr(ex.why)
        gap(500)
    }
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

private fun LessonContext.weight(topic: GrammarTopic): Int {
    val p = store.value
    return 1 + 3 * (p.grammarMistakes[topic.id] ?: 0) +
        (if (topic.id in p.grammarWeak) 4 else 0) +
        (if (topic.id in p.grammarReview) 4 else 0)
}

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
    retryQueue.removeAll { it.first.topic != topic.id }
    retryQueue.firstOrNull { it.second <= 0 }?.let { due ->
        retryQueue.remove(due)
        return due.first
    }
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

/**
 * Runs the checkpoint exam of the section the learner just left, once per section:
 * when the ladder moved from topic 10 to 11, 20 to 21 and so on, or reached the end.
 */
private suspend fun LessonContext.checkpointIfDue(before: Int, finishedLadder: Boolean) {
    val after = content.topicIndex(store.value)
    val section = before / SECTION
    if (!finishedLadder && after / SECTION <= section) return
    if (section in store.value.grammarCheckpoints) return
    checkpointExam(section)
}

/**
 * A short exam over the ten topics of one ladder section: one true/false sentence
 * per topic, answered like the ladder (Next = correct, Back = wrong). It never blocks the ladder. Passing gives bonus points; either way the
 * missed topics come back as review questions on the ladder until answered right
 * [REVIEW_RIGHT] times, and are asked more often in mixed review.
 */
suspend fun LessonContext.checkpointExam(section: Int) {
    val from = section * SECTION
    val to = minOf(from + SECTION, content.topics.size)
    if (from >= to) return
    val topics = content.topics.subList(from, to).shuffled()
    show("Ara sınav", "${from + 1}–$to. konular")
    tr("Ara sınav zamanı! ${from + 1} ile $to arasındaki konuları bitirdin. Her konudan bir soru soracağım.")
    tr(if (voiceOn) "Cümle doğruysa ileri ya da doğru, yanlışsa geri ya da yanlış." else "Cümle doğruysa ileri, yanlışsa geri.")

    val missed = mutableListOf<GrammarTopic>()
    var asked = 0
    for (topic in topics) {
        val items = content.itemsFor(topic.id)
        val wantOk = Random.nextBoolean()
        val fresh = items.filter { it.s !in recentlyAsked }.ifEmpty { items }
        val item = fresh.filter { it.ok == wantOk }.randomOrNull() ?: fresh.randomOrNull() ?: continue
        remember(item)
        show("Ara sınav ${asked + 1} / ${topics.size}", "")
        val answer = ask(topic, item)
        asked++
        val correct = answer != null && (answer == Input.NEXT) == item.ok
        if (answer == null) {
            trip.grammar(false)
            tr("Cevap gelmedi, yanlış sayıyorum.")
        } else {
            feedback(item, correct)
        }
        if (!correct) missed.add(topic)
        gap(400)
    }
    if (asked == 0) return

    val score = asked - missed.size
    val passed = score * 100 >= asked * CHECKPOINT_PASS_PERCENT
    store.update { p ->
        var mistakes = p.grammarMistakes
        for (t in missed) mistakes = mistakes.bump(t.id, +1)
        p.copy(
            grammarCheckpoints = p.grammarCheckpoints + section,
            grammarReview = p.grammarReview + missed.associate { it.id to REVIEW_RIGHT },
            grammarMistakes = mistakes,
            grammarAnswered = p.grammarAnswered + asked,
            grammarCorrect = p.grammarCorrect + score,
        )
    }
    store.addXp(if (passed) 100 else 30)
    show("Ara sınav: $score / $asked", if (passed) "Geçtin 🎉" else "Zayıf konular işaretlendi")
    if (passed) {
        tr("Ara sınavı geçtin! $asked sorudan $score doğru. Yüz bonus puan kazandın.")
    } else {
        tr("$asked sorudan $score doğru. Geçmek için yüzde $CHECKPOINT_PASS_PERCENT gerekiyordu, ama merdiven durmuyor, devam ediyoruz.")
    }
    if (missed.isNotEmpty()) {
        tr("Zorlandığın konular: ${missed.joinToString(", ") { it.tr }}.")
        tr("Bu konulardan derslerin arasına tekrar soruları koyacağım. Her birini üç kez doğru bilince listeden çıkacak.")
    }
}

/** A topic missed in a checkpoint and not cleared yet, other than [avoid]. */
private fun LessonContext.reviewTopic(avoid: String): GrammarTopic? =
    store.value.grammarReview.keys.filter { it != avoid }.mapNotNull { content.topicById(it) }.randomOrNull()

/** One true/false review question from a topic missed in a checkpoint. It does not move the ladder. */
private suspend fun LessonContext.reviewQuestion(topic: GrammarTopic) {
    val item = content.itemsFor(topic.id).filter { it.s !in recentlyAsked }.randomOrNull()
        ?: content.itemsFor(topic.id).randomOrNull() ?: return
    remember(item)
    show("Tekrar · ${topic.title}", "")
    tr("Araya bir tekrar sorusu, ara sınavda zorlandığın konudan: ${topic.tr}.")
    val answer = ask(topic, item)
    if (answer == null) {
        tr("Cevap gelmedi, geçiyorum.")
        return
    }
    val correct = (answer == Input.NEXT) == item.ok
    feedback(item, correct)
    var cleared = false
    store.update { p ->
        val left = (p.grammarReview[topic.id] ?: REVIEW_RIGHT)
        val now = if (correct) left - 1 else REVIEW_RIGHT
        cleared = now <= 0
        p.copy(
            grammarReview = if (cleared) p.grammarReview - topic.id else p.grammarReview + (topic.id to now),
            grammarMistakes = p.grammarMistakes.bump(topic.id, if (correct) -1 else +1),
            grammarAnswered = p.grammarAnswered + 1,
            grammarCorrect = p.grammarCorrect + if (correct) 1 else 0,
        )
    }
    if (cleared) tr("${topic.tr} konusunu sağlamlaştırdın, tekrar listesinden çıkardım.")
}
