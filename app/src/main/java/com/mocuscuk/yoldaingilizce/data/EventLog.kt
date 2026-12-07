package com.mocuscuk.yoldaingilizce.data

import android.util.Log
import java.io.File
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Every answer, one JSON line each, in events/YYYY-MM.jsonl. Only ever appended to.
 * Weekly reports and skill scores will be worked out from these files later.
 * Writing happens in the background and a failure never stops a lesson.
 */
class EventLog(dir: File, private val zone: ZoneId = ZoneId.systemDefault()) {
    private val json = Json { encodeDefaults = false }
    private val folder = File(dir, FOLDER)
    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "event-log").apply { isDaemon = true } }
    @Volatile private var pruned = false

    fun log(event: LearningEvent) {
        writer.execute {
            try {
                append(event)
            } catch (e: Exception) {
                runCatching { Log.w("EventLog", "could not write event", e) }
            }
        }
    }

    /** Waits until everything logged so far is on disk. */
    fun flush() {
        writer.submit {}.get(5, TimeUnit.SECONDS)
    }

    /** The events of one month, oldest first. Broken lines are skipped. */
    fun read(month: YearMonth): List<LearningEvent> {
        val f = fileFor(month)
        if (!f.exists()) return emptyList()
        return f.readLines().mapNotNull { line ->
            runCatching { json.decodeFromString<LearningEvent>(line) }.getOrNull()
        }
    }

    /**
     * The days (epoch days) with at least one answer in the kept months, per language code.
     * Used once to fill the usage day counters of learners from before they existed.
     */
    fun daysByLanguage(now: YearMonth = YearMonth.now(zone)): Map<String, Set<Long>> {
        val days = mutableMapOf<String, MutableSet<Long>>()
        for (i in 0 until KEEP_MONTHS) {
            read(now.minusMonths(i.toLong())).forEach { e ->
                val day = Instant.ofEpochMilli(e.t).atZone(zone).toLocalDate().toEpochDay()
                days.getOrPut(e.lang) { mutableSetOf() }.add(day)
            }
        }
        return days
    }

    fun fileFor(month: YearMonth): File = File(folder, "$month.jsonl")

    private fun append(event: LearningEvent) {
        folder.mkdirs()
        val month = YearMonth.from(Instant.ofEpochMilli(event.t).atZone(zone))
        fileFor(month).appendText(json.encodeToString(event) + "\n")
        if (!pruned) {
            pruned = true
            prune(month)
        }
    }

    /** Keeps the last [KEEP_MONTHS] months. */
    private fun prune(now: YearMonth) {
        val oldest = now.minusMonths(KEEP_MONTHS - 1L)
        folder.listFiles()?.forEach { f ->
            val m = runCatching { YearMonth.parse(f.name.removeSuffix(".jsonl")) }.getOrNull() ?: return@forEach
            if (m.isBefore(oldest)) f.delete()
        }
    }

    companion object {
        const val FOLDER = "events"
        const val KEEP_MONTHS = 12
    }
}
