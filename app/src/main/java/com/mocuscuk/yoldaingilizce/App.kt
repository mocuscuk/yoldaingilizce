package com.mocuscuk.yoldaingilizce

import android.app.Application
import com.mocuscuk.yoldaingilizce.ai.AiClient
import com.mocuscuk.yoldaingilizce.data.ContentRepository
import com.mocuscuk.yoldaingilizce.data.EventLog
import com.mocuscuk.yoldaingilizce.data.Languages
import com.mocuscuk.yoldaingilizce.data.MemoryStore
import com.mocuscuk.yoldaingilizce.data.Migrations
import com.mocuscuk.yoldaingilizce.data.ProgressStore
import com.mocuscuk.yoldaingilizce.data.ReportStore
import com.mocuscuk.yoldaingilizce.data.StudentSummary
import com.mocuscuk.yoldaingilizce.data.TripTracker
import com.mocuscuk.yoldaingilizce.data.aiCreditsLeft

class App : Application() {
    lateinit var content: ContentRepository
        private set
    lateinit var progress: ProgressStore
        private set
    lateinit var ai: AiClient
        private set
    lateinit var trip: TripTracker
        private set
    /** Error notebook, grammar retry queue and trip history (memory.json). */
    lateinit var memory: MemoryStore
        private set
    /** Every answer, for reports later (events/YYYY-MM.jsonl). */
    lateinit var events: EventLog
        private set
    /** Weekly progress aggregates for the reports (reports.json). */
    lateinit var reports: ReportStore
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        progress = ProgressStore(this)
        val language = progress.language
        Languages.current = Languages.byCode(language)
        content = ContentRepository(this, language)
        ai = AiClient(this)
        memory = MemoryStore(filesDir, language)
        events = EventLog(filesDir)
        reports = ReportStore(filesDir)
        trip = TripTracker(progress, memory)
        ai.learner = { StudentSummary.build(progress.value, memory.value, content.topics).toPayload() }
        ai.onUsage = { task, cost -> progress.addAiUse(task, cost) }
        ai.creditsLeft = { progress.value.aiCreditsLeft(ProgressStore.today()) }
        migrateGrammarTopic()
        migrateGrammarStreak()
        runCatching { Migrations.run(filesDir, progress, memory) }
        seedUsageDays()
        refreshReports()
    }

    /** Learners from before the usage day counters: count their days from the event log, once, in the background. */
    private fun seedUsageDays() {
        if (progress.value.daysSeeded) return
        Thread({
            runCatching {
                val byLanguage = events.daysByLanguage()
                progress.seedDays(byLanguage.values.flatten().toSet(), byLanguage)
            }
        }, "usage-days").apply { isDaemon = true }.start()
    }

    /**
     * Switches the language being learned. Each language keeps its own level, words, grammar
     * ladder, error notebook and day count; XP, the days used, settings and reports are shared.
     * Call it only while no lesson is running.
     */
    fun switchLanguage(code: String) {
        val target = Languages.byCode(code)
        if (target.code == progress.language) return
        progress.switchLanguage(target.code)
        memory.switchLanguage(target.code)
        content.switchLanguage(target.code)
        Languages.current = target
    }

    /** Works out this week's progress again in the background (reads the event log). */
    fun refreshReports() {
        Thread({ runCatching { reports.refresh(events, memory.value.trips) } }, "reports").apply { isDaemon = true }.start()
    }

    /**
     * Skips the placement test and starts learning from zero (see [com.mocuscuk.yoldaingilizce.data.Progress.startFromZero]).
     * Grammar sentences queued for a retry are dropped too; the error notebook and trips stay.
     */
    fun startFromZero() {
        val first = content.topics.firstOrNull()?.id.orEmpty()
        progress.update { it.startFromZero(first) }
        memory.update { it.copy(grammarRetry = emptyList(), grammarRecent = emptyList()) }
    }

    /** Progress saved before topics had ids in progress holds only an index: store the topic id. */
    private fun migrateGrammarTopic() {
        val p = progress.value
        if (p.grammarTopicId.isNotEmpty()) return
        runCatching {
            val i = content.topicIndex(p)
            val id = content.topics[i].id
            progress.update { it.copy(grammarTopic = i, grammarTopicId = id) }
        }
    }

    /**
     * The ladder used to count answers in a row. Seed the new "last answers" list from
     * that streak, so a learner halfway up a topic keeps that progress.
     */
    private fun migrateGrammarStreak() {
        val p = progress.value
        if (p.grammarRecent.isNotEmpty() || (p.grammarStreak == 0 && p.grammarMiss == 0)) return
        val recent = List(p.grammarMiss) { false } + List(p.grammarStreak) { true }
        progress.update {
            it.copy(grammarRecent = recent, grammarTopicAnswers = recent.size, grammarStreak = 0, grammarMiss = 0)
        }
    }

    companion object {
        lateinit var instance: App
            private set
    }
}
