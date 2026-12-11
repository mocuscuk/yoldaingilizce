package com.mocuscuk.yoldaingilizce.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class UsageDaysTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `skipped days never reset the counters`() {
        val store = ProgressStore(tmp.newFolder())
        store.markActiveToday(100)
        store.markActiveToday(100)
        store.markActiveToday(101)
        store.markActiveToday(105) // four days without driving
        assertEquals(3, store.value.usedDays)
        assertEquals(3, store.value.languageDays)
    }

    @Test
    fun `app days are shared, language days are kept per language`() {
        val store = ProgressStore(tmp.newFolder())
        store.markActiveToday(100)
        store.markActiveToday(101)
        store.switchLanguage("it")
        store.markActiveToday(101)
        store.markActiveToday(102)
        assertEquals(3, store.value.usedDays)
        assertEquals(2, store.value.languageDays)
        store.switchLanguage("en")
        assertEquals(3, store.value.usedDays)
        assertEquals(2, store.value.languageDays)
        store.markActiveToday(103)
        assertEquals(4, store.value.usedDays)
        assertEquals(3, store.value.languageDays)
    }

    @Test
    fun `spoken line counts today before the first answer`() {
        val p = Progress(usedDays = 7, lastActiveDay = 99, languageDays = 3, languageLastDay = 99)
        assertEquals(
            "Toplam 8 gündür benimle çalışıyorsun, bunun 4 günü İngilizce.",
            UsageDays.spokenToday(p, Languages.EN, 100),
        )
        val active = p.markActive(100)
        assertEquals(
            "Toplam 8 gündür benimle çalışıyorsun, bunun 4 günü İtalyanca.",
            UsageDays.spokenToday(active, Languages.IT, 100),
        )
    }

    @Test
    fun `spoken line skips the language part when every day was in it`() {
        val p = Progress(usedDays = 6, lastActiveDay = 99, languageDays = 6, languageLastDay = 99)
        assertEquals("Toplam 7 gündür benimle çalışıyorsun.", UsageDays.spokenToday(p, Languages.EN, 100))
    }

    @Test
    fun `old learners get their days from the event log once`() {
        val dir = tmp.newFolder()
        File(dir, ProgressStore.FILE).writeText("""{"schema":2,"xp":10,"streakDays":2,"lastActiveDay":20005}""")
        val store = ProgressStore(dir)
        store.switchLanguage("it")
        store.switchLanguage("en")
        store.seedDays(
            appDays = setOf(20000L, 20001L, 20003L, 20005L),
            byLanguage = mapOf("en" to setOf(20000L, 20001L, 20005L), "it" to setOf(20003L)),
        )
        assertEquals(4, store.value.usedDays)
        assertEquals(3, store.value.languageDays)
        assertTrue(store.value.daysSeeded)
        store.switchLanguage("it")
        assertEquals(1, store.value.languageDays)
        // Seeding again does nothing.
        store.seedDays(setOf(1L), mapOf("it" to setOf(1L, 2L, 3L, 4L, 5L)))
        assertEquals(1, ProgressStore(dir).value.languageDays)
    }

    @Test
    fun `the old streak is a lower bound when the log is short`() {
        val dir = tmp.newFolder()
        File(dir, ProgressStore.FILE).writeText("""{"schema":2,"streakDays":9,"lastActiveDay":20005}""")
        val store = ProgressStore(dir)
        store.seedDays(setOf(20005L), mapOf("en" to setOf(20005L)))
        assertEquals(9, store.value.usedDays)
    }

    @Test
    fun `start from zero keeps the day counts`() {
        val p = Progress(usedDays = 8, languageDays = 4, languageLastDay = 50, lastActiveDay = 50).startFromZero("t1")
        assertEquals(8, p.usedDays)
        assertEquals(4, p.languageDays)
    }
}
