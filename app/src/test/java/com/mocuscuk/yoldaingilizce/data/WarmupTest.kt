package com.mocuscuk.yoldaingilizce.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WarmupTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun words(n: Int): Map<String, WordState> = (1..n).associate { "w$it" to WordState(box = 1, right = 1) }

    private val beginner = Progress(placementDone = true, level = "A1", grammarLevel = "A1", grammarTopicId = "be_present")

    @Test
    fun `every language has enough short warm-up words with Turkish phrases`() {
        for (code in listOf("en", "de", "it", "es", "el")) {
            val dir = if (code == "en") File("src/main/assets") else File("src/main/assets/$code")
            val list: List<Word> = json.decodeFromString(File(dir, "warmup.json").readText())
            assertTrue("$code: ${list.size} words", list.size >= Warmup.DONE_AT)
            assertEquals("$code: duplicates", list.size, list.map { it.w.lowercase() }.toSet().size)
            list.forEach {
                assertTrue("$code: ${it.w}", it.tr.isNotBlank() && it.ext.isNotBlank() && it.lv == "A1")
                assertTrue("$code: phrase too long: ${it.ex}", it.ex.split(" ").size in 1..6)
            }
        }
    }

    @Test
    fun `a learner starting from zero gets the warm-up`() {
        val p = Progress().startFromZero("be_present")
        assertEquals(Warmup.ACTIVE, Warmup.next(p, topicIndex = 0, hasContent = true))
    }

    @Test
    fun `no level yet keeps it undecided`() {
        assertEquals(Warmup.UNDECIDED, Warmup.next(Progress(), topicIndex = 0, hasContent = true))
        val testing = beginner.copy(placement = PlacementState())
        assertEquals(Warmup.UNDECIDED, Warmup.next(testing, topicIndex = 0, hasContent = true))
    }

    @Test
    fun `learners above A1 or far on the ladder skip it`() {
        assertEquals(Warmup.DONE, Warmup.next(beginner.copy(level = "A2"), 0, true))
        assertEquals(Warmup.DONE, Warmup.next(beginner.copy(grammarLevel = "A2"), 0, true))
        assertEquals(Warmup.DONE, Warmup.next(beginner, topicIndex = 5, hasContent = true))
        assertEquals(Warmup.DONE, Warmup.next(beginner, topicIndex = 0, hasContent = false))
    }

    @Test
    fun `it stays on past the first topics and ends with enough known words`() {
        val active = beginner.copy(warmup = Warmup.ACTIVE, words = words(Warmup.DONE_AT - 1))
        assertEquals(Warmup.ACTIVE, Warmup.next(active, topicIndex = 5, hasContent = true))
        val done = active.copy(words = words(Warmup.DONE_AT))
        assertEquals(Warmup.DONE, Warmup.next(done, topicIndex = 5, hasContent = true))
        // Once over it does not come back.
        assertEquals(Warmup.DONE, Warmup.next(beginner.copy(warmup = Warmup.DONE), 0, true))
    }

    @Test
    fun `skills open step by step`() {
        val start = beginner.copy(warmup = Warmup.ACTIVE)
        assertTrue(Warmup.allows(start, Skill.VOCAB))
        assertTrue(Warmup.allows(start, Skill.SPEAKING))
        assertFalse(Warmup.allows(start, Skill.GRAMMAR))
        assertFalse(Warmup.allows(start, Skill.LISTENING))
        assertFalse(Warmup.allows(start, Skill.COMMUNICATION))
        val hundred = start.copy(words = words(Warmup.GRAMMAR_AT))
        assertTrue(Warmup.allows(hundred, Skill.GRAMMAR))
        assertFalse(Warmup.allows(hundred, Skill.LISTENING))
        // Words seen but never known do not count.
        val unknown = start.copy(words = (1..120).associate { "w$it" to WordState(box = 0, right = 0) })
        assertFalse(Warmup.allows(unknown, Skill.GRAMMAR))
        Skill.entries.forEach { assertTrue(Warmup.allows(beginner.copy(warmup = Warmup.DONE), it)) }
    }
}
