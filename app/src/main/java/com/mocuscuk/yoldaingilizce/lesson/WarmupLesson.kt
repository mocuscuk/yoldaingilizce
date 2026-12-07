package com.mocuscuk.yoldaingilizce.lesson

import com.mocuscuk.yoldaingilizce.audio.Lang
import com.mocuscuk.yoldaingilizce.data.ProgressStore
import com.mocuscuk.yoldaingilizce.data.Skill
import com.mocuscuk.yoldaingilizce.data.Warmup
import com.mocuscuk.yoldaingilizce.data.Word
import com.mocuscuk.yoldaingilizce.data.WordState

/**
 * Brings the warm-up stage up to date and returns true while it is on.
 * When it ends because enough words are known, says so.
 */
suspend fun LessonContext.warmupActive(): Boolean {
    val p = store.value
    val next = Warmup.next(p, content.topicIndex(p), content.warmupWords().isNotEmpty())
    if (next != p.warmup) {
        store.update { it.copy(warmup = next) }
        if (p.warmup == Warmup.ACTIVE && next == Warmup.DONE && Warmup.known(p) >= Warmup.DONE_AT) {
            tr(
                "Tebrikler! ${Warmup.DONE_AT} kelimeyi geçtin, ısınma aşaması bitti. " +
                    "Artık dinleme ve Türkçeden cümle kurma da gelecek."
            )
        }
    }
    return next == Warmup.ACTIVE
}

/** True when the journey may play a block of [skill] now. */
fun LessonContext.warmupAllows(skill: Skill): Boolean = Warmup.allows(store.value, skill)

/** Said at the start of a drive during the warm-up: where the learner stands and what opens next. */
suspend fun LessonContext.warmupIntro() {
    val known = Warmup.known(store.value)
    if (store.value.words.isEmpty()) {
        tr(
            "İlk günlerde sadece kelime ve kısa ifadeler çalışacağız. Yeni kelimeyi önce ben söyleyeceğim, " +
                "sen sesli tekrar et. Biraz sonra aynı kelimeyi sana soracağım."
        )
        return
    }
    val next = if (known < Warmup.GRAMMAR_AT) {
        "${Warmup.GRAMMAR_AT} kelimede kısa gramer konuları başlayacak."
    } else {
        "${Warmup.DONE_AT} kelimede dinleme ve cümle kurma da açılacak."
    }
    tr("Isınma aşamasındayız. Şimdiye kadar $known kelime bildin. $next")
}

/** Says when the words known since [before] opened the grammar ladder. */
suspend fun LessonContext.warmupMilestone(before: Int) {
    if (store.value.warmup != Warmup.ACTIVE) return
    val now = Warmup.known(store.value)
    if (before < Warmup.GRAMMAR_AT && now >= Warmup.GRAMMAR_AT) {
        tr("Harika, ${Warmup.GRAMMAR_AT} kelimeye ulaştın! Artık arada kısa gramer konuları da gelecek.")
    }
}

/**
 * Teaches a new word before it is asked: the word twice, its Turkish meaning, a pause to say it
 * aloud ([first] words of a round also hear "Sen de söyle"), then a short phrase with its Turkish. The word is saved as seen (box 0, due today) but
 * not graded; it is asked a little later in the same round.
 */
suspend fun LessonContext.teachWord(word: Word, first: Boolean) {
    clearInput()
    show(word.w, word.tr)
    tr("Yeni kelime.")
    say(word.w, Lang.EN, factor = 0.85f)
    gap(500)
    tr(word.tr)
    gap(400)
    say(word.w, Lang.EN, factor = 0.75f)
    if (first) tr("Sen de söyle.")
    gap(2_200)
    if (word.ex.isNotBlank()) {
        show(word.ex, word.ext)
        say(word.ex, Lang.EN, factor = 0.85f)
        if (word.ext.isNotBlank()) {
            gap(300)
            tr(word.ext)
        }
        gap(300)
        say(word.ex, Lang.EN, factor = 0.8f)
    }
    clearInput()
    val today = ProgressStore.today()
    store.update { p ->
        if (word.w in p.words) p else p.copy(words = p.words + (word.w to WordState(box = 0, due = today)))
    }
    trip.word(isNew = true, knew = null)
}

/** The warm-up's next words to teach, in order. */
fun LessonContext.freshWarmupWords(): List<Word> {
    val seen = store.value.words
    return content.warmupWords().filter { it.w !in seen }
}
