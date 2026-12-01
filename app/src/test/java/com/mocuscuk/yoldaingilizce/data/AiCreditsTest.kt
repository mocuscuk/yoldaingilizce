package com.mocuscuk.yoldaingilizce.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiCreditsTest {
    private val today = 20_000L

    @Test
    fun `conversation costs one credit and new content four`() {
        val p = Progress()
            .addAiUse("chat", 0.02, today)
            .addAiUse("scenario", 0.03, today)
            .addAiUse("words", 0.10, today)
        val day = p.aiToday(today)
        assertEquals(6, day.credits)
        assertEquals(3, day.calls)
        assertEquals(0.15, day.cost, 1e-9)
    }

    @Test
    fun `credits run out at the daily limit and come back the next day`() {
        var p = Progress(aiDailyLimit = 5)
        repeat(4) { p = p.addAiUse("chat", 0.0, today) }
        assertTrue(p.aiCreditsLeft(today))
        p = p.addAiUse("check", 0.0, today)
        assertFalse(p.aiCreditsLeft(today))
        assertTrue(p.aiCreditsLeft(today + 1))
    }

    @Test
    fun `no limit never runs out`() {
        var p = Progress(aiDailyLimit = 0)
        repeat(50) { p = p.addAiUse("words", 0.0, today) }
        assertTrue(p.aiCreditsLeft(today))
    }

    @Test
    fun `totals cover the last days and old days are dropped`() {
        var p = Progress()
        p = p.addAiUse("chat", 1.0, today - 100)
        p = p.addAiUse("chat", 1.0, today - 10)
        p = p.addAiUse("chat", 1.0, today - 3)
        p = p.addAiUse("chat", 1.0, today)
        assertEquals(3, p.aiUsage.size)
        assertEquals(2, p.aiSince(today, 7).credits)
        assertEquals(3, p.aiSince(today, 30).credits)
        assertEquals(3.0, p.aiSince(today, 30).cost, 1e-9)
    }

    @Test
    fun `starting from zero keeps the credit history and the limit`() {
        val p = Progress(aiDailyLimit = 60).addAiUse("chat", 0.02, today).startFromZero("be_present")
        assertEquals(60, p.aiDailyLimit)
        assertEquals(1, p.aiToday(today).credits)
    }
}
