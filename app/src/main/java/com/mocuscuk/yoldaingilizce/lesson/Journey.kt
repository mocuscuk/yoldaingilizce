package com.mocuscuk.yoldaingilizce.lesson

import android.os.SystemClock
import com.mocuscuk.yoldaingilizce.data.ProgressStore
import com.mocuscuk.yoldaingilizce.data.Skill
import com.mocuscuk.yoldaingilizce.data.SkillScores
import com.mocuscuk.yoldaingilizce.data.TripPlan
import com.mocuscuk.yoldaingilizce.data.UsageDays
import com.mocuscuk.yoldaingilizce.data.Warmup
import com.mocuscuk.yoldaingilizce.data.learning
import com.mocuscuk.yoldaingilizce.data.wordTopic
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Time kind of the error notebook blocks in [com.mocuscuk.yoldaingilizce.data.TripSummary.seconds]. */
const val ERRORS_KIND = "ERRORS"

/** A block shorter than this did nothing (no words, no sentences ready): it sits out a few blocks. */
private const val EMPTY_BLOCK_MS = 5_000L

/** How many blocks an empty block sits out before it is tried again. */
private const val COOLDOWN = 3

/** At least this many other blocks between two error notebook blocks, so mistakes do not take over the trip. */
private const val ERRORS_GAP = 2

/** At most this many error notebook sentences in one trip; the rest wait for the next drive. */
private const val ERRORS_PER_TRIP = 12

/** Due words at the start of a trip that get their own review block first. */
private const val DUE_WORDS_FIRST = 5

/**
 * One short piece of the journey, about two to four minutes, for one skill.
 * [available] says if it can run now; [run] plays it.
 */
class JourneyBlock(
    val skill: Skill,
    val available: LessonContext.() -> Boolean = { true },
    val run: suspend LessonContext.() -> Unit,
)

/**
 * The blocks the journey picks from, one per skill.
 * A new mode becomes part of the journey by adding its block here with the skill it trains;
 * its answers count towards that skill when it calls [LessonContext.log] with it.
 */
fun journeyBlocks(): List<JourneyBlock> = listOf(
    JourneyBlock(Skill.VOCAB) {
        vocabRound(size = 8, newWords = if (inWarmup()) Warmup.NEW_PER_ROUND else 3)
    },
    JourneyBlock(Skill.GRAMMAR) { grammarRound(questions = 5) },
    JourneyBlock(Skill.LISTENING) { listeningRound(dialogues = 1) },
    // In the warm-up only single words are said from Turkish, no sentences.
    JourneyBlock(Skill.SPEAKING, available = { (!inWarmup() && canBuild()) || store.value.seenWords >= 5 }) {
        if (!inWarmup() && canBuild()) buildRound(count = 3) else speakWordsRound(size = 6)
    },
    // A short role play; needs the AI and the microphone.
    JourneyBlock(Skill.COMMUNICATION, available = { ai.configured && voiceOn && ai.creditsLeft() }) { scenario(short = true) },
)

/** True while the warm-up stage is on (as last brought up to date by [warmupActive]). */
private fun LessonContext.inWarmup(): Boolean = store.value.warmup == Warmup.ACTIVE

/** Turkish name of a skill (or of the error notebook), for the spoken summary. */
fun skillName(kind: String): String = when (kind) {
    Skill.VOCAB.name -> "kelime"
    Skill.GRAMMAR.name -> "gramer"
    Skill.LISTENING.name -> "dinleme"
    Skill.SPEAKING.name -> "Türkçeden ${learning.dat} konuşma"
    Skill.COMMUNICATION.name -> "iletişim"
    ERRORS_KIND -> "hata defteri"
    else -> kind.lowercase()
}

/**
 * The commute mode: on the first drive it asks whether to start from A1 or take the placement test,
 * then short blocks until you stop.
 * Each block is a few minutes, so stopping after five minutes still covers what matters most:
 *  1. Error notebook sentences that are due, a few at a time with other blocks in between
 *     ([ERRORS_GAP]) and at most [ERRORS_PER_TRIP] per trip.
 *  2. Due word reviews, when there are several (once per trip, at the start).
 *  3. The weakest skill.
 * After that the next block is drawn by chance, weak skills more often, every skill now and then.
 * Every answer is saved as it is given, so stopping at any moment loses nothing.
 */
suspend fun LessonContext.journey(greet: Boolean = true) {
    if (!store.value.placementDone && store.value.placement == null) {
        // A language not started yet: ask instead of forcing the test on someone who knows none of it.
        if (wantsPlacement()) placementTest() else startFromZeroNow()
    } else if (!store.value.placementDone) {
        tr("Merhaba!")
        placementTest()
    } else if (store.value.placement != null) {
        tr("Merhaba! Yarım kalan seviye testini bitirelim.")
        placementTest()
    } else if (greet) {
        tr("Merhaba! Yolculuk modu başlıyor. " + UsageDays.spokenToday(store.value, learning, ProgressStore.today()))
        lastTripRecap()
        wordTopic(store.value.wordTopic)?.let { tr("Kelime konusu: ${it.tr}.") }
    }
    // A beginner starts with the warm-up: words and short phrases only, see [Warmup].
    if (warmupActive()) warmupIntro()
    seedSkillScores()
    // Monday, or the first drive after it: last week's report and this week's focus.
    if (store.value.placementDone && store.value.placement == null) weeklyReport()
    val focus = weeklyFocus()
    val blocks = journeyBlocks()
    val history = mutableListOf<Skill>()
    val restUntil = mutableMapOf<Skill, Int>()
    // The first block may be the error notebook; after that at least ERRORS_GAP other blocks in between.
    var sinceErrors = ERRORS_GAP
    var errorsAsked = 0
    var dueWordsChecked = false
    var weakestDone = false
    while (true) {
        prefetch()
        // 1. Due error notebook sentences, a few at a time, every few blocks, up to a limit per trip.
        if (sinceErrors >= ERRORS_GAP && errorsAsked < ERRORS_PER_TRIP && memory.dueErrors(1).isNotEmpty()) {
            sinceErrors = 0
            val max = minOf(4, ERRORS_PER_TRIP - errorsAsked)
            timed(ERRORS_KIND) { errorsAsked += errorReview(max = max, standalone = false) }
            gap(800)
            continue
        }
        // 2. Many due words at the start of the trip: review them before anything new.
        if (!dueWordsChecked) {
            dueWordsChecked = true
            if (dueWordCount() >= DUE_WORDS_FIRST) {
                playBlock(Skill.VOCAB, history, restUntil) { vocabRound(size = 8, newWords = 0) }
                sinceErrors++
                continue
            }
        }
        // 3. The weakest skill first, then a weighted draw.
        val ready = blocks.filter {
            (restUntil[it.skill] ?: 0) <= history.size && warmupAllows(it.skill) && it.available(this)
        }
        if (ready.isEmpty()) {
            // Nothing can run right now (should not happen): wait a moment and try again.
            restUntil.clear()
            gap(3_000)
            continue
        }
        val scores = TripPlan.withFocus(Skill.entries.associateWith { SkillScores.score(store.value.skillRecent, it) }, focus)
        val skills = ready.map { it.skill }
        val firstPick = !weakestDone
        weakestDone = true
        val skill = if (firstPick) {
            // After the due word review, the weakest of the other skills.
            TripPlan.weakest(skills.filter { it !in history }.ifEmpty { skills }, scores)
        } else {
            TripPlan.next(skills, scores, history)
        } ?: skills.first()
        if (firstPick && skill == focus) tr("Şimdi bu haftanın odağı: ${skillName(skill.name)}.")
        else if (firstPick && scores[skill] != null) tr("Şimdi en çok zorlandığın alan: ${skillName(skill.name)}.")
        val block = ready.first { it.skill == skill }
        val knownBefore = Warmup.known(store.value)
        playBlock(skill, history, restUntil) { block.run(this) }
        sinceErrors++
        if (store.value.warmup == Warmup.ACTIVE) {
            warmupMilestone(knownBefore)
            warmupActive()
        }
        if (history.size == 3) tr("Yolculuk bitince bitir de, ya da ekrandaki bitir tuşuna bas, özetini söyleyeyim.")
    }
}

/** Plays one skill block, notes it in [history], and rests it a few blocks when it had nothing to play. */
private suspend inline fun LessonContext.playBlock(
    skill: Skill,
    history: MutableList<Skill>,
    restUntil: MutableMap<Skill, Int>,
    block: () -> Unit,
) {
    val ms = timed(skill.name, block)
    history.add(skill)
    if (ms < EMPTY_BLOCK_MS) restUntil[skill] = history.size + COOLDOWN
    gap(800)
}

/**
 * Runs one block and adds its time to the trip, also when the lesson is stopped in the
 * middle (the trip is saved again then). Returns how long it took.
 */
private suspend inline fun LessonContext.timed(kind: String, block: () -> Unit): Long {
    val start = SystemClock.elapsedRealtime()
    try {
        block()
    } finally {
        val ms = SystemClock.elapsedRealtime() - start
        trip.addTime(kind, (ms / 1000).toInt())
        trip.save()
    }
    return SystemClock.elapsedRealtime() - start
}

/** The first time: fills the skill scores from answers logged before they existed. */
private suspend fun LessonContext.seedSkillScores() {
    if (store.value.skillSeeded) return
    val now = YearMonth.now()
    val old = runCatching {
        withContext(Dispatchers.IO) { events.read(now.minusMonths(1)) + events.read(now) }
    }.getOrDefault(emptyList())
    val seeded = SkillScores.fromEvents(old.sortedBy { it.t })
    store.update { p ->
        // Answers given since then (none, usually) go after the old ones.
        var merged = seeded
        for ((skill, list) in p.skillRecent) {
            merged = merged + (skill to (merged[skill].orEmpty() + list).takeLast(SkillScores.KEEP))
        }
        p.copy(skillRecent = merged, skillSeeded = true)
    }
}

/** When the last drive ended without its summary (car turned off), say it briefly now. */
private suspend fun LessonContext.lastTripRecap() {
    val last = store.value.lastTrip ?: return
    if (last.spoken || last.empty || ProgressStore.today() - last.day > 2) return
    tr("Geçen yolculuktan kısa bir not.")
    tripLines(last).take(2).forEach { tr(it.replace("Bu yolculukta", "Geçen yolculukta")) }
    store.update { it.copy(lastTrip = last.copy(spoken = true)) }
}

/** Fetches more AI content in the background while there is signal. */
private fun LessonContext.prefetch() {
    if (!ai.configured) return
    scope.launch {
        quietly {
            val p = store.value
            val topic = wordTopic(p.wordTopic)
            if (topic != null && topicNeedsWords()) {
                content.expandWords(ai, p.level, count = 25, topic = topic)
            } else {
                levelNeedingWords()?.let { content.expandWords(ai, it) }
            }
        }
        quietly { prefetchGrammar() }
        quietly { prefetchBuild() }
    }
}
