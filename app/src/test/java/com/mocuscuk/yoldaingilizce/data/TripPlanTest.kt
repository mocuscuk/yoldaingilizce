package com.mocuscuk.yoldaingilizce.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class TripPlanTest {
    private val skills = listOf(Skill.VOCAB, Skill.GRAMMAR, Skill.LISTENING, Skill.SPEAKING)

    private fun results(right: Int, wrong: Int) = List(right) { true } + List(wrong) { false }

    @Test
    fun scoreNeedsAFewAnswers() {
        var r = emptyMap<String, List<Boolean>>()
        repeat(SkillScores.MIN - 1) { r = SkillScores.add(r, Skill.VOCAB, true) }
        assertNull(SkillScores.score(r, Skill.VOCAB))
        r = SkillScores.add(r, Skill.VOCAB, true)
        assertEquals(1.0, SkillScores.score(r, Skill.VOCAB)!!, 1e-9)
    }

    @Test
    fun keepsOnlyRecentAnswers() {
        var r = emptyMap<String, List<Boolean>>()
        repeat(40) { r = SkillScores.add(r, Skill.VOCAB, false) }
        repeat(SkillScores.KEEP) { r = SkillScores.add(r, Skill.VOCAB, true) }
        assertEquals(SkillScores.KEEP, r[Skill.VOCAB.name]!!.size)
        assertEquals(1.0, SkillScores.score(r, Skill.VOCAB)!!, 1e-9)
    }

    @Test
    fun trueFalseSkillsAreCorrectedForGuessing() {
        val r = mapOf(Skill.LISTENING.name to results(5, 5), Skill.VOCAB.name to results(5, 5))
        assertEquals(0.0, SkillScores.score(r, Skill.LISTENING)!!, 1e-9)
        assertEquals(0.5, SkillScores.score(r, Skill.VOCAB)!!, 1e-9)
    }

    @Test
    fun mistakeNotesDoNotCount() {
        val events = listOf(
            LearningEvent(1, Skill.SPEAKING, "mistake_chat", "x", ok = false),
            LearningEvent(2, Skill.SPEAKING, "build", "x", ok = true),
            LearningEvent(3, Skill.VOCAB, "word", "x", ok = null),
        )
        assertEquals(mapOf(Skill.SPEAKING.name to listOf(true)), SkillScores.fromEvents(events))
    }

    @Test
    fun firstBlockIsTheWeakestSkill() {
        val scores = mapOf(Skill.VOCAB to 0.9, Skill.GRAMMAR to 0.6, Skill.LISTENING to 0.2, Skill.SPEAKING to null)
        assertEquals(Skill.LISTENING, TripPlan.next(skills, scores, emptyList()))
    }

    @Test
    fun weakSkillsComeMoreOftenButNoneIsDropped() {
        val scores = mapOf(Skill.VOCAB to 1.0, Skill.GRAMMAR to 1.0, Skill.LISTENING to 0.0, Skill.SPEAKING to 1.0)
        val random = Random(7)
        val history = mutableListOf<Skill>()
        repeat(400) { history.add(TripPlan.next(skills, scores, history, random)!!) }
        val counts = history.groupingBy { it }.eachCount()
        // Never twice in a row, so at most every second block; the others share the rest.
        assertTrue(counts.toString(), counts.getValue(Skill.LISTENING) * 2 > counts.getValue(Skill.VOCAB) * 3)
        // Every skill comes back within about two full turns of the others.
        for (s in skills) {
            var gap = 0
            for (h in history) {
                gap = if (h == s) 0 else gap + 1
                assertTrue("$s waited $gap blocks", gap <= 2 * skills.size + 1)
            }
        }
    }

    @Test
    fun neverTheSameSkillTwiceInARow() {
        val scores = mapOf(Skill.LISTENING to 0.0)
        val random = Random(3)
        val history = mutableListOf(Skill.LISTENING)
        repeat(200) {
            val next = TripPlan.next(skills, scores, history, random)!!
            assertNotEquals(history.last(), next)
            history.add(next)
        }
    }
}
