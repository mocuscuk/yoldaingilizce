package com.mocuscuk.yoldaingilizce.lesson

import com.mocuscuk.yoldaingilizce.audio.Lang
import com.mocuscuk.yoldaingilizce.data.ErrorBook
import com.mocuscuk.yoldaingilizce.data.ErrorEntry
import com.mocuscuk.yoldaingilizce.data.Skill
import com.mocuscuk.yoldaingilizce.data.learning
import kotlin.random.Random

/** Thinking time before the right sentence is read, when the answer is not heard by voice. */
private const val THINK_MS = 6_000L

/** How long to listen for the English sentence. */
private const val LISTEN_MS = 9_000L

/**
 * The error notebook: mistakes from the conversation (and other spoken exercises), asked again
 * on later drives. Two kinds of question take turns, both answered with the steering wheel
 * buttons or by voice:
 *  - "Say it in English": the Turkish meaning is read, the driver says the sentence, then hears
 *    the right one. With voice on the answer is checked by itself, otherwise Next = I said it right.
 *  - "Is it correct?": the old wrong sentence or its correction is read, Next = correct, Previous = wrong.
 * Saying "sil" removes a sentence that was noted by mistake.
 * Returns how many sentences were asked.
 */
suspend fun LessonContext.errorReview(max: Int = 10, standalone: Boolean = true): Int {
    val due = memory.dueErrors(max)
    if (due.isEmpty()) {
        if (standalone) {
            show("Hata defteri", "Bugün tekrar yok")
            val m = memory.value
            tr(
                if (m.errors.isEmpty()) "Hata defterin henüz boş. Serbest sohbette düzelttiğim cümleler buraya yazılır."
                else "Hata defterinde bugün tekrar edilecek cümle yok. Açık ${m.openErrors} cümle var, zamanı gelince soracağım."
            )
        }
        return 0
    }
    show("Hata defteri", "${due.size} cümle")
    tr(if (due.size == 1) "Hata defterinden bir cümle." else "Hata defterinden ${due.size} cümle.")
    if (voiceOn && standalone) tr("Yanlış not ettiğim bir cümle olursa sil de.")

    val queue = due.toMutableList()
    val retried = mutableSetOf<String>()
    var asked = 0
    var right = 0
    var index = 0
    acceptDelete = true
    try {
        while (index < queue.size) {
            val entry = queue[index]
            index++
            asked++
            val recall = reviewKind(entry) == ReviewKind.RECALL
            val result = if (recall) recallQuestion(entry, hint = asked == 1) else judgeQuestion(entry, hint = asked == 1)
            when (result) {
                ReviewAnswer.DELETED -> {
                    memory.removeError(entry.id)
                    tr("Tamam, bu cümleyi defterden sildim.")
                }
                ReviewAnswer.NONE -> memory.gradeError(entry.id, null)
                ReviewAnswer.RIGHT, ReviewAnswer.WRONG -> {
                    val ok = result == ReviewAnswer.RIGHT
                    memory.gradeError(entry.id, ok)
                    trip.errorReviewed(ok)
                    log(if (recall) Skill.SPEAKING else Skill.GRAMMAR, if (recall) "error_recall" else "error_judge", entry.fixed, ok, entry.rule)
                    if (ok) {
                        right++
                        store.addXp(10)
                    } else {
                        store.addXp(2)
                        // Once more a few sentences later.
                        if (retried.add(entry.id)) queue.add(minOf(queue.size, index + 2), entry)
                    }
                }
            }
            gap(500)
        }
    } finally {
        acceptDelete = false
    }
    store.markActiveToday()
    if (standalone || asked > 2) {
        tr(if (right > 0) "Hata defteri bitti. $asked sorudan $right tanesi doğru." else "Hata defteri bitti.")
    }
    return asked
}

private enum class ReviewAnswer { RIGHT, WRONG, NONE, DELETED }

internal enum class ReviewKind { RECALL, JUDGE }

/**
 * Which question an entry gets. Box parity alternates the two kinds, but "Is it correct?" only
 * makes sense for a real correction of a sentence: a single word that was misheard (or another
 * sentence altogether) is right or wrong only against its Turkish meaning, so those are always
 * asked as "say it in English". Without a Turkish meaning only "Is it correct?" works.
 */
internal fun reviewKind(entry: ErrorEntry): ReviewKind = when {
    entry.tr.isBlank() -> ReviewKind.JUDGE
    entry.rule == WORD_MISTAKE -> ReviewKind.RECALL
    !isCorrection(entry.said, entry.fixed) -> ReviewKind.RECALL
    entry.box % 2 == 0 -> ReviewKind.RECALL
    else -> ReviewKind.JUDGE
}

/**
 * True when [fixed] is a small correction of [said]: a sentence of at least three words that keeps
 * at least half of the words that were said. Otherwise what was heard is something else (noise,
 * a misheard word, a different sentence) and reading it back as "Is it correct?" makes no sense.
 */
internal fun isCorrection(said: String, fixed: String): Boolean {
    val a = ErrorBook.normalize(said).split(" ").filter { it.isNotEmpty() }
    val b = ErrorBook.normalize(fixed).split(" ").filter { it.isNotEmpty() }
    if (b.size < 3 || a.isEmpty() || ErrorBook.same(said, fixed)) return false
    val kept = a.toSet().count { it in b.toSet() }
    return kept * 2 >= a.toSet().size
}

/** "Say it in English." */
private suspend fun LessonContext.recallQuestion(entry: ErrorEntry, hint: Boolean): ReviewAnswer {
    clearInput()
    show("${learning.poss} ne?", entry.tr)
    tr(if (hint) "Bu cümleyi ${learning.nameTr} söyle." else "${learning.nameTr} söyle.")
    tr(entry.tr)
    var heardRight = false
    if (voiceOn) {
        when (val heard = listenText(Lang.EN, LISTEN_MS)) {
            is Heard.Speech -> {
                show("Sen", heard.text)
                heardRight = closeEnough(heard.text, entry.fixed, entry.said)
            }
            is Heard.Button -> if (heard.input == Input.DELETE) return ReviewAnswer.DELETED
            Heard.Silence -> Unit
        }
    } else {
        // Time to say it aloud; any button goes straight to the answer.
        if (awaitInput(THINK_MS) == Input.DELETE) return ReviewAnswer.DELETED
    }
    show("Doğrusu", entry.fixed)
    if (heardRight) {
        tr("Doğru!")
        say(entry.fixed, Lang.EN, 0.9f)
        return ReviewAnswer.RIGHT
    }
    tr("Doğrusu:")
    say(entry.fixed, Lang.EN, 0.9f)
    tr(
        when {
            hint && voiceOn -> "Doğru söyledin mi? Evet ya da hayır de, veya ileri ya da geri tuşuna bas."
            hint -> "Doğru söyledin mi? Evetse ileri, hayırsa geri."
            else -> "Doğru söyledin mi?"
        },
        interruptible = true,
    )
    val answer = awaitAnswer(7_000) {
        say(entry.fixed, Lang.EN, 0.8f)
        tr("Doğru söyledin mi?")
    }
    return when (answer) {
        Input.NEXT -> ReviewAnswer.RIGHT
        Input.PREV -> {
            if (entry.note.isNotBlank()) tr(entry.note)
            say(entry.fixed, Lang.EN, 0.8f)
            ReviewAnswer.WRONG
        }
        Input.DELETE -> ReviewAnswer.DELETED
        else -> ReviewAnswer.NONE
    }
}

/** "Is it correct?" with the old wrong sentence or its correction, half and half. */
private suspend fun LessonContext.judgeQuestion(entry: ErrorEntry, hint: Boolean): ReviewAnswer {
    val showWrong = isCorrection(entry.said, entry.fixed) && Random.nextBoolean()
    val sentence = if (showWrong) entry.said else entry.fixed
    clearInput()
    show(entry.tr.ifBlank { "Doğru mu?" }, sentence)
    // The question and the meaning come first, so the sentence is not read without context.
    tr(if (hint) "Bu cümle doğru mu? Doğruysa ileri, yanlışsa geri." else "Bu cümle doğru mu?")
    if (entry.tr.isNotBlank()) tr("Anlamı: ${entry.tr}")
    say(sentence, Lang.EN, 0.9f, interruptible = true)
    tr("Doğru mu?", interruptible = true)
    val answer = awaitAnswer(9_000) {
        say(sentence, Lang.EN, 0.8f)
        tr("Doğru mu?")
    }
    if (answer == Input.DELETE) return ReviewAnswer.DELETED
    if (answer != Input.NEXT && answer != Input.PREV) {
        tr("Cevap gelmedi. Doğrusu:")
        say(entry.fixed, Lang.EN, 0.9f)
        return ReviewAnswer.NONE
    }
    val correct = (answer == Input.NEXT) == !showWrong
    show("Doğrusu", entry.fixed)
    if (correct) {
        tr("Doğru!")
        if (showWrong) {
            tr("Düzeltilmiş hali:")
            say(entry.fixed, Lang.EN, 0.9f)
        }
    } else {
        tr(if (showWrong) "Maalesef, bu cümlede hata vardı. Doğrusu:" else "Maalesef, bu cümle doğruydu.")
        say(entry.fixed, Lang.EN, 0.9f)
        if (entry.note.isNotBlank()) tr(entry.note)
    }
    return if (correct) ReviewAnswer.RIGHT else ReviewAnswer.WRONG
}

/**
 * True when what was heard matches the sentence closely enough: at least 85% of its words,
 * in order, and every word that the correction changed ([said] -> [target]) is there.
 * Speech recognition drops small words now and then, so an exact match is not needed.
 */
internal fun closeEnough(heard: String, target: String, said: String = ""): Boolean {
    val a = ErrorBook.normalize(heard).split(" ").filter { it.isNotEmpty() }
    val b = ErrorBook.normalize(target).split(" ").filter { it.isNotEmpty() }
    if (b.isEmpty()) return false
    // Longest common subsequence of words.
    val dp = Array(a.size + 1) { IntArray(b.size + 1) }
    for (i in 1..a.size) for (j in 1..b.size) {
        dp[i][j] = if (a[i - 1] == b[j - 1]) dp[i - 1][j - 1] + 1 else maxOf(dp[i - 1][j], dp[i][j - 1])
    }
    val common = dp[a.size][b.size]
    val saidWords = ErrorBook.normalize(said).split(" ").toSet()
    val heardWords = a.toSet()
    val fixedWords = b.filter { it !in saidWords }
    return common * 100 >= b.size * 85 && a.size <= b.size + 3 && fixedWords.all { it in heardWords }
}
