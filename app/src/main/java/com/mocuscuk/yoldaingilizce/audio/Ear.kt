package com.mocuscuk.yoldaingilizce.audio

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.mocuscuk.yoldaingilizce.data.learning
import com.mocuscuk.yoldaingilizce.data.plain
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Speech recognition, one utterance at a time. Used only while the app is
 * silent (never while it speaks), so it does not hear itself.
 */
class Ear(context: Context) {
    private companion object {
        /** A short answer (one word) ends after this much silence when recorded for the cloud. */
        const val SHORT_PAUSE_MS = 1_200L
        /** Recording for the cloud gives up when nobody spoke for this long. */
        const val NO_SPEECH_MS = 6_000L
    }

    private val context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    /** True while the microphone is open. Audio focus changes are ignored then. */
    @Volatile var listening = false
        private set

    /** Set when recognition can not work at all on this phone (no permission, no engine). */
    @Volatile var broken = false
        private set

    val hasPermission: Boolean
        get() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    val available: Boolean
        get() = !broken && hasPermission && SpeechRecognizer.isRecognitionAvailable(context)

    /** Uses the car's hands-free or a Bluetooth headset microphone while listening. */
    private val carMic = CarMic(context)

    /** True when the car or headset microphone should be used. Set by the lesson service. */
    @Volatile var useCarMic: () -> Boolean = { true }

    /** Cloud recognition for answers in the learned language; null when not set up. */
    @Volatile var cloud: CloudEar? = null

    /** True when cloud recognition is switched on. Set by the lesson service. */
    @Volatile var useCloud: () -> Boolean = { false }

    /**
     * When words were last recognised (elapsedRealtime), from partial or final results.
     * Used to measure how long the speaker has really been silent.
     */
    @Volatile var lastWordsAt = 0L
        private set

    /**
     * Listens until the speaker stops talking. Returns the candidate transcripts
     * (empty when nothing was understood), or null when recognition is not possible.
     * Call on the main thread. Cancelling closes the microphone.
     *
     * [silenceMs] is how long a pause may be before the phone ends the utterance;
     * many recognizers ignore it, which is why long answers are also continued by
     * [com.mocuscuk.yoldaingilizce.lesson.LessonContext.listenText].
     * With [wordsWithinMs], listening gives up (returns empty) when no word has been
     * recognised that long after the microphone opened.
     * [hints] are the words or sentence expected: on Android 13 and later the recognizer is
     * asked to prefer them when unsure (engines that do not support it ignore them). Only
     * single words use them: a graded sentence must not be nudged towards the right one.
     */
    suspend fun hear(
        lang: Lang,
        longSpeech: Boolean = false,
        silenceMs: Long = 2_500,
        wordsWithinMs: Long? = null,
        hints: List<String> = emptyList(),
    ): List<String>? {
        if (!available) return null
        return holdMic {
            val cloudEar = cloud
            val cloudResult = if (lang == Lang.EN && cloudEar != null && useCloud() && cloudEar.usable) {
                listening = true
                try {
                    cloudEar.hear(
                        language = lang.locale.toLanguageTag(),
                        endSilenceMs = if (longSpeech) silenceMs else SHORT_PAUSE_MS,
                        noSpeechMs = wordsWithinMs ?: NO_SPEECH_MS,
                        hints = hints,
                    )
                } finally {
                    listening = false
                }
            } else {
                null
            }
            if (cloudResult != null) {
                if (cloudResult.lastWordsAt > 0) lastWordsAt = cloudResult.lastWordsAt
                cloudResult.texts
            } else {
                hearOnPhone(lang, longSpeech, silenceMs, wordsWithinMs, hints)
            }
        }
    }

    /**
     * Keeps the car's (or headset's) microphone in use while [block] runs, so that a
     * listening loop does not switch it on and off between tries.
     */
    suspend fun <T> holdMic(block: suspend () -> T): T {
        val mic = if (useCarMic()) carMic else null
        mic?.acquire()
        try {
            return block()
        } finally {
            mic?.release()
        }
    }

    /** The phone's own recognizer (Google's, usually). */
    private suspend fun hearOnPhone(
        lang: Lang,
        longSpeech: Boolean,
        silenceMs: Long,
        wordsWithinMs: Long?,
        hints: List<String>,
    ): List<String>? {
        return suspendCancellableCoroutine { cont ->
            val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
            var done = false
            var heardWords = false
            var speechStartedAt = 0L
            var partial: List<String> = emptyList()
            var giveUp: Runnable? = null
            fun finish(result: List<String>?) {
                if (done) return
                done = true
                listening = false
                main.post {
                    giveUp?.let { main.removeCallbacks(it) }
                    runCatching { recognizer.cancel() }
                    runCatching { recognizer.destroy() }
                }
                if (cont.isActive) cont.resume(result)
            }
            // Gives up when nobody spoke. A word that has just begun gets a moment more.
            giveUp = object : Runnable {
                var extended = 0
                override fun run() {
                    if (done || heardWords) return
                    val sinceStart = SystemClock.elapsedRealtime() - speechStartedAt
                    if (speechStartedAt > 0 && sinceStart < 1_200 && extended < 2) {
                        extended++
                        main.postDelayed(this, 700)
                        return
                    }
                    finish(emptyList())
                }
            }
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onResults(results: Bundle?) {
                    val texts = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                        .filter { it.isNotBlank() }
                    // Partial results tell when the words were spoken; final ones come later.
                    if (texts.isNotEmpty() && !heardWords) lastWordsAt = SystemClock.elapsedRealtime()
                    // Some engines drop the final text after a long pause; keep what was shown.
                    finish(texts.ifEmpty { partial })
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val texts = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                        .filter { it.isNotBlank() }
                    if (texts.isNotEmpty() && texts != partial) {
                        partial = texts
                        heardWords = true
                        lastWordsAt = SystemClock.elapsedRealtime()
                    }
                }

                override fun onError(error: Int) {
                    when (error) {
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                            broken = true
                            finish(null)
                        }
                        else -> finish(partial)
                    }
                }

                override fun onReadyForSpeech(params: Bundle?) {
                    val g = giveUp
                    if (wordsWithinMs != null && g != null) main.postDelayed(g, wordsWithinMs)
                }
                override fun onBeginningOfSpeech() {
                    speechStartedAt = SystemClock.elapsedRealtime()
                }
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang.locale.toLanguageTag())
                // Every candidate is checked against the answer, so more candidates mean fewer misses.
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 10)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            val bias = hints.filter { it.isNotBlank() }.distinct()
            if (bias.isNotEmpty() && Build.VERSION.SDK_INT >= 33) {
                intent.putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList(bias))
            }
            if (longSpeech) {
                intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMs)
                intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMs)
            }
            cont.invokeOnCancellation {
                done = true
                listening = false
                main.post {
                    giveUp?.let { main.removeCallbacks(it) }
                    runCatching { recognizer.cancel() }
                    runCatching { recognizer.destroy() }
                }
            }
            try {
                listening = true
                recognizer.startListening(intent)
            } catch (e: Exception) {
                broken = true
                finish(null)
            }
        }
    }
}

/** Turkish voice answers mapped to the steering wheel meanings. */
object VoiceCommands {
    enum class Command { YES, NO, REPEAT, END, EXPLAIN, DELETE }

    private val tr = java.util.Locale.forLanguageTag("tr-TR")

    /** Also stops the placement test midway: the test then asks whether to leave it or end the trip. */
    private val end = listOf("bitir", "yolculuk bitti", "bitti", "kapat", "çık", "testten çık", "testi bırak", "finish", "stop")
    /** Removes a wrongly noted sentence from the error notebook. Only understood there. */
    private val delete = listOf("sil", "defterden sil", "kaldır", "delete")
    private val explain = listOf("anlat", "açıkla", "konu anlatımı", "explain")
    private val repeat = listOf("tekrar", "bir daha", "yeniden", "anlamadım", "repeat", "again")
    private val no = listOf("bilmiyorum", "bilmiyom", "bilemedim", "bilmedim", "hayır", "yanlış", "değil", "no", "wrong", "don't know")
    private val yes = listOf("biliyorum", "biliyom", "bildim", "evet", "doğru", "yes", "correct", "i know")

    /**
     * The first transcript that means something, or null.
     * With [delete], "sil" is understood too.
     */
    fun parse(candidates: List<String>, delete: Boolean = false): Command? {
        for (raw in candidates) {
            val t = " " + raw.lowercase(tr).replace(Regex("[^\\p{L}' ]"), " ") + " "
            // "No" words first, so that "doğru değil" counts as no.
            when {
                end.any { " $it " in t } -> return Command.END
                delete && this.delete.any { " $it " in t } -> return Command.DELETE
                explain.any { it in t } -> return Command.EXPLAIN
                repeat.any { it in t } -> return Command.REPEAT
                no.any { " $it " in t || (it.length > 5 && it in t) } -> return Command.NO
                yes.any { " $it " in t || (it.length > 5 && it in t) } -> return Command.YES
            }
        }
        return null
    }

    /** "Stop" words for the conversation modes: Turkish, plus those of the language being learned. */
    fun isEndOfChat(text: String): Boolean {
        val t = " " + text.lowercase(tr).replace(Regex("[^\\p{L}' ]"), " ") + " "
        // Greek, Italian, Spanish and German words also match without their accents ("τελος", "e tutto", "adios", "tschuss").
        val bare = " " + plain(text) + " "
        return (listOf("bitir", "stop") + learning.endWords).any { " $it " in t || " ${plain(it)} " in bare }
    }
}
