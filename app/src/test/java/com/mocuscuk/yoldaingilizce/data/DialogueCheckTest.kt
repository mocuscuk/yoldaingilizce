package com.mocuscuk.yoldaingilizce.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DialogueCheckTest {
    private val bundled: List<Dialogue> =
        Json { ignoreUnknownKeys = true }.decodeFromString(File("src/main/assets/dialogues.json").readText())

    @Test
    fun `every bundled dialogue passes the check`() {
        val bad = bundled.filterNot { DialogueCheck.isValid(it) }.map { it.id }
        assertTrue("Invalid dialogues: $bad", bad.isEmpty())
    }

    @Test
    fun `every level has at least five dialogues with unique ids`() {
        LEVELS.forEach { lv -> assertTrue(lv, bundled.count { it.lv == lv } >= 5) }
        assertEquals(bundled.size, bundled.map { it.id }.toSet().size)
    }

    @Test
    fun `dialogues get longer at higher levels`() {
        val avg = LEVELS.map { lv -> bundled.filter { it.lv == lv }.map { DialogueCheck.words(it) }.average() }
        assertEquals(avg.sorted(), avg)
    }

    @Test
    fun `answers that are all true, one speaker or a bad line index are rejected`() {
        val good = bundled.first { it.lv == "A1" }
        assertTrue(DialogueCheck.isValid(good))
        assertFalse(DialogueCheck.isValid(good.copy(qs = good.qs.map { it.copy(ok = true) })))
        assertFalse(DialogueCheck.isValid(good.copy(lines = good.lines.map { it.copy(who = 0) })))
        assertFalse(DialogueCheck.isValid(good.copy(qs = good.qs.map { it.copy(at = 99) })))
        assertFalse(DialogueCheck.isValid(good.copy(lv = "C1")))
    }
}
