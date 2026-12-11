package com.mocuscuk.yoldaingilizce.audio

import com.mocuscuk.yoldaingilizce.data.AiCredits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechGateTest {
    /** Feeds 100 ms frames of the given loudness and returns the last step and the time. */
    private fun run(gate: SpeechGate, levels: List<Double>): Pair<SpeechGate.Step, Long> {
        var t = 1_000L
        for (l in levels) {
            val step = gate.feed(l, t)
            if (step != SpeechGate.Step.GO_ON) return step to t
            t += 100
        }
        return SpeechGate.Step.GO_ON to t
    }

    @Test
    fun `road noise alone is not speech`() {
        val gate = SpeechGate(endSilenceMs = 1_200, noSpeechMs = 3_000)
        val (step, _) = run(gate, List(40) { if (it % 2 == 0) 900.0 else 1_100.0 })
        assertEquals(SpeechGate.Step.NOTHING_SAID, step)
        assertFalse(gate.speaking)
    }

    @Test
    fun `a word over road noise ends after the pause`() {
        val gate = SpeechGate(endSilenceMs = 1_200, noSpeechMs = 6_000)
        val levels = List(10) { 1_000.0 } + List(6) { 6_000.0 } + List(30) { 1_000.0 }
        val (step, at) = run(gate, levels)
        assertEquals(SpeechGate.Step.DONE, step)
        assertTrue(gate.speaking)
        // Ends 1.2 s after the last loud frame.
        assertEquals(1_200L, at - gate.lastLoudAt)
    }

    @Test
    fun `a single bump does not start speech`() {
        val gate = SpeechGate(endSilenceMs = 1_200, noSpeechMs = 2_000)
        val levels = List(5) { 500.0 } + listOf(8_000.0) + List(30) { 500.0 }
        assertEquals(SpeechGate.Step.NOTHING_SAID, run(gate, levels).first)
    }

    @Test
    fun `cloud recognition uses no AI credits`() {
        assertEquals(0, AiCredits.creditsFor("transcribe"))
        assertEquals(1, AiCredits.creditsFor("chat"))
    }
}
