package com.mocuscuk.yoldaingilizce.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.ZonedDateTime

class EventLogTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun millis(y: Int, m: Int, d: Int) = ZonedDateTime.of(y, m, d, 9, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()

    @Test
    fun `events go to the file of their month and read back`() {
        val dir = tmp.newFolder()
        val log = EventLog(dir, ZoneOffset.UTC)
        log.log(LearningEvent(millis(2026, 11, 30), Skill.VOCAB, "word", "achieve", true))
        log.log(LearningEvent(millis(2026, 12, 1), Skill.GRAMMAR, "grammar", "She go home.", false, "present_simple"))
        log.log(LearningEvent(millis(2026, 12, 1), Skill.SPEAKING, "chat_turn", "hello", null))
        log.flush()
        assertEquals(listOf("achieve"), log.read(YearMonth.of(2026, 11)).map { it.item })
        val dec = log.read(YearMonth.of(2026, 12))
        assertEquals(2, dec.size)
        assertEquals(false, dec[0].ok)
        assertEquals("present_simple", dec[0].topic)
        assertEquals(null, dec[1].ok)
    }

    @Test
    fun `broken lines are skipped`() {
        val dir = tmp.newFolder()
        val log = EventLog(dir, ZoneOffset.UTC)
        log.log(LearningEvent(millis(2026, 11, 2), Skill.VOCAB, "word", "a", true))
        log.flush()
        log.fileFor(YearMonth.of(2026, 11)).appendText("{broken\n")
        log.log(LearningEvent(millis(2026, 11, 3), Skill.VOCAB, "word", "b", true))
        log.flush()
        assertEquals(listOf("a", "b"), log.read(YearMonth.of(2026, 11)).map { it.item })
    }

    @Test
    fun `months older than a year are removed`() {
        val dir = tmp.newFolder()
        val folder = File(dir, EventLog.FOLDER).apply { mkdirs() }
        File(folder, "2025-11.jsonl").writeText("")
        File(folder, "2025-12.jsonl").writeText("")
        File(folder, "notes.txt").writeText("")
        val log = EventLog(dir, ZoneOffset.UTC)
        log.log(LearningEvent(millis(2026, 11, 30), Skill.VOCAB, "word", "a", true))
        log.flush()
        assertFalse(File(folder, "2025-11.jsonl").exists())
        assertTrue(File(folder, "2025-12.jsonl").exists())
        assertTrue(File(folder, "notes.txt").exists())
    }
}
