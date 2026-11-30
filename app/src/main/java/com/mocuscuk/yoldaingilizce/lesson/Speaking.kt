package com.mocuscuk.yoldaingilizce.lesson

import com.mocuscuk.yoldaingilizce.ai.AiClient
import com.mocuscuk.yoldaingilizce.audio.Lang
import com.mocuscuk.yoldaingilizce.audio.VoiceCommands
import com.mocuscuk.yoldaingilizce.data.BuildItem
import com.mocuscuk.yoldaingilizce.data.GrammarTopic
import com.mocuscuk.yoldaingilizce.data.Word
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Collections

/** How many built sentences are remembered, so new ones come first. */
private const val MAX_BUILD_ASKED = 2000

/** Ask the AI for more sentences when a topic has fewer unused ones than this. */
private const val BUILD_MIN = 6

/** Topics with a sentence request in flight. */
private val buildGenerating: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())

/**
 * "Türkçeden İngilizceye": first the Turkish of words you studied, you say the English;
 * then short Turkish sentences on your grammar topic, you say them in English.
 */
suspend fun LessonContext.speakRound() {
    show("Türkçeden İngilizceye", "Kelime ve cümle")
    tr("Türkçeden İngilizceye. Ben Türkçesini söyleyeceğim, sen İngilizcesini söyle.")
    speakWordsRound(size = 12)
    gap(800)
    buildRound(count = 6, fetchIfEmpty = true)
}

/**
 * One word, Turkish to English. With voice answers the learner says the English word
 * and speech recognition checks it. Without, there is a moment to think, the answer is
 * said, and the learner presses known or not known.
 * Returns NEXT (knew it), PREV (did not) or null (no answer).
 */
internal suspend fun LessonContext.produceWord(word: Word, hint: Boolean): Input? {
    clearInput()
    show(word.tr, "İngilizcesi?")
    tr("${word.tr}. İngilizcesi?")
    if (!voiceOn) return produceWordByButtons(word, hint)

    var heard = listenText(Lang.EN, 7_000, longSpeech = false)
    if (heard is Heard.Speech && !matchesWord(word.w, heard.all) && commandIn(heard.all) == VoiceCommands.Command.REPEAT) {
        tr(word.tr)
        heard = listenText(Lang.EN, 7_000, longSpeech = false)
    }
    return when (heard) {
        is Heard.Speech -> {
            if (matchesWord(word.w, heard.all)) {
                show(word.w, "✓ ${word.tr}")
                tr("Doğru.")
                say(word.w, Lang.EN, factor = 0.9f)
                return Input.NEXT
            }
            when (commandIn(heard.all)) {
                VoiceCommands.Command.END -> throw EndTrip()
                VoiceCommands.Command.NO -> {
                    reveal(word)
                    noteMistake("word", word.tr, "", word.w, "")
                    return Input.PREV
                }
                else -> Unit
            }
            show(word.w, "Duyduğum: ${heard.text}")
            tr("Doğrusu:")
            say(word.w, Lang.EN, factor = 0.85f)
            say(word.ex, Lang.EN, factor = 0.9f, interruptible = true)
            // Speech recognition can mishear a single word: let the driver overrule it.
            if (hint) tr("Doğru söylediysen ve ben yanlış duyduysam ileri tuşuna bas.", interruptible = true)
            if (awaitButton(2_500) == Input.NEXT) {
                tr("Tamam, doğru sayıyorum.")
                return Input.NEXT
            }
            noteMistake("word", word.tr, heard.text, word.w, "")
            return Input.PREV
        }
        is Heard.Button -> {
            reveal(word)
            if (heard.input == Input.PREV) noteMistake("word", word.tr, "", word.w, "")
            return heard.input.takeIf { it == Input.NEXT || it == Input.PREV }
        }
        Heard.Silence -> {
            reveal(word)
            tr("Biliyor muydun? Biliyorum ya da bilmiyorum de.", interruptible = true)
            val answer = awaitAnswer(6_000) { reveal(word) }
            if (answer == Input.PREV) noteMistake("word", word.tr, "", word.w, "")
            return answer
        }
    }
}

private suspend fun LessonContext.produceWordByButtons(word: Word, hint: Boolean): Input? {
    // Thinking time; an early press counts as the answer.
    val early = awaitInput(4_000)
    reveal(word)
    val answer = early?.takeIf { it == Input.NEXT || it == Input.PREV } ?: run {
        tr(if (hint) "Bildin mi? Bildiysen ileri, bilmediysen geri." else "Bildin mi?", interruptible = true)
        awaitAnswer(6_000) { reveal(word) }
    }
    if (answer == Input.PREV) noteMistake("word", word.tr, "", word.w, "")
    return answer
}

private suspend fun LessonContext.reveal(word: Word) {
    show(word.w, word.tr)
    say(word.w, Lang.EN, factor = 0.9f)
    gap(300)
    say(word.w, Lang.EN, factor = 0.8f, interruptible = true)
    say(word.ex, Lang.EN, factor = 0.9f, interruptible = true)
}

/**
 * Sentence building: a short Turkish sentence on the current grammar topic is said,
 * the learner says it in English, and the AI checks it and corrects it with a short
 * Turkish note. Mistakes go into the error notebook. Without voice answers (or without
 * a connection) the learner thinks, hears a good answer and says if they got it.
 * With [fetchIfEmpty], waits a little for new sentences when none are stored.
 */
suspend fun LessonContext.buildRound(count: Int = 4, fetchIfEmpty: Boolean = false) {
    val topic = buildTopic()
    var items = nextBuildItems(topic, count)
    if (items.isEmpty() && fetchIfEmpty && ai.configured) {
        show("Cümle kurma", "Cümleler hazırlanıyor…")
        tr("Cümleler hazırlanıyor, bir saniye.")
        withTimeoutOrNull(30_000) { quietly { content.expandBuild(ai, topic) } }
        items = nextBuildItems(topic, count)
    }
    requestMoreBuild(topic)
    if (items.isEmpty()) {
        if (fetchIfEmpty) {
            tr(
                if (ai.configured) "Şu an cümle hazırlayamadım. İnternet olunca tekrar dene."
                else "Cümle kurma için yapay zekanın bağlı olması gerekiyor."
            )
        }
        return
    }
    show("Cümle kurma", topic.title)
    tr("Cümle kurma. Konu: ${topic.tr}. Türkçe bir cümle söyleyeceğim, sen İngilizcesini söyle.")
    if (!voiceOn) tr("Düşün, sonra doğrusunu söyleyeceğim. Bildiysen ileri, bilmediysen geri tuşuna bas.")

    var right = 0
    var done = 0
    for (item in items) {
        val result = buildOne(topic, item) ?: continue
        done++
        trip.built(result)
        if (result) {
            right++
            store.addXp(12)
        } else {
            store.addXp(2)
        }
        gap(500)
    }
    store.markActiveToday()
    if (done > 0) tr("Cümle kurma bitti. $done cümleden $right tanesi doğru.")
}

/** One sentence. Returns true (right), false (wrong) or null (skipped). */
private suspend fun LessonContext.buildOne(topic: GrammarTopic, item: BuildItem): Boolean? {
    rememberBuild(item)
    clearInput()
    show(item.tr, "İngilizcesi?")
    tr(item.tr)
    if (!voiceOn) return buildByButtons(topic, item)

    var heard = listenText(Lang.EN, 12_000)
    var tries = 0
    while (tries < 2) {
        val again = when (heard) {
            Heard.Silence -> true
            is Heard.Speech -> isOnlyRepeat(heard.text)
            else -> false
        }
        if (!again) break
        tries++
        if (heard == Heard.Silence && tries == 1) tr("Acele etme, bir daha söylüyorum.")
        tr(item.tr)
        heard = listenText(Lang.EN, 12_000)
    }
    return when (heard) {
        Heard.Silence -> {
            tr("Şöyle söylenir:")
            say(item.en, Lang.EN, factor = 0.9f)
            null
        }
        is Heard.Button -> {
            tr("Şöyle söylenir:")
            show(item.en, item.tr)
            say(item.en, Lang.EN, factor = 0.9f)
            if (heard.input == Input.PREV) {
                noteMistake("build", item.tr, "", item.en, "", topic.id)
                false
            } else {
                null
            }
        }
        is Heard.Speech -> {
            if (VoiceCommands.isEndOfChat(heard.text) && heard.text.split(" ").size <= 2) throw EndTrip()
            show("Sen", heard.text)
            checkBuilt(topic, item, heard)
        }
    }
}

private suspend fun LessonContext.checkBuilt(topic: GrammarTopic, item: BuildItem, heard: Heard.Speech): Boolean? {
    if (heard.all.any { sameAnswer(it, item.en) }) {
        praise(item.en)
        return true
    }
    val check = if (ai.configured) askCheck(topic, item, heard.all) else null
    if (check == null) {
        // No connection: the learner compares with a good answer.
        tr("Şu an kontrol edemiyorum. Doğrusu şöyle:")
        show(item.en, item.tr)
        say(item.en, Lang.EN, factor = 0.9f)
        tr("Böyle mi söyledin? Evetse biliyorum, değilse bilmiyorum de.", interruptible = true)
        val answer = awaitAnswer(6_000) { say(item.en, Lang.EN, factor = 0.85f) }
        if (answer == Input.PREV) noteMistake("build", item.tr, heard.text, item.en, "", topic.id)
        return when (answer) {
            Input.NEXT -> true
            Input.PREV -> false
            else -> null
        }
    }
    if (check.ok) {
        praise(check.fixed.ifBlank { item.en }.takeUnless { sameAnswer(it, heard.text) })
        return true
    }
    val fixed = check.fixed.ifBlank { item.en }
    show("Doğrusu", fixed)
    tr("Küçük bir düzeltme. Doğrusu:")
    say(fixed, Lang.EN, factor = 0.9f)
    if (check.note.isNotBlank()) tr(check.note)
    noteMistake("build", item.tr, heard.text, fixed, check.note, topic.id)
    // Saying the right sentence once helps it stick. Nothing is graded here.
    tr("Sen de bir kez söyle.")
    when (val again = listenText(Lang.EN, 9_000)) {
        is Heard.Speech -> if (again.all.any { sameAnswer(it, fixed) }) tr("Güzel.") else say(fixed, Lang.EN, factor = 0.85f)
        else -> Unit
    }
    return false
}

private suspend fun LessonContext.praise(another: String?) {
    show("Doğru ✓", another ?: "")
    tr("Doğru, aferin!")
    if (another != null) {
        tr("Şöyle de söylenebilir:")
        say(another, Lang.EN, factor = 0.9f)
    }
}

private suspend fun LessonContext.buildByButtons(topic: GrammarTopic, item: BuildItem): Boolean? {
    val early = awaitInput(8_000)
    show(item.en, item.tr)
    tr("İngilizcesi:")
    say(item.en, Lang.EN, factor = 0.9f)
    gap(400)
    say(item.en, Lang.EN, factor = 0.8f, interruptible = true)
    val answer = early?.takeIf { it == Input.NEXT || it == Input.PREV } ?: run {
        tr("Bildin mi?", interruptible = true)
        awaitAnswer(6_000) { say(item.en, Lang.EN, factor = 0.8f) }
    }
    if (answer == Input.PREV) noteMistake("build", item.tr, "", item.en, "", topic.id)
    return when (answer) {
        Input.NEXT -> true
        Input.PREV -> false
        else -> null
    }
}

private suspend fun LessonContext.askCheck(topic: GrammarTopic, item: BuildItem, said: List<String>): AiClient.Check? {
    show("Cümle kurma", "Kontrol ediliyor…")
    return try {
        ai.checkSentence(item.tr, item.en, said, topic.lv, topic)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        android.util.Log.w("Speaking", "check failed", e)
        null
    }
}

/** The topic to build sentences on: the current ladder topic, or a weak one in mixed review. */
private fun LessonContext.buildTopic(): GrammarTopic {
    val p = store.value
    if (!p.grammarMixed) return currentTopic()
    val weak = (p.grammarWeak + p.grammarMistakes.entries.sortedByDescending { it.value }.take(5).map { it.key })
        .mapNotNull { content.topicById(it) }
    return (weak.ifEmpty { content.topics }).random()
}

/** Unused sentences first; when all were used, the oldest ones again. */
private fun LessonContext.nextBuildItems(topic: GrammarTopic, count: Int): List<BuildItem> {
    val all = content.buildItemsFor(topic.id)
    val asked = store.value.buildAsked
    val fresh = all.filter { it.tr.hashCode() !in asked }.shuffled()
    if (fresh.size >= count) return fresh.take(count)
    val old = all.filter { it.tr.hashCode() in asked }.sortedBy { asked.indexOf(it.tr.hashCode()) }
    return (fresh + old).take(count)
}

private fun LessonContext.rememberBuild(item: BuildItem) {
    val h = item.tr.hashCode()
    store.update { it.copy(buildAsked = (it.buildAsked - h + h).takeLast(MAX_BUILD_ASKED)) }
}

/** Fetches more sentences for this topic in the background when few unused ones are left. */
private fun LessonContext.requestMoreBuild(topic: GrammarTopic) {
    if (!ai.configured) return
    val asked = store.value.buildAsked
    if (content.buildItemsFor(topic.id).count { it.tr.hashCode() !in asked } >= BUILD_MIN) return
    if (!buildGenerating.add(topic.id)) return
    scope.launch {
        try {
            quietly { content.expandBuild(ai, topic) }
        } finally {
            buildGenerating.remove(topic.id)
        }
    }
}

/** Background fill while there is signal, called with the other prefetches. */
fun LessonContext.prefetchBuild() = requestMoreBuild(buildTopic())

/** True when a short sentence round can run now (voice on, or sentences stored for buttons). */
fun LessonContext.canBuild(): Boolean =
    content.buildItemsFor(buildTopic().id).isNotEmpty() || ai.configured

private fun commandIn(all: List<String>): VoiceCommands.Command? = VoiceCommands.parse(all.take(1))

private fun isOnlyRepeat(text: String): Boolean =
    text.trim().split(Regex("\\s+")).size <= 2 && VoiceCommands.parse(listOf(text)) == VoiceCommands.Command.REPEAT

/** Lowercase letters, digits and apostrophes only, single spaces. */
private fun norm(s: String): String =
    s.lowercase().replace("’", "'").replace(Regex("[^a-z0-9' ]"), " ").replace(Regex("\\s+"), " ").trim()

internal fun sameAnswer(a: String, b: String): Boolean {
    fun n(s: String) = norm(s).replace("'", "")
    return n(a) == n(b)
}

/**
 * True when one of the transcripts says the word. Articles and "to" in front are ignored,
 * the word may come inside a short phrase ("the time"), and one letter off is
 * forgiven in longer words (speech recognition slips).
 */
internal fun matchesWord(target: String, heard: List<String>): Boolean {
    fun strip(s: String) = norm(s).replace(Regex("^(to|a|an|the) "), "")
    val t = strip(target)
    if (t.isEmpty()) return false
    return heard.any { raw ->
        val h = strip(raw)
        h == t ||
            " $h ".contains(" $t ") && h.split(" ").size <= t.split(" ").size + 2 ||
            (t.length >= 5 && editDistance(h, t) <= 1)
    }
}

private fun editDistance(a: String, b: String): Int {
    if (kotlin.math.abs(a.length - b.length) > 1) return 2
    val prev = IntArray(b.length + 1) { it }
    val cur = IntArray(b.length + 1)
    for (i in 1..a.length) {
        cur[0] = i
        for (j in 1..b.length) {
            cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
        }
        cur.copyInto(prev)
    }
    return prev[b.length]
}
