package com.mocuscuk.yoldaingilizce.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ScenariosTest {
    @Test
    fun `ids are unique and every scenario has a goal`() {
        assertEquals(Scenarios.ALL.size, Scenarios.ALL.map { it.id }.toSet().size)
        Scenarios.ALL.forEach {
            assertTrue(it.id, it.goal.isNotBlank() && it.goalTr.isNotBlank() && it.roleTr.isNotBlank())
            assertTrue(it.id, it.lv in LEVELS)
        }
    }

    @Test
    fun `the pick stays within one level of the learner`() {
        repeat(50) { seed ->
            val s = Scenarios.next("A1", emptyMap(), random = Random(seed))
            assertTrue(s.lv, s.lv == "A1" || s.lv == "A2")
            val b = Scenarios.next("B2", emptyMap(), random = Random(seed))
            assertTrue(b.lv, b.lv == "B1" || b.lv == "B2" || b.lv == "C1")
        }
    }

    @Test
    fun `the least played scenario comes first, and avoid is skipped`() {
        val fit = Scenarios.ALL.filter { it.lv == "A1" || it.lv == "A2" }
        var results = emptyMap<String, ScenarioResult>()
        fit.drop(1).forEach { results = Scenarios.record(results, it.id, reached = true, today = 10) }
        assertEquals(fit.first().id, Scenarios.next("A1", results).id)
        assertNotEquals(fit.first().id, Scenarios.next("A1", results, avoid = fit.first().id).id)
    }

    @Test
    fun `record counts plays and reached goals`() {
        var r = Scenarios.record(emptyMap(), "cafe", reached = true, today = 5)
        r = Scenarios.record(r, "cafe", reached = false, today = 6)
        assertEquals(ScenarioResult(played = 2, reached = 1, lastDay = 6), r["cafe"])
    }
}
