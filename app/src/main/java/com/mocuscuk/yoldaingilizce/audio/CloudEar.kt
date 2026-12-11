package com.mocuscuk.yoldaingilizce.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.coroutines.coroutineContext
import kotlin.math.sqrt

/**
 * Speech recognition in the cloud (Google Speech-to-Text, through the app's own Firebase
 * server). The phone records the answer itself, ends it after a pause, and sends it.
 * Better with a Turkish accent than the phone's recognizer, but needs the internet.
 * After a failure the phone's own recognizer is used for a few minutes.
 */
class CloudEar(context: Context, private val transcribe: suspend (pcm: ByteArray, language: String, hints: List<String>) -> List<String>) {
    private val context = context.applicationContext
    @Volatile private var failedAt = 0L

    /** True when there is internet and the cloud has not just failed. */
    val usable: Boolean
        get() {
            if (failedAt != 0L && SystemClock.elapsedRealtime() - failedAt < RETRY_AFTER_MS) return false
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
            val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
            return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }

    /** What was understood, and when the last loud sound was heard (elapsedRealtime). */
    class Result(val texts: List<String>, val lastWordsAt: Long)

    /**
     * Records one answer and sends it. Returns null when recording is not possible (then
     * the phone's recognizer should be used), an empty result for silence or a failure.
     */
    suspend fun hear(language: String, endSilenceMs: Long, noSpeechMs: Long, hints: List<String>): Result? {
        val rec = withContext(Dispatchers.IO) { record(endSilenceMs, noSpeechMs) } ?: return null
        if (rec.pcm.isEmpty()) return Result(emptyList(), 0)
        return try {
            Result(transcribe(rec.pcm, language, hints).filter { it.isNotBlank() }, rec.lastLoudAt)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("CloudEar", "transcription failed", e)
            failedAt = SystemClock.elapsedRealtime()
            Result(emptyList(), 0)
        }
    }

    private class Recording(val pcm: ByteArray, val lastLoudAt: Long)

    @SuppressLint("MissingPermission") // Checked by Ear before listening.
    private suspend fun record(endSilenceMs: Long, noSpeechMs: Long): Recording? {
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return null
        val rec = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, maxOf(min, FRAME * 2 * 4),
            )
        }.getOrNull() ?: return null
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            return null
        }
        try {
            rec.startRecording()
            val vad = SpeechGate(endSilenceMs, noSpeechMs)
            val out = ByteArrayOutputStream()
            val before = ArrayDeque<ShortArray>()
            val frame = ShortArray(FRAME)
            while (true) {
                coroutineContext.ensureActive()
                var got = 0
                while (got < FRAME) {
                    val n = rec.read(frame, got, FRAME - got)
                    if (n <= 0) return null
                    got += n
                }
                val now = SystemClock.elapsedRealtime()
                val step = vad.feed(rms(frame), now)
                val copy = frame.copyOf()
                if (vad.speaking) {
                    // A little of what came before, so the first sound is not cut.
                    while (before.isNotEmpty()) write(out, before.removeFirst())
                    write(out, copy)
                } else {
                    before.addLast(copy)
                    if (before.size > PRE_ROLL_FRAMES) before.removeFirst()
                }
                when (step) {
                    SpeechGate.Step.GO_ON -> Unit
                    SpeechGate.Step.NOTHING_SAID -> return Recording(ByteArray(0), 0)
                    SpeechGate.Step.DONE -> return Recording(out.toByteArray(), vad.lastLoudAt)
                }
            }
        } finally {
            runCatching { rec.stop() }
            rec.release()
        }
    }

    private fun write(out: ByteArrayOutputStream, s: ShortArray) {
        for (v in s) {
            out.write(v.toInt() and 0xff)
            out.write((v.toInt() shr 8) and 0xff)
        }
    }

    private fun rms(s: ShortArray): Double {
        var sum = 0.0
        for (v in s) sum += v.toDouble() * v
        return sqrt(sum / s.size)
    }

    companion object {
        const val RATE = 16_000
        /** 100 ms. */
        const val FRAME = RATE / 10
        const val PRE_ROLL_FRAMES = 4
        const val RETRY_AFTER_MS = 5 * 60_000L
    }
}

/**
 * Decides from the loudness of 100 ms frames when speech starts and ends. The noise
 * floor follows the road noise while nobody speaks, so a loud car does not count as talk.
 */
class SpeechGate(
    private val endSilenceMs: Long,
    private val noSpeechMs: Long,
    private val maxMs: Long = 30_000,
) {
    enum class Step { GO_ON, NOTHING_SAID, DONE }

    var speaking = false
        private set
    var lastLoudAt = 0L
        private set
    private var floor = -1.0
    private var startedAt = 0L
    private var loudRun = 0

    fun feed(rms: Double, now: Long): Step {
        if (startedAt == 0L) startedAt = now
        if (floor < 0) floor = rms
        val loud = rms > maxOf(floor * LOUD_FACTOR, MIN_LOUD)
        if (loud) loudRun++ else loudRun = 0
        if (!loud) floor = floor * 0.9 + rms * 0.1
        if (!speaking && loudRun >= 2) speaking = true
        if (loud) lastLoudAt = now
        return when {
            !speaking && now - startedAt >= noSpeechMs -> Step.NOTHING_SAID
            speaking && now - lastLoudAt >= endSilenceMs -> Step.DONE
            now - startedAt >= maxMs -> if (speaking) Step.DONE else Step.NOTHING_SAID
            else -> Step.GO_ON
        }
    }

    private companion object {
        /** About 10 dB above the background. */
        const val LOUD_FACTOR = 3.0
        const val MIN_LOUD = 300.0
    }
}
