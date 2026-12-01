package com.mocuscuk.yoldaingilizce.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

class ReportsTest {
    @get:Rule val tmp = TemporaryFolder()

    private val zone = ZoneOffset.UTC
    /** A Monday. */
    private val monday: LocalDate = LocalDate.of(2026, 11, 23)

    private fun at(day: LocalDate, hour: Int = 9) = day.atTime(hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    private fun ev(day: LocalDate, skill: Skill, kind: String, item: String, ok: Boolean?) =
        LearningEvent(at(day), skill, kind, item, ok)

    @Test
    fun weeksCountTheDaysOfEachLanguageAndShareEverythingElse() {
        val events = listOf(
            ev(monday, Skill.VOCAB, "word", "door", true),
            ev(monday.plusDays(1), Skill.VOCAB, "word", "door", true),
            ev(monday.plusDays(1), Skill.VOCAB, "word", "porta", true).copy(lang = "it"),
        )
        val w = Reports.week(events, emptyList(), monday.toEpochDay(), zone)
        assertEquals(3, w.answers)
        assertEquals(2, w.days)
        assertEquals(mapOf("en" to 2, "it" to 1), w.langDays)
        assertEquals("2 gün İngilizce, bir gün İtalyanca", Reports.languagesSaid(w.langDays))
        assertNull(Reports.languagesSaid(mapOf("en" to 4)))
    }

    @Test
    fun theSameWordInAnotherLanguageIsANewWord() {
        val events = listOf(
            ev(monday.minusDays(10), Skill.VOCAB, "word", "taxi", true),
            ev(monday, Skill.VOCAB, "word", "taxi", true).copy(lang = "it"),
        )
        val m = Reports.measure(events, monday.toEpochDay(), monday.toEpochDay() + 7, zone)
        assertNull(m[Skill.VOCAB.name])
    }

    @Test
    fun vocabularyCountsOnlyWordsAskedAgainAWeekLater() {
        val events = listOf(
            ev(monday.minusDays(10), Skill.VOCAB, "word", "apple", true),
            ev(monday.minusDays(1), Skill.VOCAB, "word", "door", true),
            ev(monday, Skill.VOCAB, "word", "apple", false), // 10 days later: counts
            ev(monday, Skill.VOCAB, "word", "door", true), // 1 day later: does not
            ev(monday, Skill.VOCAB, "word", "new", true), // first time: does not
        )
        val m = Reports.measure(events, monday.toEpochDay(), monday.toEpochDay() + 7, zone)
        assertEquals(SkillTally(1, 0), m[Skill.VOCAB.name])
    }

    @Test
    fun grammarCountsOnlySentencesNeverAskedBefore() {
        val events = listOf(
            ev(monday.minusDays(3), Skill.GRAMMAR, "grammar", "She go home.", false),
            ev(monday, Skill.GRAMMAR, "grammar", "She go home.", true),
            ev(monday, Skill.GRAMMAR, "grammar", "I am here.", true),
            ev(monday, Skill.GRAMMAR, "error_judge", "They was late.", true),
        )
        val m = Reports.measure(events, monday.toEpochDay(), monday.toEpochDay() + 7, zone)
        assertEquals(SkillTally(1, 1), m[Skill.GRAMMAR.name])
    }

    @Test
    fun speakingListeningAndScenarios() {
        val events = listOf(
            ev(monday, Skill.SPEAKING, "build", "I went home.", true),
            ev(monday, Skill.SPEAKING, "error_recall", "She has gone.", false),
            ev(monday, Skill.SPEAKING, "chat_turn", "hello", true),
            ev(monday, Skill.SPEAKING, "mistake_build", "x", false),
            ev(monday, Skill.LISTENING, "listening", "q", true),
            ev(monday, Skill.COMMUNICATION, "scenario_turn", "t", false),
            ev(monday, Skill.COMMUNICATION, "scenario", "hotel", true),
            ev(monday, Skill.SPEAKING, "build", "skip", null),
        )
        val m = Reports.measure(events, monday.toEpochDay(), monday.toEpochDay() + 7, zone)
        assertEquals(SkillTally(2, 1), m[Skill.SPEAKING.name])
        assertEquals(SkillTally(1, 1), m[Skill.LISTENING.name])
        assertEquals(SkillTally(1, 1), m[Skill.COMMUNICATION.name])
    }

    @Test
    fun weekStatsCountDaysAnswersAndTrips() {
        val events = listOf(
            ev(monday, Skill.LISTENING, "listening", "a", true),
            ev(monday.plusDays(2), Skill.LISTENING, "listening", "b", false),
            ev(monday.plusDays(7), Skill.LISTENING, "listening", "c", false), // next week
        )
        val trips = listOf(
            TripSummary(id = 1, day = monday.toEpochDay(), minutes = 20, listening = 1),
            TripSummary(id = 2, day = monday.toEpochDay() + 9, minutes = 30, listening = 1),
        )
        val w = Reports.week(events, trips, monday.toEpochDay(), zone)
        assertEquals(2, w.answers)
        assertEquals(2, w.days)
        assertEquals(1, w.trips)
        assertEquals(20, w.minutes)
        assertNull("too few answers for a rate", w.rate(Skill.LISTENING))
    }

    @Test
    fun ratesAndTrends() {
        assertNull(Reports.rate(Skill.GRAMMAR, SkillTally(3, 3)))
        assertEquals(75, Reports.rate(Skill.GRAMMAR, SkillTally(4, 3)))
        assertEquals(100, Reports.rate(Skill.COMMUNICATION, SkillTally(1, 1)))
        assertEquals(Trend.UP, Reports.trend(70, 60))
        assertEquals(Trend.DOWN, Reports.trend(50, 60))
        assertEquals(Trend.SAME, Reports.trend(62, 60))
        assertNull(Reports.trend(62, null))
    }

    @Test
    fun weekStartIsMonday() {
        assertEquals(monday, Reports.weekStart(monday.plusDays(6)))
        assertEquals(monday.toEpochDay(), Reports.weekOf(monday.plusDays(3).toEpochDay()))
    }

    private fun week(vararg rates: Pair<Skill, SkillTally>) = WeekStats(
        week = monday.toEpochDay(), skills = rates.associate { it.first.name to it.second }, answers = 50, days = 4, trips = 5, minutes = 80,
    )

    @Test
    fun weeklyReportNamesTheGainTheWeakestAndTheFocus() {
        val last = week(
            Skill.VOCAB to SkillTally(10, 8),
            Skill.GRAMMAR to SkillTally(10, 7),
            Skill.LISTENING to SkillTally(10, 4),
            Skill.SPEAKING to SkillTally(5, 3),
            Skill.COMMUNICATION to SkillTally(2, 2),
        )
        val before = week(Skill.VOCAB to SkillTally(10, 6), Skill.LISTENING to SkillTally(10, 5))
        val r = Reports.weeklyReport(last, before)
        val text = r.lines.joinToString(" ")
        assertEquals(Skill.LISTENING, r.focus)
        assertTrue(text, text.contains("4 gün"))
        assertTrue(text, text.contains("En çok ilerlediğin alan kelime"))
        assertTrue(text, text.contains("En zayıf alanın dinleme"))
        assertTrue(text, text.contains("odaklanıyoruz"))
        // About a minute of speech, not more.
        val words = text.split(" ").size
        assertTrue("$words words", words in 40..170)
    }

    @Test
    fun weeklyReportFocusesOnAnUntouchedSkillWhenAllMeasuredAreStrong() {
        val last = week(Skill.VOCAB to SkillTally(10, 9), Skill.GRAMMAR to SkillTally(10, 9))
        val r = Reports.weeklyReport(last, null, setOf(Skill.VOCAB, Skill.GRAMMAR, Skill.LISTENING))
        assertEquals(Skill.LISTENING, r.focus)
        assertTrue(r.lines.joinToString(" ").contains("hiç dinleme"))
    }

    @Test
    fun weeklyReportWithoutStudy() {
        val r = Reports.weeklyReport(WeekStats(week = monday.toEpochDay()), null)
        assertNull(r.focus)
        assertEquals(2, r.lines.size)
    }

    @Test
    fun focusMakesASkillCountAsWeaker() {
        val scores = mapOf(Skill.VOCAB to 0.8, Skill.LISTENING to 0.6)
        val focused = TripPlan.withFocus(scores, Skill.VOCAB)
        assertEquals(Skill.VOCAB, TripPlan.weakest(listOf(Skill.VOCAB, Skill.LISTENING), focused))
        assertEquals(scores, TripPlan.withFocus(scores, null))
    }

    @Test
    fun monthCountsNewWordsAndNotes() {
        val month = YearMonth.of(2026, 11)
        val events = listOf(
            ev(LocalDate.of(2026, 10, 20), Skill.VOCAB, "word", "apple", true),
            ev(LocalDate.of(2026, 11, 2), Skill.VOCAB, "word", "apple", true),
            ev(LocalDate.of(2026, 11, 2), Skill.VOCAB, "word", "door", true),
            ev(LocalDate.of(2026, 11, 3), Skill.COMMUNICATION, "scenario", "hotel", false),
        )
        val m = Reports.month(events, emptyList(), month, zone)
        assertEquals(1, m.newWords)
        assertEquals(1, m.scenarios)
        assertEquals(3, m.answers)
        assertEquals(2, m.days)
        assertFalse(Reports.monthlyNotes(m, null).isEmpty())
    }

    @Test
    fun storeKeepsFinishedWeeksAndRefreshesTheCurrentOne() {
        val dir = tmp.newFolder()
        val log = EventLog(dir, zone)
        log.log(ev(monday.minusDays(7), Skill.LISTENING, "listening", "a", true))
        log.log(ev(monday, Skill.LISTENING, "listening", "b", true))
        val store = ReportStore(dir, zone)
        store.refresh(log, emptyList(), monday.plusDays(1))
        assertTrue(store.value.week(monday.toEpochDay() - 7)!!.final)
        assertFalse(store.value.week(monday.toEpochDay())!!.final)
        log.log(ev(monday.plusDays(1), Skill.LISTENING, "listening", "c", false))
        store.refresh(log, emptyList(), monday.plusDays(1))
        assertEquals(2, store.value.week(monday.toEpochDay())!!.answers)
        // Saved and read back.
        assertEquals(2, ReportStore(dir, zone).value.week(monday.toEpochDay())!!.answers)
    }
}
