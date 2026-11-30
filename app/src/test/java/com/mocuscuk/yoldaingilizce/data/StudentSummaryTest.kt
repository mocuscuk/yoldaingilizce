package com.mocuscuk.yoldaingilizce.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StudentSummaryTest {
    private val topics = listOf(
        GrammarTopic("past_simple", "Past simple", "Geçmiş zaman", "A2", ""),
        GrammarTopic("present_perfect", "Present perfect", "Yakın geçmiş", "B1", ""),
        GrammarTopic("articles", "Articles", "Tanımlıklar", "A1", ""),
        GrammarTopic("passive", "Passive", "Edilgen", "B1", ""),
    )

    @Test
    fun emptyLearnerGivesLevelsOnly() {
        val s = StudentSummary.build(Progress(level = "B1"), MemoryState(), topics)
        assertEquals("B1", s.wordLevel)
        assertEquals("B1", s.grammarLevel)
        assertEquals("B1", s.listeningLevel)
        assertTrue(s.weakSkills.isEmpty() && s.weakTopics.isEmpty() && s.recentErrors.isEmpty() && s.hardWords.isEmpty())
    }

    @Test
    fun weakSkillsAreTheLowestThreeBelowSeventyPercent() {
        val recent = mapOf(
            Skill.VOCAB.name to List(10) { it < 9 },          // 90%: strong
            Skill.LISTENING.name to List(10) { it < 6 },      // 60% right on true/false = 20%
            Skill.SPEAKING.name to List(10) { it < 5 },       // 50%
            Skill.COMMUNICATION.name to List(10) { it < 3 },  // 30%
            Skill.GRAMMAR.name to List(2) { false },          // too few answers
        )
        val names = StudentSummary.weakSkills(Progress(skillRecent = recent))
        assertEquals(3, names.size)
        assertTrue(names[0].startsWith("listening"))
        assertTrue(names[1].startsWith("conversation"))
        assertTrue(names[2].startsWith("speaking"))
    }

    @Test
    fun weakTopicsWeighMistakesStuckAndReview() {
        val p = Progress(
            grammarMistakes = mapOf("past_simple" to 1, "articles" to 3, "passive" to 0),
            grammarWeak = setOf("present_perfect", "past_simple"),
            grammarReview = mapOf("passive" to 2),
        )
        // articles 9, past_simple 3+4=7, present_perfect 4, passive 4 (tie broken by id)
        assertEquals(listOf("articles", "past_simple", "passive"), StudentSummary.weakTopics(p))
        val s = StudentSummary.build(p.copy(grammarTopicId = "passive"), MemoryState(), topics)
        assertEquals(listOf("Articles", "Past simple", "Passive"), s.weakTopics)
        assertEquals("Passive", s.currentTopic)
    }

    @Test
    fun hardWordsAreMissedWordsInLowBoxes() {
        val words = mapOf(
            "borrow" to WordState(box = 0, seen = 4, right = 1),
            "lend" to WordState(box = 1, seen = 3, right = 1),
            "easy" to WordState(box = 3, seen = 5, right = 3),   // learned
            "never" to WordState(box = 0, seen = 2, right = 2),  // never missed
            "fresh" to WordState(box = 0, seen = 0, right = 0),  // not asked yet
        )
        assertEquals(listOf("borrow", "lend"), StudentSummary.hardWords(words))
        val many = (1..15).associate { "w$it" to WordState(box = 0, seen = it, right = 0) }
        val hard = StudentSummary.hardWords(many)
        assertEquals(StudentSummary.MAX_WORDS, hard.size)
        assertEquals("w15", hard.first())
    }

    @Test
    fun recentErrorsAreTheLastFiveOpenOnes() {
        var m = MemoryState()
        for (day in 1L..7L) m = ErrorBook.add(m, "I go there $day", "I went there $day", "", "", "past simple", day)
        val s = StudentSummary.build(Progress(), m, topics)
        assertEquals(5, s.recentErrors.size)
        assertEquals("I went there 7", s.recentErrors.first().fixed)
        assertEquals("past simple", s.recentErrors.first().rule)
    }

    @Test
    fun payloadHasPlainValues() {
        val words = mapOf("borrow" to WordState(box = 0, seen = 2, right = 0))
        val payload = StudentSummary.build(Progress(level = "A2", words = words), MemoryState(), topics).toPayload()
        assertEquals(mapOf("words" to "A2", "grammar" to "A2", "listening" to "A2"), payload["levels"])
        assertEquals(listOf("borrow"), payload["hardWords"])
    }
}
