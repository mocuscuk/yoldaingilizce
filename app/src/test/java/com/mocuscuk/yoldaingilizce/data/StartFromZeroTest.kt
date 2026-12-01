package com.mocuscuk.yoldaingilizce.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StartFromZeroTest {
    private val before = Progress(
        placementDone = false,
        level = "B1",
        grammarLevel = "B2",
        listeningScore = "7 / 10",
        placement = PlacementState(next = 12),
        words = mapOf("achieve" to WordState(box = 3)),
        grammarTopic = 30,
        grammarTopicId = "past_perfect",
        grammarMixed = true,
        grammarCheckpoints = setOf(0, 1),
        grammarReview = mapOf("articles" to 2),
        listeningLevel = "B1",
        skillRecent = mapOf("GRAMMAR" to listOf(true, false)),
        xp = 1234,
        streakDays = 6,
        lastActiveDay = 20005,
        slow = true,
        voice = false,
        wordTopic = "travel",
    )

    @Test
    fun `starts from A1 and the first topic without the placement test`() {
        val p = before.startFromZero("be_present")
        assertTrue(p.placementDone)
        assertNull(p.placement)
        assertEquals("A1", p.level)
        assertEquals("A1", p.grammarLevel)
        assertEquals("A1", p.listeningLevelOrWord)
        assertEquals(0, p.grammarTopic)
        assertEquals("be_present", p.grammarTopicId)
        assertEquals(false, p.grammarMixed)
        assertTrue(p.words.isEmpty())
        assertTrue(p.grammarCheckpoints.isEmpty())
        assertTrue(p.grammarReview.isEmpty())
        assertTrue(p.skillRecent.isEmpty())
        assertTrue(p.skillSeeded)
    }

    @Test
    fun `keeps xp, streak and settings`() {
        val p = before.startFromZero("be_present")
        assertEquals(1234, p.xp)
        assertEquals(6, p.streakDays)
        assertEquals(20005L, p.lastActiveDay)
        assertTrue(p.slow)
        assertEquals(false, p.voice)
        assertEquals("travel", p.wordTopic)
    }
}
