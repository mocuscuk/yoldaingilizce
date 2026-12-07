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
            "Bugün bu uygulamayı kullandığın 8'inci gün, İngilizcenin 4'üncü günü.",
            UsageDays.spokenToday(p, Languages.EN, 100),
        )
        val active = p.markActive(100)
        assertEquals(
            "Bugün bu uygulamayı kullandığın 8'inci gün, İtalyancanın 4'üncü günü.",
            UsageDays.spokenToday(active, Languages.IT, 100),
        )
    }

    @Test
    fun `turkish ordinals`() {
        val expected = mapOf(
            1 to "1'inci", 2 to "2'nci", 3 to "3'üncü", 4 to "4'üncü", 5 to "5'inci", 6 to "6'ncı",
            7 to "7'nci", 8 to "8'inci", 9 to "9'uncu", 10 to "10'uncu", 20 to "20'nci", 30 to "30'uncu",
            40 to "40'ıncı", 50 to "50'nci", 60 to "60'ıncı", 70 to "70'inci", 80 to "80'inci",
            90 to "90'ıncı", 100 to "100'üncü", 1000 to "1000'inci", 126 to "126'ncı",
        )
        expected.forEach { (n, s) -> assertEquals(s, UsageDays.ordinal(n)) }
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
