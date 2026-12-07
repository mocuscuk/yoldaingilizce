package com.mocuscuk.yoldaingilizce.lesson

import com.mocuscuk.yoldaingilizce.audio.Lang
import com.mocuscuk.yoldaingilizce.data.LEVELS
import com.mocuscuk.yoldaingilizce.data.ProgressStore
import com.mocuscuk.yoldaingilizce.data.Skill
import com.mocuscuk.yoldaingilizce.data.Word
import com.mocuscuk.yoldaingilizce.data.Warmup
import com.mocuscuk.yoldaingilizce.data.WordState
import com.mocuscuk.yoldaingilizce.data.learning
import com.mocuscuk.yoldaingilizce.data.levelIndex

/** Days until the next review, by Leitner box. */
private val INTERVALS = longArrayOf(0, 1, 3, 7, 14, 30, 60)

/**
 * Vocabulary round with spaced repetition.
 * Next = "I knew it", Previous = "I didn't know it". Silence = not sure.
 */
suspend fun LessonContext.vocabRound(size: Int = 15, newWords: Int = 6) {
    // Brings the warm-up stage up to date first: it decides which new words come.
    warmupActive()
    wordRound(buildQueue(size, newWords), title = "Kelime turu", empty = "Şu an tekrar edilecek kelime yok.")
}

/**
 * Turkish to English only: words you studied, the ones you knew most recently first.
 * You hear the Turkish and say (or think of) the English.
 */
suspend fun LessonContext.speakWordsRound(size: Int = 12) {
    wordRound(
        reviewQueue(size),
        title = "Türkçeden ${learning.dat} kelime",
        empty = "Henüz çalıştığın kelime yok. Önce kelime turuyla birkaç kelime çalış.",
        done = "Kelimeler bitti. %d kelimenin ${learning.acc} denedin.",
        doneKnown = "Kelimeler bitti. %d kelimenin ${learning.acc} denedin, %d tanesini bildin.",
        reverse = { true },
    )
}

/**
 * Reviews only words already studied, whatever their due date: words you knew
 * at least once come first, weakest box and longest-waiting first. No new words.
 */
suspend fun LessonContext.reviewRound(size: Int = 20) {
    wordRound(
        reviewQueue(size),
        title = "Kelime tekrarı",
        empty = "Henüz tekrar edilecek kelime yok. Önce kelime turuyla birkaç kelime çalış.",
        done = "Kelime tekrarı bitti. %d kelime tekrar ettin.",
        doneKnown = "Kelime tekrarı bitti. %d kelime tekrar ettin, %d tanesini bildin.",
    )
}

private suspend fun LessonContext.wordRound(
    words: List<Word>,
    title: String,
    empty: String,
    done: String = "Kelime turu bitti. %d kelime çalıştın.",
    doneKnown: String = "Kelime turu bitti. %d kelime çalıştın, %d tanesini bildin.",
    /** Words asked Turkish to English. By default: words you knew last time (box 1 and up). */
    reverse: (Word) -> Boolean = { (store.value.words[it.w]?.box ?: 0) >= 1 },
) {
    val queue = words.toMutableList()
    if (queue.isEmpty()) {
        tr(empty)
        return
    }
    val total = queue.size
    show(title, "$total kelime")
    tr("$title. ${queue.size} kelime.")
    if (store.value.seenWords < 20) {
        tr("Kelimeyi biliyorsan ileri, bilmiyorsan geri tuşuna bas.")
    }
    if (!store.value.speakHintDone && queue.any(reverse)) {
        tr(
            if (voiceOn) "Bazı kelimelerin Türkçesini söyleyeceğim. O zaman ${learning.acc} sesli söyle, ben kontrol edeyim."
            else "Bazı kelimelerin Türkçesini söyleyeceğim. ${learning.acc} düşün, sonra ben söyleyeceğim."
        )
        store.update { it.copy(speakHintDone = true) }
    }
    if (voiceOn && !store.value.voiceHintDone) {
        tr("İstersen konuşarak da cevap verebilirsin. Biliyorum, bilmiyorum ya da tekrar de.")
        store.update { it.copy(voiceHintDone = true) }
    }

    var known = 0
    var index = 0
    val retried = mutableSetOf<String>()
    // In the warm-up a new word is taught first and asked a few words later.
    val teach = warmupActive()
    var taught = 0
    while (index < queue.size) {
        val word = queue[index]
        index++
        val isNew = word.w !in store.value.words
        if (teach && isNew) {
            teachWord(word, first = taught < 2)
            taught++
            queue.add(minOf(queue.size, index + 2), word)
            gap(600)
            continue
        }
        val answer = if (!isNew && reverse(word)) produceWord(word, hint = index <= 3) else askWord(word, promptHint = index <= 3)
        trip.word(isNew = isNew, knew = when (answer) { Input.NEXT -> true; Input.PREV -> false; else -> null })
        when (answer) {
            Input.NEXT -> {
                known++
                grade(word, knew = true)
                store.addXp(5)
            }
            Input.PREV -> {
                grade(word, knew = false)
                store.addXp(1)
                // Bring it back a few words later, once.
                if (retried.add(word.w)) queue.add(minOf(queue.size, index + 4), word)
            }
            else -> grade(word, knew = null)
        }
    }
    store.markActiveToday()
    tr(if (known > 0) doneKnown.format(total, known) else done.format(total))
}

private suspend fun LessonContext.askWord(word: Word, promptHint: Boolean): Input? {
    clearInput()
    show(word.w, "…")
    say(word.w, Lang.EN, factor = 0.9f)
    gap(700)
    say(word.w, Lang.EN, factor = 0.8f, interruptible = true)
    // Thinking time. An early answer counts; "tekrar" says the word once more.
    var early = awaitInput(3_500)
    if (early == Input.REPEAT) {
        clearInput()
        say(word.w, Lang.EN, factor = 0.7f)
        early = awaitInput(3_500).takeIf { it != Input.REPEAT }
    }
    show(word.w, word.tr)
    tr(word.tr)
    if (early == Input.NEXT) {
        gap(300)
        return early
    }
    gap(300)
    say(word.ex, Lang.EN, factor = 0.9f, interruptible = early == null)
    if (early != null) return early
    val hint = when {
        !promptHint -> "Biliyor muydun?"
        voiceOn -> "Biliyor muydun? Biliyorum ya da bilmiyorum de."
        else -> "Biliyor muydun? Evetse ileri, hayırsa geri."
    }
    tr(hint, interruptible = true)
    return awaitAnswer(6_000) {
        say(word.w, Lang.EN, factor = 0.8f)
        tr(word.tr)
        say(word.ex, Lang.EN, factor = 0.8f)
        tr("Biliyor muydun?")
    }
}

private fun LessonContext.grade(word: Word, knew: Boolean?) {
    log(Skill.VOCAB, "word", word.w, knew, word.tp)
    val today = ProgressStore.today()
    store.update { p ->
        val old = p.words[word.w] ?: WordState()
        val box = when (knew) {
            true -> (old.box + 1).coerceAtMost(INTERVALS.size - 1)
            false -> 0
            null -> old.box
        }
        val due = today + if (knew == null) 1 else INTERVALS[box]
        val state = old.copy(
            box = box,
            due = due,
            seen = old.seen + 1,
            right = old.right + if (knew == true) 1 else 0,
        )
        p.copy(words = p.words + (word.w to state))
    }
}

/**
 * Due reviews first, then new words from the learner's level upwards.
 * With a theme picked, new words come from that theme and its reviews go first.
 */
private fun LessonContext.buildQueue(size: Int, newWords: Int): List<Word> {
    val p = store.value
    val today = ProgressStore.today()
    val all = content.allWords()
    val byWord = all.associateBy { it.w }
    val topic = p.wordTopic
    val due = p.words.entries
        .filter { it.value.due <= today }
        .sortedWith(compareBy({ it.value.box }, { it.value.due }))
        .mapNotNull { byWord[it.key] }
        .sortedBy { if (topic.isNotEmpty() && it.tp == topic) 0 else 1 }
    val fresh = freshWords()
    val reviews = due.take(size - minOf(newWords, fresh.size))
    val news = fresh.take(size - reviews.size)
    // Mix: a new word after every two reviews.
    val out = mutableListOf<Word>()
    val r = reviews.iterator()
    val n = news.iterator()
    while (r.hasNext() || n.hasNext()) {
        repeat(2) { if (r.hasNext()) out.add(r.next()) }
        if (n.hasNext()) out.add(n.next())
    }
    return out
}

/** Studied words for a review session: ones you knew first, then the rest; weakest and oldest first. */
private fun LessonContext.reviewQueue(size: Int): List<Word> {
    val byWord = content.allWords().associateBy { it.w }
    return store.value.words.entries
        .sortedWith(compareBy({ if (it.value.right > 0) 0 else 1 }, { it.value.box }, { it.value.due }))
        .mapNotNull { byWord[it.key] }
        .take(size)
}

/** Unseen words to teach next, in order. */
private fun LessonContext.freshWords(): List<Word> {
    val p = store.value
    if (p.warmup == Warmup.ACTIVE) {
        // Warm-up words in their teaching order, before anything else (and before a theme).
        freshWarmupWords().ifEmpty { null }?.let { return it }
    }
    val start = levelIndex(p.level)
    val unseen = content.allWords().filter { it.w !in p.words }
    if (p.wordTopic.isNotEmpty()) {
        val themed = unseen.filter { it.tp == p.wordTopic }
            // The learner's level and above first, easier theme words after.
            .sortedBy { if (levelIndex(it.lv) >= start) levelIndex(it.lv) - start else 10 + start - levelIndex(it.lv) }
        if (themed.isNotEmpty()) return themed
    }
    return unseen.filter { levelIndex(it.lv) >= start }
}

/** How many unseen words are left from the learner's level upwards. */
fun LessonContext.unseenWordsAhead(): Int = freshWords().size

/** The lowest level that still has fewer than [min] unseen words. */
fun LessonContext.levelNeedingWords(min: Int = 20): String? {
    val p = store.value
    for (i in levelIndex(p.level) until LEVELS.size) {
        val level = LEVELS[i]
        if (content.wordsAt(level).count { it.w !in p.words } < min) return level
    }
    return null
}

/** True when the picked theme is running low on new words. */
fun LessonContext.topicNeedsWords(min: Int = 15): Boolean {
    val p = store.value
    if (p.wordTopic.isEmpty()) return false
    return content.allWords().count { it.tp == p.wordTopic && it.w !in p.words } < min
}

/** Studied words whose review is due today or earlier. */
fun LessonContext.dueWordCount(): Int {
    val today = ProgressStore.today()
    return store.value.words.values.count { it.due <= today }
}
