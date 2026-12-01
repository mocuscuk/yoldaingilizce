package com.mocuscuk.yoldaingilizce.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LanguageProfilesTest {
    @get:Rule
    val tmp = TemporaryFolder()

    /** A progress file from before languages: it is the English progress and keeps working as it is. */
    private val englishBefore = """
        {"schema":2,"placementDone":true,"level":"B1","grammarTopicId":"past_simple",
         "words":{"achieve":{"box":3}},"xp":1234,"streakDays":6,"lastActiveDay":20005,"slow":true}
    """.trimIndent()

    @Test
    fun `old progress is the English progress`() {
        val dir = tmp.newFolder()
        File(dir, ProgressStore.FILE).writeText(englishBefore)
        val p = ProgressStore(dir).value
        assertEquals("en", p.language)
        assertEquals("B1", p.level)
        assertEquals(1234, p.xp)
        assertTrue("achieve" in p.words)
    }

    @Test
    fun `each language keeps its own progress and shares xp, streak and settings`() {
        val dir = tmp.newFolder()
        File(dir, ProgressStore.FILE).writeText(englishBefore)
        val store = ProgressStore(dir)

        store.switchLanguage("it")
        val italian = store.value
        assertEquals("it", italian.language)
        assertFalse(italian.placementDone)
        assertEquals("A1", italian.level)
        assertTrue(italian.words.isEmpty())
        assertEquals(1234, italian.xp)
        assertEquals(6, italian.streakDays)
        assertTrue(italian.slow)

        store.update { it.copy(level = "A2", words = mapOf("ciao" to WordState(box = 1))) }
        store.addXp(100)

        store.switchLanguage("en")
        val english = store.value
        assertEquals("B1", english.level)
        assertTrue("achieve" in english.words)
        assertFalse("ciao" in english.words)
        assertEquals(1334, english.xp)

        // Everything comes back after a restart, in the language chosen last.
        store.switchLanguage("it")
        val again = ProgressStore(dir).value
        assertEquals("it", again.language)
        assertEquals("A2", again.level)
        assertTrue("ciao" in again.words)
        assertEquals(1334, again.xp)
    }

    @Test
    fun `the top level progress file keeps the English progress while another language is studied`() {
        val dir = tmp.newFolder()
        File(dir, ProgressStore.FILE).writeText(englishBefore)
        val store = ProgressStore(dir)
        store.switchLanguage("el")
        store.update { it.copy(level = "A2") }
        store.markActiveToday()
        assertTrue(File(dir, "lang/el/${ProgressStore.FILE}").exists())
        val text = File(dir, ProgressStore.FILE).readText()
        assertTrue(text.contains("\"achieve\""))
        assertTrue(text.contains("\"level\":\"B1\""))
    }

    @Test
    fun `each language has its own error notebook and the trips are shared`() {
        val dir = tmp.newFolder()
        val memory = MemoryStore(dir)
        memory.addFix("I goed home", "I went home", "past", "Eve gittim", "past simple")
        memory.saveTrip(TripSummary(id = 1, day = 20005, minutes = 30))
        memory.flush()

        memory.switchLanguage("it")
        assertTrue(memory.value.errors.isEmpty())
        assertEquals(1, memory.value.trips.size)
        memory.addFix("Io sono andato", "Sono andato", "soggetto", "Gittim", "passato prossimo")
        memory.saveTrip(TripSummary(id = 2, day = 20006, minutes = 20))
        memory.flush()

        memory.switchLanguage("en")
        assertEquals("I went home", memory.value.errors.single().fixed)
        assertEquals(2, memory.value.trips.size)

        val italian = MemoryStore(dir, "it").value
        assertEquals("Sono andato", italian.errors.single().fixed)
        assertEquals(2, italian.trips.size)
    }
}
