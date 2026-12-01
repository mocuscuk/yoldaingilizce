package com.mocuscuk.yoldaingilizce.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The learning memory (error notebook, grammar retry queue, trip history) in memory.json,
 * next to progress.json. Changes are visible at once; the file is written in the background,
 * several quick changes in one go.
 *
 * Every language has its own memory (see [Languages.folder]); English uses the memory.json it
 * always had. The trip history is shared by all languages and lives in the top level file.
 */
class MemoryStore(private val dir: File, language: String = Languages.EN.code) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val file = File(dir, FILE)

    /** True when memory.json was there when the app started. */
    val existed: Boolean = file.exists()

    /** The top level memory.json: English memory plus the shared trip history. */
    @Volatile private var root: MemoryState = read(file) ?: MemoryState()
    @Volatile private var language: String = language
    private val _state = MutableStateFlow(loadLanguage(language))
    val state: StateFlow<MemoryState> = _state.asStateFlow()
    val value: MemoryState get() = _state.value

    /** Set while a backup is put in place: nothing is written any more until the app starts again. */
    @Volatile var frozen = false

    /** Switches to another language's error notebook and grammar queue; the trip history stays. */
    @Synchronized
    fun switchLanguage(code: String) {
        if (code == language) return
        flush()
        val trips = _state.value.trips
        language = code
        _state.value = loadLanguage(code).copy(trips = trips)
    }

    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "memory-writer").apply { isDaemon = true } }
    private val pending = AtomicBoolean(false)

    @Synchronized
    fun update(change: (MemoryState) -> MemoryState) {
        _state.update(change)
        if (pending.compareAndSet(false, true)) {
            writer.execute {
                pending.set(false)
                save(language, _state.value)
            }
        }
    }

    /** Waits until the last change is on disk (tests, and before a backup). */
    fun flush() {
        writer.submit {}.get(5, TimeUnit.SECONDS)
    }

    // ---- error notebook ----

    /** Notes a correction from the conversation. Returns true when it was new or counted again. */
    fun addFix(said: String, fixed: String, note: String, tr: String, rule: String): Boolean {
        val before = value
        update { ErrorBook.add(it, said, fixed, note, tr, rule, ProgressStore.today()) }
        return value !== before
    }

    fun dueErrors(limit: Int): List<ErrorEntry> = ErrorBook.due(value, ProgressStore.today(), limit)

    fun gradeError(id: String, ok: Boolean?) = update { ErrorBook.grade(it, id, ok, ProgressStore.today()) }

    fun removeError(id: String) = update { ErrorBook.remove(it, id) }

    fun saveTrip(trip: TripSummary) = update { ErrorBook.saveTrip(it, trip) }

    // ---- scenarios ----

    fun nextScenario(level: String, avoid: String = ""): Scenario = Scenarios.next(level, value.scenarios, avoid)

    fun scenarioPlayed(id: String, reached: Boolean) =
        update { it.copy(scenarios = Scenarios.record(it.scenarios, id, reached, ProgressStore.today())) }

    private fun loadLanguage(code: String): MemoryState =
        if (code == Languages.EN.code) root
        else (read(File(Languages.folder(dir, code), FILE)) ?: MemoryState()).copy(trips = root.trips)

    private fun read(f: File): MemoryState? =
        runCatching { if (f.exists()) json.decodeFromString<MemoryState>(f.readText()) else null }.getOrNull()

    /** Runs on the writer thread only, so it needs no lock (and must not take this store's lock: see [switchLanguage]). */
    private fun save(code: String, m: MemoryState) {
        if (frozen) return
        if (code == Languages.EN.code) {
            root = m
        } else {
            write(File(Languages.folder(dir, code), FILE), m.copy(trips = emptyList()))
            root = root.copy(trips = m.trips)
        }
        write(file, root)
    }

    private fun write(file: File, m: MemoryState) {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(json.encodeToString(m))
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        }
    }

    companion object {
        const val FILE = "memory.json"
    }
}
