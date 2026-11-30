package com.mocuscuk.yoldaingilizce.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** Everything kept in reports.json. */
@Serializable
data class ReportState(
    /** Weekly aggregates, oldest first; the newest may be the week still going on. */
    val weeks: List<WeekStats> = emptyList(),
    /** Monday (epoch day) of the week whose spoken report was already given; -1 before the first. */
    val spokenWeek: Long = -1,
    /** Skill name the weekly report picked to work on, for the week starting on [focusWeek]. */
    val focus: String = "",
    val focusWeek: Long = -1,
) {
    fun week(monday: Long): WeekStats? = weeks.firstOrNull { it.week == monday }
}

/**
 * The weekly progress aggregates (reports.json), worked out from the event log and the
 * trip history. Past weeks are stored once; the current week is worked out again on refresh.
 */
class ReportStore(dir: File, private val zone: ZoneId = ZoneId.systemDefault()) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val file = File(dir, FILE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<ReportState> = _state.asStateFlow()
    val value: ReportState get() = _state.value

    @Synchronized
    fun update(change: (ReportState) -> ReportState) {
        _state.update(change)
        save(_state.value)
    }

    /** The events of the last few months, enough history for the measures, oldest first. Slow: call off the main thread. */
    fun history(events: EventLog, today: LocalDate = LocalDate.now(), months: Int = HISTORY_MONTHS): List<LearningEvent> {
        val now = YearMonth.from(today)
        return (months - 1 downTo 0).flatMap { runCatching { events.read(now.minusMonths(it.toLong())) }.getOrDefault(emptyList()) }
            .sortedBy { it.t }
    }

    /**
     * Works out this week and any of the last [BACKFILL_WEEKS] weeks that are missing, and saves them.
     * Slow (reads the event log): call off the main thread.
     */
    @Synchronized
    fun refresh(events: EventLog, trips: List<TripSummary>, today: LocalDate = LocalDate.now()) {
        runCatching { events.flush() }
        val all = history(events, today)
        val thisWeek = Reports.weekStart(today).toEpochDay()
        var weeks = value.weeks
        for (i in BACKFILL_WEEKS downTo 0) {
            val monday = thisWeek - 7L * i
            // A finished week does not change any more: keep it once it is stored.
            if (weeks.any { it.week == monday && it.final }) continue
            val w = Reports.week(all, trips, monday, zone).copy(final = i > 0)
            if (w.answers == 0 && i > 0) continue
            weeks = Reports.keep(weeks, w)
        }
        update { it.copy(weeks = weeks) }
    }

    /** The focus skill of this week, or null. */
    fun focus(today: LocalDate = LocalDate.now()): Skill? {
        val s = value
        if (s.focusWeek != Reports.weekStart(today).toEpochDay()) return null
        return Skill.entries.firstOrNull { it.name == s.focus }
    }

    private fun load(): ReportState =
        runCatching { if (file.exists()) json.decodeFromString<ReportState>(file.readText()) else null }
            .getOrNull() ?: ReportState()

    private fun save(s: ReportState) {
        runCatching {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(json.encodeToString(s))
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        }
    }

    companion object {
        const val FILE = "reports.json"

        /** Months of events read: the month itself and enough before it for "a week later" and "never seen". */
        const val HISTORY_MONTHS = 4

        /** Past weeks filled in when missing (e.g. weeks before the reports existed). */
        const val BACKFILL_WEEKS = 8
    }
}
