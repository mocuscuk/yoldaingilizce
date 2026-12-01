package com.mocuscuk.yoldaingilizce.lesson

import com.mocuscuk.yoldaingilizce.audio.Lang
import com.mocuscuk.yoldaingilizce.data.LEVELS
import com.mocuscuk.yoldaingilizce.data.PlacementState
import com.mocuscuk.yoldaingilizce.data.PlacementTrack
import com.mocuscuk.yoldaingilizce.data.learning
import kotlin.random.Random

private const val QUESTIONS = 40

/** Right answers in a row needed to move one level up. One wrong answer moves one down. */
private const val CLIMB_STREAK = 3

/**
 * A level counts as reached with at least this many questions asked on it and at least
 * 3 of every 4 answered right. With two options a guess is right half the time, so a
 * level needs more than a lucky streak.
 */
private const val PASS_MIN_ASKED = 4
private const val PASS_RIGHT_OF_4 = 3

/** Seconds to answer one question. No answer counts as wrong. */
private const val ANSWER_MS = 10_000L

private fun PlacementTrack.record(correct: Boolean): PlacementTrack {
    val a = asked.toMutableList().also { it[level]++ }
    val r = right.toMutableList().also { if (correct) it[level]++ }
    return when {
        correct && streak + 1 >= CLIMB_STREAK ->
            copy(level = (level + 1).coerceAtMost(LEVELS.lastIndex), streak = 0, asked = a, right = r)
        correct -> copy(streak = streak + 1, asked = a, right = r)
        else -> copy(level = (level - 1).coerceAtLeast(0), streak = 0, asked = a, right = r)
    }
}

/** The highest level answered well enough; A1 when none was. Leans low rather than high. */
private fun PlacementTrack.result(): Int {
    for (l in LEVELS.indices.reversed()) {
        if (asked[l] >= PASS_MIN_ASKED && right[l] * 4 >= asked[l] * PASS_RIGHT_OF_4) return l
    }
    return 0
}

private val PlacementTrack.totalAsked: Int get() = asked.sum()
private val PlacementTrack.totalRight: Int get() = right.sum()

/** What happened on one question. [said] is null when there was no answer. */
private open class Answer(val correct: Boolean, val said: Boolean?)

private enum class Kind { WORD, GRAMMAR, LISTENING }

/** Word, grammar, listening, grammar: 20 grammar, 10 word and 10 listening questions. */
private fun kindOf(i: Int): Kind = when (i % 4) {
    0 -> Kind.WORD
    2 -> Kind.LISTENING
    else -> Kind.GRAMMAR
}

/**
 * About fifteen minutes of adaptive true/false questions, all answerable with the
 * Next (true) and Back (false) buttons or by saying "doğru" / "yanlış".
 * Words and grammar are measured apart: word meaning and listening questions move the
 * word level, sentence questions the grammar level. The listening score is reported too.
 * Progress is saved after every question, so a test stopped midway (the drive ended)
 * resumes where it stopped; saying "çık" (or Bitir) offers to leave it. A result that looks unreliable gets a retest offer.
 */
suspend fun LessonContext.placementTest() {
    var state = store.value.placement
    show("Seviye tespiti", "40 soru, yaklaşık 15 dakika")
    if (state != null && state.next in 1 until QUESTIONS) {
        tr("Seviye tespit testine kaldığın yerden devam ediyoruz. ${state.next + 1}. soru.")
        howToAnswerPlacement(short = true)
        tr(if (voiceOn) "Bırakmak istersen çık de." else "Bırakmak istersen bitir tuşuna bas.")
    } else {
        state = PlacementState()
        store.update { it.copy(placement = PlacementState()) }
        tr("Seviye tespit testi. Kırk soru, yaklaşık on beş dakika sürecek. Kelime ve gramer seviyeni ayrı ayrı ölçeceğim.")
        tr(
            "Bir kelime ve bir anlam, bir ${learning.nameTr} cümle, ya da bir cümle ve Türkçe anlamını duyacaksın. " +
                "Söylenen doğruysa ileri, yanlışsa geri tuşuna bas."
        )
        howToAnswerPlacement(short = false)
        tr("Cevap vermezsen o soru yanlış sayılır. Yolculuk biterse test kaldığı yerden devam eder.")
        tr(if (voiceOn) "Testi yarıda bırakmak istersen çık ya da bitir de. Başlıyoruz." else "Testi yarıda bırakmak istersen bitir tuşuna bas. Başlıyoruz.")
    }

    var s: PlacementState = state ?: PlacementState()
    try {
        s = askQuestions(s)
    } catch (e: EndTrip) {
        // "Çık" / "bitir" or the Bitir button in the middle of the test.
        clearEnd()
        if (leavePlacement(store.value.placement ?: s)) return
        throw e // end the trip; the test resumes on the next drive
    }
    finishPlacement(s)
}

/** Asks the remaining questions, saving after each one. Returns the final state. */
private suspend fun LessonContext.askQuestions(start: PlacementState): PlacementState {
    var s = start
    while (s.next < QUESTIONS) {
        val i = s.next
        show("Seviye tespiti", "Soru ${i + 1} / $QUESTIONS")
        val used = s.used.toMutableSet()
        val kind = kindOf(i)
        val answer = when (kind) {
            Kind.WORD -> wordQuestion(LEVELS[s.words.level], used)
            Kind.LISTENING -> listeningQuestion(LEVELS[s.words.level], used)
                ?: wordQuestion(LEVELS[s.words.level], used)
            Kind.GRAMMAR -> sentenceQuestion(LEVELS[s.grammar.level], used)
        }
        s = if (answer == null) {
            s.copy(next = i + 1) // nothing left to ask at this level
        } else {
            val isListening = kind == Kind.LISTENING && answer !is WordAnswer
            s.copy(
                next = i + 1,
                words = if (kind == Kind.GRAMMAR) s.words else s.words.record(answer.correct),
                grammar = if (kind == Kind.GRAMMAR) s.grammar.record(answer.correct) else s.grammar,
                listenAsked = s.listenAsked + if (isListening) 1 else 0,
                listenRight = s.listenRight + if (isListening && answer.correct) 1 else 0,
                unanswered = s.unanswered + if (answer.said == null) 1 else 0,
                saidTrue = s.saidTrue + if (answer.said == true) 1 else 0,
                saidFalse = s.saidFalse + if (answer.said == false) 1 else 0,
                used = used.toList(),
            )
        }
        val saved = s
        store.update { it.copy(placement = saved) }
        gap(300)
    }
    return s
}

/**
 * First drive in a language: asks whether to start from A1 or take the placement test.
 * Next / "evet" starts from zero, Back / "hayır" takes the test. No answer starts from zero,
 * since the test can be chosen from the menu any time. Returns true for the test.
 */
suspend fun LessonContext.wantsPlacement(): Boolean {
    show("${learning.flag} ${learning.nameTr}", "İleri: A1'den başla · Geri: seviye testi")
    tr("Merhaba! ${learning.nameTr} ile ilk yolculuğumuz.")
    val question = "Sıfırdan, A1 seviyesinden başlayalım mı? Evet ya da ileri tuşu: A1'den başlarız. " +
        "Hayır ya da geri tuşu: önce seviye testi yaparız."
    clearInput()
    tr(question, interruptible = true)
    val answer = awaitAnswer(ANSWER_MS) { tr(question) }
    if (answer == Input.PREV) {
        tr("Tamam, önce seviyeni belirleyelim.")
        return true
    }
    if (answer == null) tr("Cevap gelmedi, A1'den başlıyoruz.")
    return false
}

/** Starts this language from A1 and its first grammar topic, without the test. */
suspend fun LessonContext.startFromZeroNow() {
    val first = content.topics.firstOrNull()?.id.orEmpty()
    store.update { it.startFromZero(first) }
    memory.update { it.copy(grammarRetry = emptyList(), grammarRecent = emptyList()) }
    show("${learning.flag} ${learning.nameTr}", "A1 · ilk konu")
    tr("Tamam, A1 seviyesinden, ilk konudan başlıyoruz. Seviye testini istediğin zaman menüden Seviye tespiti ile yapabilirsin.")
}

/**
 * The driver stopped the test midway. Next / "evet" leaves the test, Back / "hayır" or no answer
 * ends the trip as before (the test resumes next time). Returns true when the test was left.
 * Leaving a first test keeps the levels already reached (A1 when too few answers);
 * leaving a retake keeps the old levels.
 */
private suspend fun LessonContext.leavePlacement(s: PlacementState): Boolean {
    show("Testi bırak?", "İleri: testi bırak · Geri: yolculuğu bitir")
    val question = "Seviye testini bırakalım mı? Evet ya da ileri tuşu: testi bırakıp derse geçeriz. " +
        "Hayır ya da geri tuşu: yolculuğu bitiririz, test sonra kaldığı yerden devam eder."
    clearInput()
    tr(question, interruptible = true)
    if (awaitAnswer(ANSWER_MS) { tr(question) } != Input.NEXT) return false

    if (store.value.placementDone) {
        store.update { it.copy(placement = null) }
        tr("Tamam, testi bıraktık. Önceki seviyenle devam ediyoruz.")
        return true
    }
    val words = s.words.result()
    val grammar = s.grammar.result()
    if (words == 0 && grammar == 0) {
        startFromZeroNow()
        return true
    }
    saveLevels(s)
    show("Kelime ${LEVELS[words]} · Gramer ${LEVELS[grammar]}", "")
    tr("Tamam, testi bıraktık. Şimdiye kadarki cevaplarına göre kelime seviyen ${LEVELS[words]}, gramer seviyen ${LEVELS[grammar]}.")
    return true
}

/** Saves the levels [s] reached and ends the test. */
private fun LessonContext.saveLevels(s: PlacementState) {
    val wordLevel = LEVELS[s.words.result()]
    val grammarLevel = LEVELS[s.grammar.result()]
    val listening = if (s.listenAsked > 0) "${s.listenRight} / ${s.listenAsked}" else ""
    val topicIndex = content.topics.indexOfFirst { it.lv == grammarLevel }.coerceAtLeast(0)
    store.update {
        it.copy(
            placementDone = true,
            placement = null,
            level = wordLevel,
            grammarLevel = grammarLevel,
            listeningScore = listening,
            grammarMixed = false,
            grammarReview = emptyMap(),
        ).onGrammarTopic(topicIndex, content.topics[topicIndex].id)
    }
}

private suspend fun LessonContext.howToAnswerPlacement(short: Boolean) {
    if (short) {
        tr(if (voiceOn) "Doğruysa ileri ya da doğru, yanlışsa geri ya da yanlış." else "Doğruysa ileri, yanlışsa geri.")
    } else if (voiceOn) {
        tr("Tuşlar yerine doğru ya da yanlış da diyebilirsin. Tekrar dersen soruyu yeniden söylerim.")
    }
}

private suspend fun LessonContext.finishPlacement(s: PlacementState) {
    val wordLevel = LEVELS[s.words.result()]
    val grammarLevel = LEVELS[s.grammar.result()]
    val listening = if (s.listenAsked > 0) "${s.listenRight} / ${s.listenAsked}" else ""
    saveLevels(s)
    store.addXp(50)
    store.markActiveToday()
    show("Kelime $wordLevel · Gramer $grammarLevel", if (listening.isEmpty()) "" else "Dinleme: $listening")
    tr("Test bitti. Kelime seviyen $wordLevel, gramer seviyen $grammarLevel.")
    if (s.listenAsked > 0) tr("Dinleme sorularında ${s.listenAsked} sorudan ${s.listenRight} doğru.")
    tr("Kelimeler $wordLevel seviyesinden, gramer merdiveni $grammarLevel seviyesinin ilk konusundan başlayacak.")

    val reason = unreliableReason(s)
    if (reason != null) {
        offerRetest(reason)
    } else {
        tr("Gramer merdiveninde her on konuda bir kısa bir ara sınav olacak.")
    }
}

/** Why the result may not show the real level, or null when it looks fine. */
private fun unreliableReason(s: PlacementState): String? {
    val total = s.words.totalAsked + s.grammar.totalAsked
    if (total == 0) return null
    val right = s.words.totalRight + s.grammar.totalRight
    val answered = s.saidTrue + s.saidFalse
    return when {
        s.unanswered * 4 >= total -> "birçok soru cevapsız kaldı"
        right == total -> "bütün soruları doğru bildin, seviyen testin ölçebildiğinden yüksek olabilir"
        right == 0 -> "hiçbir soruyu doğru bilemedin"
        answered >= 10 && maxOf(s.saidTrue, s.saidFalse) * 10 >= answered * 9 -> "neredeyse hep aynı tuşa bastın"
        right * 100 <= total * 55 -> "doğru sayısı tahminle tutturulabilecek kadar düşük"
        else -> null
    }
}

/** Asks whether to take the test again; Next or "evet" starts it from the beginning. */
private suspend fun LessonContext.offerRetest(reason: String) {
    show("Sonuç güvenilir olmayabilir", "İleri: tekrar test · Geri: devam")
    tr("Bu sonuç pek güvenilir görünmüyor, çünkü $reason.")
    clearInput()
    tr("Testi şimdi baştan yapmak ister misin? Evet için ileri, hayır için geri.", interruptible = true)
    val answer = awaitAnswer(ANSWER_MS) {
        tr("Testi baştan yapmak ister misin? Evet için ileri, hayır için geri.")
    }
    if (answer == Input.NEXT) {
        tr("Tamam, testi baştan başlatıyorum.")
        store.update { it.copy(placement = null) }
        placementTest()
    } else {
        tr("Tamam, bu sonuçla devam ediyoruz. İstediğin zaman Seviye tespiti'ni seçip testi yeniden yapabilirsin.")
    }
}

/** A word question's answer; also used when a listening question fell back to a word. */
private class WordAnswer(correct: Boolean, said: Boolean?) : Answer(correct, said)

/** Reads the answer: Next/"doğru" means true, Back/"yanlış" false. */
private suspend fun LessonContext.judge(isTrue: Boolean, again: suspend () -> Unit): Pair<Boolean, Boolean?> {
    val input = awaitAnswer(ANSWER_MS, again)
    val said = when (input) {
        Input.NEXT -> true
        Input.PREV -> false
        else -> null
    }
    return (said == isTrue) to said
}

/** "Word = meaning?" with the right meaning half the time. Null when there was nothing to ask. */
private suspend fun LessonContext.wordQuestion(level: String, used: MutableSet<String>): Answer? {
    val atLevel = content.wordsAt(level)
    val word = atLevel.filter { "w:" + it.w !in used }.randomOrNull() ?: return null
    used.add("w:" + word.w)
    val other = atLevel.filter { it.tr != word.tr }.randomOrNull()?.tr
    val meaning = if (other == null || Random.nextBoolean()) word.tr else other
    val isTrue = meaning == word.tr
    clearInput()
    show(word.w, "= $meaning ?")
    say(word.w, Lang.EN, 0.9f, interruptible = true)
    gap(300)
    tr("Anlamı: $meaning. Doğru mu?", interruptible = true)
    val (correct, said) = judge(isTrue) {
        say(word.w, Lang.EN, 0.8f)
        tr("Anlamı: $meaning. Doğru mu?")
    }
    return WordAnswer(correct, said)
}

/** Hear an English sentence twice, then a Turkish meaning: right or not? */
private suspend fun LessonContext.listeningQuestion(level: String, used: MutableSet<String>): Answer? {
    val item = content.listeningAt(level).filter { "l:" + it.en !in used }.randomOrNull() ?: return null
    used.add("l:" + item.en)
    val meaning = if (item.wrong.isEmpty() || Random.nextBoolean()) item.tr else item.wrong.random()
    val isTrue = meaning == item.tr
    clearInput()
    show("Dinle", "")
    tr("Dinle.", interruptible = true)
    say(item.en, Lang.EN, 0.9f, interruptible = true)
    gap(400)
    say(item.en, Lang.EN, 0.9f, interruptible = true)
    show("Dinle", "= $meaning ?")
    tr("Anlamı: $meaning. Doğru mu?", interruptible = true)
    val (correct, said) = judge(isTrue) {
        say(item.en, Lang.EN, 0.8f)
        tr("Anlamı: $meaning. Doğru mu?")
    }
    return Answer(correct, said)
}

/** Is this sentence correct English? A topic of this level not asked yet, right or wrong half the time. */
private suspend fun LessonContext.sentenceQuestion(level: String, used: MutableSet<String>): Answer? {
    val atLevel = content.topics.filter { it.lv == level }
    val topic = atLevel.filter { "t:" + it.id !in used }.randomOrNull() ?: atLevel.randomOrNull() ?: return null
    used.add("t:" + topic.id)
    val wantOk = Random.nextBoolean()
    val items = content.itemsFor(topic.id).filter { "s:" + it.s !in used }
    val item = items.filter { it.ok == wantOk }.randomOrNull() ?: items.randomOrNull() ?: return null
    used.add("s:" + item.s)
    clearInput()
    show("Doğru mu?", item.s)
    say(item.s, Lang.EN, 0.9f, interruptible = true)
    tr("Doğru mu?", interruptible = true)
    val (correct, said) = judge(item.ok) {
        say(item.s, Lang.EN, 0.8f)
        tr("Doğru mu?")
    }
    return Answer(correct, said)
}
