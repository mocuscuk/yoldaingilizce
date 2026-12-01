package com.mocuscuk.yoldaingilizce.lesson

import com.mocuscuk.yoldaingilizce.audio.Lang
import com.mocuscuk.yoldaingilizce.data.Dialogue
import com.mocuscuk.yoldaingilizce.data.LEVELS
import com.mocuscuk.yoldaingilizce.data.Progress
import com.mocuscuk.yoldaingilizce.data.Skill
import com.mocuscuk.yoldaingilizce.data.learning
import com.mocuscuk.yoldaingilizce.data.levelIndex
import kotlinx.coroutines.launch

/** A dialogue scoring at least this (percent) counts as understood. */
private const val PASS = 75

/** Dialogues in a row at [PASS] or better before the listening level goes up. */
private const val UP_AFTER = 3

/** Dialogues in a row at 50 percent or less (no better than guessing) before it goes down. */
private const val DOWN_AFTER = 2

/** Voice pitch of the two speakers, so they are easy to tell apart. */
private val PITCH = floatArrayOf(0.88f, 1.18f)

/** Higher levels are spoken at a more natural speed. */
private fun speed(level: String): Float = when (level) {
    "A1" -> 0.8f
    "A2" -> 0.88f
    "B1" -> 0.95f
    "B2" -> 1.0f
    else -> 1.05f
}

@Volatile private var fetching = false

/**
 * Listening practice: a 30 to 60 second dialogue at the listening level, then true/false
 * statements about it. Next (or "doğru") means true, Previous (or "yanlış") means false.
 * Missed answers replay the line that held the answer, and a dialogue that went badly
 * comes back later. The listening level moves on its own, apart from words and grammar.
 */
suspend fun LessonContext.listeningRound(dialogues: Int = 4) {
    show("Dinleme", "Seviye ${store.value.listeningLevelOrWord}")
    if (!store.value.listeningHintDone) {
        tr("Dinleme çalışması. Kısa bir ${learning.nameTr} konuşma dinleyeceksin, sonra onunla ilgili cümleler söyleyeceğim.")
        tr(
            if (voiceOn) "Cümle doğruysa ileri tuşuna bas ya da doğru de. Yanlışsa geri tuşuna bas ya da yanlış de."
            else "Cümle doğruysa ileri tuşuna, yanlışsa geri tuşuna bas."
        )
        store.update { it.copy(listeningHintDone = true) }
    }
    repeat(dialogues) {
        prefetchDialogues()
        val (dialogue, again) = nextDialogue() ?: return
        playDialogue(dialogue, again)
        gap(800)
    }
    store.markActiveToday()
}

/** The next dialogue to play, and whether it is a second try of one that went badly. */
private fun LessonContext.nextDialogue(): Pair<Dialogue, Boolean>? {
    val p = store.value
    val level = p.listeningLevelOrWord
    val recent = p.listeningHeard.takeLast(3).toSet()
    p.listeningRetry
        .mapNotNull { content.dialogue(it) }
        .firstOrNull { it.lv == level && it.id !in recent }
        ?.let { return it to true }
    val atLevel = content.dialoguesAt(level).ifEmpty {
        // Should not happen with the bundled set, but never leave the driver in silence.
        content.dialogues().sortedBy { kotlin.math.abs(levelIndex(it.lv) - levelIndex(level)) }.take(5)
    }
    if (atLevel.isEmpty()) return null
    val heard = p.listeningHeard
    val fresh = atLevel.filter { it.id !in heard }
    if (fresh.isNotEmpty()) return fresh.random() to false
    // Everything was heard: the one heard longest ago, but not one of the last few.
    val oldest = atLevel.filter { it.id !in recent }.ifEmpty { atLevel }
        .minBy { heard.lastIndexOf(it.id) }
    return oldest to false
}

private suspend fun LessonContext.playDialogue(d: Dialogue, again: Boolean) {
    show("🎧 ${d.tr}", "Dinle · ${d.lv}")
    tr(if (again) "Bu konuşmayı daha önce dinlemiştin, bir daha deneyelim: ${d.tr}." else "Konu: ${d.tr}. Dinle.")
    gap(300)
    speakLines(d)

    show("🎧 ${d.tr}", "Bir daha dinlemek için geri tuşu")
    clearInput()
    tr("Bir daha dinlemek istersen geri tuşuna bas ya da tekrar de.", interruptible = true)
    when (awaitInput(4_000)) {
        Input.PREV, Input.REPEAT -> {
            tr("Tekrar dinle.")
            speakLines(d)
        }
        else -> Unit
    }

    var right = 0
    for ((k, q) in d.qs.withIndex()) {
        val title = "Soru ${k + 1} / ${d.qs.size}"
        show(title, q.s)
        clearInput()
        say(q.s, Lang.EN, 0.9f, interruptible = true)
        tr("Doğru mu, yanlış mı?", interruptible = true)
        val repeatIt: suspend () -> Unit = {
            say(q.s, Lang.EN, 0.8f)
            tr("Doğru mu, yanlış mı?")
        }
        val answer = awaitAnswer(10_000, repeatIt) ?: run {
            repeatIt()
            awaitAnswer(10_000, repeatIt)
        }
        val correct = (answer == Input.NEXT && q.ok) || (answer == Input.PREV && !q.ok)
        trip.listening(correct)
        log(Skill.LISTENING, "listening", q.s, correct, d.id)
        if (correct) {
            right++
            store.addXp(10)
            tr("Doğru!")
        } else {
            store.addXp(2)
            when {
                answer != Input.NEXT && answer != Input.PREV -> tr(if (q.ok) "Cevap gelmedi. Bu cümle doğruydu." else "Cevap gelmedi. Bu cümle yanlıştı.")
                q.ok -> tr("Maalesef, bu cümle doğruydu.")
                else -> tr("Maalesef, bu cümle yanlıştı.")
            }
            if (q.why.isNotBlank()) tr(q.why)
            d.lines.getOrNull(q.at)?.let { line ->
                show(title, line.t)
                tr("Konuşmada şöyle geçiyordu:")
                say(line.t, Lang.EN, speed(d.lv) * 0.9f, pitch = PITCH[line.who.coerceIn(0, 1)])
            }
        }
        gap(300)
    }

    val score = right * 100 / d.qs.size.coerceAtLeast(1)
    show("🎧 ${d.tr}", "${d.qs.size} sorudan $right doğru")
    tr(
        when {
            right == d.qs.size -> "Hepsi doğru, harika!"
            score >= PASS -> "${d.qs.size} sorudan $right doğru, güzel."
            else -> "${d.qs.size} sorudan $right doğru. Bu konuşmayı ileride bir daha dinleteceğim."
        }
    )
    recordResult(d, again, right, score)
}

private suspend fun LessonContext.speakLines(d: Dialogue) {
    val rate = speed(d.lv)
    for (line in d.lines) {
        say(line.t, Lang.EN, rate, pitch = PITCH[line.who.coerceIn(0, 1)])
        gap(350)
    }
}

/** Saves the result and moves the listening level when the recent dialogues say so. */
private suspend fun LessonContext.recordResult(d: Dialogue, again: Boolean, right: Int, score: Int) {
    val before = store.value.listeningLevelOrWord
    store.update { p ->
        val heard = (p.listeningHeard.filter { it != d.id } + d.id).takeLast(300)
        val retry = when {
            score < PASS && !again -> (p.listeningRetry.filter { it != d.id } + d.id).takeLast(20)
            else -> p.listeningRetry.filter { it != d.id }
        }
        val base = p.copy(
            listeningHeard = heard,
            listeningRetry = retry,
            listeningAnswered = p.listeningAnswered + d.qs.size,
            listeningCorrect = p.listeningCorrect + right,
        )
        // A second try only counts towards the level when it is at the current level.
        if (d.lv != p.listeningLevelOrWord) base else moveLevel(base, (p.listeningRecent + score).takeLast(6))
    }
    val after = store.value.listeningLevelOrWord
    if (after != before) {
        show("🎧 Dinleme seviyesi", after)
        if (levelIndex(after) > levelIndex(before)) {
            tr("Tebrikler! Dinleme seviyen $after oldu. Konuşmalar biraz daha uzun ve doğal olacak.")
        } else {
            tr("Dinlemeyi biraz kolaylaştırıyorum. Şimdilik $after seviyesinden devam edelim.")
        }
    }
}

private fun moveLevel(p: Progress, recent: List<Int>): Progress {
    val i = levelIndex(p.listeningLevelOrWord)
    val up = recent.size >= UP_AFTER && recent.takeLast(UP_AFTER).all { it >= PASS } && i < LEVELS.lastIndex
    val down = recent.size >= DOWN_AFTER && recent.takeLast(DOWN_AFTER).all { it <= 50 } && i > 0
    return when {
        up -> p.copy(listeningLevel = LEVELS[i + 1], listeningRecent = emptyList())
        down -> p.copy(listeningLevel = LEVELS[i - 1], listeningRecent = emptyList())
        else -> p.copy(listeningLevel = p.listeningLevelOrWord, listeningRecent = recent)
    }
}

/** Asks the AI for more dialogues in the background when few unheard ones are left at this level. */
private fun LessonContext.prefetchDialogues() {
    if (!ai.configured || fetching) return
    val p = store.value
    val level = p.listeningLevelOrWord
    val unheard = content.dialoguesAt(level).count { it.id !in p.listeningHeard }
    if (unheard >= 3) return
    fetching = true
    scope.launch {
        try {
            quietly { content.expandDialogues(ai, level) }
        } finally {
            fetching = false
        }
    }
}
