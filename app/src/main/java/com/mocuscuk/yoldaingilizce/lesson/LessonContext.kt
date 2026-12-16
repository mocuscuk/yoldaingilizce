package com.mocuscuk.yoldaingilizce.lesson

import android.os.SystemClock
import android.util.Log
import com.mocuscuk.yoldaingilizce.ai.AiClient
import com.mocuscuk.yoldaingilizce.audio.Ear
import com.mocuscuk.yoldaingilizce.audio.Lang
import com.mocuscuk.yoldaingilizce.audio.LongAnswer
import com.mocuscuk.yoldaingilizce.audio.Speaker
import com.mocuscuk.yoldaingilizce.audio.VoiceCommands
import com.mocuscuk.yoldaingilizce.data.ContentRepository
import com.mocuscuk.yoldaingilizce.data.EventLog
import com.mocuscuk.yoldaingilizce.data.Languages
import com.mocuscuk.yoldaingilizce.data.LearningEvent
import com.mocuscuk.yoldaingilizce.data.MemoryStore
import com.mocuscuk.yoldaingilizce.data.ProgressStore
import com.mocuscuk.yoldaingilizce.data.ReportStore
import com.mocuscuk.yoldaingilizce.data.Skill
import com.mocuscuk.yoldaingilizce.data.SkillScores
import com.mocuscuk.yoldaingilizce.data.TripTracker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Turkish speech rate (1.0 = engine default). */
private const val TR_RATE = 1.2f

/**
 * What the driver can "say": with the steering wheel buttons (NEXT, PREV)
 * or by voice ("biliyorum", "bilmiyorum", "tekrar", and "anlat" in grammar).
 * DELETE ("sil") removes a sentence from the error notebook.
 */
enum class Input { NEXT, PREV, REPEAT, EXPLAIN, DELETE }

/** Thrown when the driver says "bitir": the lesson stops and the trip summary is spoken. */
class EndTrip : Exception("Trip ended by voice")

/** What came back while waiting for the driver to talk. */
sealed interface Heard {
    /** [all] holds every transcript the recognizer offered, best first. */
    data class Speech(val text: String, val all: List<String> = listOf(text)) : Heard
    data class Button(val input: Input) : Heard
    data object Silence : Heard
}

/**
 * Everything a lesson needs: speech, the car buttons, pause/resume and storage.
 * Lessons are plain suspend functions that run on the main thread.
 */
class LessonContext(
    val speaker: Speaker,
    val store: ProgressStore,
    val content: ContentRepository,
    val ai: AiClient,
    val trip: TripTracker,
    /** Error notebook, grammar retry queue and trip history. */
    val memory: MemoryStore,
    /** Every answer, one line each. */
    val events: EventLog,
    /** Weekly progress aggregates and the weekly report's focus skill. */
    val reports: ReportStore,
    /** Speech recognition, or null when voice answers are switched off. */
    private val ear: Ear?,
    /** For background work that must not hold up the lesson. */
    val scope: CoroutineScope,
    private val onDisplay: (title: String, subtitle: String) -> Unit,
) {
    private val paused = MutableStateFlow(false)
    private val input = MutableStateFlow<Input?>(null)
    private val ended = MutableStateFlow(false)
    private object PauseEvent
    private object EndEvent

    /** True after "bitir" (voice or button). */
    val endRequested: Boolean get() = ended.value

    fun press(i: Input) {
        input.value = i
    }

    fun setPaused(p: Boolean) {
        paused.value = p
        if (p) speaker.stop()
    }

    fun clearInput() {
        input.value = null
    }

    /** True when a button press (or voice command) is waiting to be read. */
    val hasPendingInput: Boolean get() = input.value != null

    /** When true, saying "anlat" returns [Input.EXPLAIN]. Only grammar questions use it. */
    var acceptExplain: Boolean = false

    /** When true, saying "sil" returns [Input.DELETE]. Only the error notebook uses it. */
    var acceptDelete: Boolean = false

    /** Writes one answer to the event log. Never fails. */
    fun log(skill: Skill, kind: String, item: String, ok: Boolean?, topic: String = "") {
        runCatching { events.log(LearningEvent(System.currentTimeMillis(), skill, kind, item.take(300), ok, topic, Languages.current.code)) }
        if (ok != null && SkillScores.counts(kind)) {
            runCatching { store.update { it.copy(skillRecent = SkillScores.add(it.skillRecent, skill, ok)) } }
        }
    }

    fun show(title: String, subtitle: String) = onDisplay(title, subtitle)

    /** True when voice answers can be used right now. */
    val voiceOn: Boolean get() = ear != null && store.value.voice && ear.available

    /**
     * Speech rate. The "slow speech" setting only slows English, which the
     * listener is learning. Turkish instructions are spoken a bit faster than
     * normal, since the default Turkish voice sounds sluggish.
     */
    private fun rate(lang: Lang, factor: Float): Float = when (lang) {
        Lang.TR -> TR_RATE * factor
        else -> (if (store.value.slow) 0.75f else 1.0f) * factor
    }

    /**
     * Speaks text. If paused in the middle, it says the sentence again on resume.
     * When [interruptible], a button press cuts it short (the press stays queued).
     * [pitch] changes the voice, so the two people in a dialogue sound different.
     */
    suspend fun say(text: String, lang: Lang = Lang.EN, factor: Float = 1f, interruptible: Boolean = false, pitch: Float = 1f) {
        while (true) {
            if (ended.value) throw EndTrip()
            paused.first { !it }
            if (ended.value) throw EndTrip()
            if (interruptible && input.value != null) return
            val done = if (interruptible) {
                coroutineScope {
                    val speech = async { speaker.speak(text, lang, rate(lang, factor), pitch) }
                    val watcher = launch {
                        input.first { it != null }
                        speaker.stop()
                    }
                    val r = speech.await()
                    watcher.cancel()
                    r
                }
            } else {
                speaker.speak(text, lang, rate(lang, factor), pitch)
            }
            if (ended.value) throw EndTrip()
            if (done) return
            if (interruptible && input.value != null) return
            if (!paused.value) return // TTS error: do not loop forever
        }
    }

    suspend fun tr(text: String, interruptible: Boolean = false) = say(text, Lang.TR, 1f, interruptible)

    /** Short silence that also respects pause. */
    suspend fun gap(ms: Long = 400) {
        if (ended.value) throw EndTrip()
        paused.first { !it }
        delay(ms)
        if (ended.value) throw EndTrip()
    }

    /**
     * Waits for an answer: a button press or, when voice is on, a spoken command.
     * Returns null when nothing came in time.
     * Time spent paused (e.g. while the navigation speaks) does not count.
     * Saying "bitir" throws [EndTrip].
     */
    suspend fun awaitInput(timeoutMs: Long): Input? {
        var remaining = timeoutMs
        while (true) {
            paused.first { !it }
            val start = SystemClock.elapsedRealtime()
            val event: Any? = withTimeoutOrNull(remaining) {
                coroutineScope {
                    val listener = if (voiceOn) launch { listenForCommand() } else null
                    val e = merge(input.filterNotNull(), paused.filter { it }.map { PauseEvent }, ended.filter { it }.map { EndEvent }).first()
                    listener?.cancel()
                    e
                }
            }
            when (event) {
                null -> return null
                is Input -> {
                    input.value = null
                    return event
                }
                EndEvent -> throw EndTrip()
                else -> {
                    val used = SystemClock.elapsedRealtime() - start
                    remaining = maxOf(remaining - used, 3_000)
                }
            }
        }
    }

    /**
     * Like [awaitInput], but "tekrar" runs [again] (e.g. says the question once more)
     * and keeps waiting. Buttons never mean "repeat", so they behave as before.
     */
    suspend fun awaitAnswer(timeoutMs: Long, again: suspend () -> Unit): Input? {
        repeat(3) {
            val answer = awaitInput(timeoutMs)
            if (answer != Input.REPEAT) return answer
            clearInput()
            again()
        }
        return awaitInput(timeoutMs).takeIf { it != Input.REPEAT }
    }

    /**
     * Waits a moment for a button press only, without opening the microphone.
     * Used right after an answer, to let the driver overrule speech recognition.
     * Pausing restarts the wait.
     */
    suspend fun awaitButton(timeoutMs: Long): Input? {
        while (true) {
            if (ended.value) throw EndTrip()
            paused.first { !it }
            val event: Any? = withTimeoutOrNull(timeoutMs) {
                merge(input.filterNotNull(), paused.filter { it }.map { PauseEvent }, ended.filter { it }.map { EndEvent }).first()
            }
            when (event) {
                null -> return null
                is Input -> {
                    input.value = null
                    return event
                }
                EndEvent -> throw EndTrip()
                else -> continue
            }
        }
    }

    /** How long the driver may pause inside an answer before it counts as finished. */
    private val pauseMs: Long
        get() = store.value.answerPauseMs.toLong().coerceIn(1_000, 8_000)

    /**
     * Listens for a free sentence (conversation mode). A button press also ends the wait.
     * Pausing (navigation talking) restarts the listening afterwards.
     *
     * With [longSpeech], a short pause does not end the answer: when the phone stops
     * listening, listening starts again at once and the pieces are joined. The answer
     * ends after [pauseMs] without a new word, when the driver says "tamam" at the end,
     * or presses a button (the press then only means "I'm done").
     */
    suspend fun listenText(lang: Lang, timeoutMs: Long, longSpeech: Boolean = true, hints: List<String> = emptyList()): Heard {
        val e = ear ?: return Heard.Silence
        // The car microphone stays on between tries, instead of switching for each one.
        return e.holdMic { listenTextOn(e, lang, timeoutMs, longSpeech, hints) }
    }

    private suspend fun listenTextOn(e: Ear, lang: Lang, timeoutMs: Long, longSpeech: Boolean, hints: List<String>): Heard {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            paused.first { !it }
            if (ended.value) throw EndTrip()
            when (val result = hearOrEvent { e.hear(lang, longSpeech = longSpeech, silenceMs = pauseMs, hints = hints) }) {
                null -> return Heard.Silence // recognition not possible
                is Input -> {
                    input.value = null
                    return Heard.Button(result)
                }
                EndEvent -> throw EndTrip()
                PauseEvent -> continue
                is List<*> -> {
                    val all = result.filterIsInstance<String>().filter { it.isNotBlank() }
                    if (all.isNotEmpty()) {
                        if (!longSpeech || LongAnswer.isQuickCommand(all)) return Heard.Speech(all.first(), all)
                        return continueAnswer(e, lang, all, hints)
                    }
                    delay(200)
                }
            }
        }
        return Heard.Silence
    }

    /** Keeps listening after the first piece of a long answer, until the driver is done. */
    private suspend fun continueAnswer(e: Ear, lang: Lang, first: List<String>, hints: List<String>): Heard {
        val pieces = mutableListOf(first)
        val started = SystemClock.elapsedRealtime()
        var lastWords = maxOf(e.lastWordsAt, started - 300)
        fun answer(): Heard {
            val all = LongAnswer.join(pieces)
            return if (all.isEmpty()) Heard.Silence else Heard.Speech(all.first(), all)
        }
        while (SystemClock.elapsedRealtime() - started < LongAnswer.MAX_ANSWER_MS) {
            if (LongAnswer.endsWithDone(pieces.last().first())) break
            val quietFor = SystemClock.elapsedRealtime() - lastWords
            val left = pauseMs - quietFor
            if (left <= 0) break
            show("Dinliyorum…", LongAnswer.join(pieces).firstOrNull().orEmpty())
            when (val result = hearOrEvent {
                e.hear(lang, longSpeech = true, silenceMs = pauseMs, wordsWithinMs = maxOf(left, 700), hints = hints)
            }) {
                null -> break
                is Input -> {
                    // Forward (or any) button: the answer is finished now.
                    input.value = null
                    break
                }
                EndEvent -> throw EndTrip()
                PauseEvent -> {
                    // The navigation spoke over the answer: keep what was said.
                    paused.first { !it }
                    break
                }
                is List<*> -> {
                    val texts = result.filterIsInstance<String>().filter { it.isNotBlank() }
                    if (texts.isNotEmpty()) {
                        pieces += texts
                        lastWords = maxOf(e.lastWordsAt, lastWords)
                    }
                }
            }
        }
        return answer()
    }

    /** Runs one recognition, but returns early on a button press, pause or "bitir". */
    private suspend fun hearOrEvent(hear: suspend () -> List<String>?): Any? = coroutineScope {
        val speech = async { hear() }
        val other = async {
            merge(input.filterNotNull(), paused.filter { it }.map { PauseEvent }, ended.filter { it }.map { EndEvent }).first()
        }
        val r = kotlinx.coroutines.selects.select<Any?> {
            speech.onAwait { it }
            other.onAwait { it }
        }
        speech.cancel()
        other.cancel()
        r
    }

    /** Lets the summary itself be spoken after [EndTrip]. */
    fun clearEnd() {
        ended.value = false
        input.value = null
    }

    /** Ends the lesson with the trip summary (the "Bitir" button). */
    fun endTrip() {
        ended.value = true
        speaker.stop()
    }

    private suspend fun listenForCommand() {
        val e = ear ?: return
        e.holdMic { listenForCommandOn(e) }
    }

    private suspend fun listenForCommandOn(e: Ear) {
        while (true) {
            val heard = e.hear(Lang.TR) ?: return
            when (VoiceCommands.parse(heard, delete = acceptDelete)) {
                VoiceCommands.Command.YES -> input.value = Input.NEXT
                VoiceCommands.Command.NO -> input.value = Input.PREV
                VoiceCommands.Command.REPEAT -> input.value = Input.REPEAT
                VoiceCommands.Command.END -> ended.value = true
                VoiceCommands.Command.DELETE -> input.value = Input.DELETE
                VoiceCommands.Command.EXPLAIN -> {
                    if (!acceptExplain) {
                        delay(250)
                        continue
                    }
                    input.value = Input.EXPLAIN
                }
                null -> {
                    delay(250)
                    continue
                }
            }
            return
        }
    }

    /** Runs a background job (e.g. AI prefetch) that must never break the lesson. */
    suspend fun quietly(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Lesson", "background step failed", e)
        }
    }
}
