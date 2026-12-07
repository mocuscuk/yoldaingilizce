package com.mocuscuk.yoldaingilizce.data

import android.content.Context
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * The learner's progress in the language being learned, kept in small JSON files.
 *
 * Every language has its own progress file (see [Languages.folder]); English uses the
 * progress.json it always had. Things shared by all languages (XP, the days used,
 * settings, AI credits, the chosen language) live in the top level progress.json and are
 * copied into [state], so the rest of the app sees one [Progress] as before.
 */
class ProgressStore(private val dir: File) {
    constructor(context: Context) : this(context.filesDir)

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val rootFile = File(dir, FILE)

    /** The top level progress.json: English progress plus everything shared. */
    private var root: Progress = read(rootFile) ?: Progress()
    private val _state = MutableStateFlow(loadLanguage(root.language))
    val state: StateFlow<Progress> = _state.asStateFlow()
    val value: Progress get() = _state.value

    /** Set while a backup is put in place: nothing is written any more until the app starts again. */
    @Volatile var frozen = false

    /** Code of the language being learned. */
    val language: String get() = value.language

    @Synchronized
    fun update(change: (Progress) -> Progress) {
        val next = change(_state.value)
        _state.value = next
        save(next)
    }

    /**
     * Switches to another language: its own progress comes back, the shared part stays.
     * A language never studied starts from the beginning, with its placement test.
     */
    @Synchronized
    fun switchLanguage(code: String) {
        val current = _state.value
        if (code == current.language) return
        val shared = current.copy(language = code)
        val next = (if (code == Languages.EN.code) root else read(fileFor(code)) ?: Progress()).withShared(shared)
        _state.value = next
        save(next)
    }

    fun addXp(points: Int) = update { it.copy(xp = it.xp + points) }

    /** Counts today as a day the app was used and a day of the current language. Nothing is ever reset. */
    fun markActiveToday(today: Long = today()) = update { it.markActive(today) }

    /**
     * One time fill of the day counters for learners who used the app before they existed:
     * [appDays] are the days with any answer, [byLanguage] the days with answers per language.
     * The old streak is a lower bound for the app days. Counters are never lowered.
     */
    @Synchronized
    fun seedDays(appDays: Set<Long>, byLanguage: Map<String, Set<Long>>) {
        val current = _state.value
        if (current.daysSeeded) return
        for (lang in Languages.ALL) {
            if (lang.code == current.language) continue
            val days = byLanguage[lang.code].orEmpty()
            if (days.isEmpty()) continue
            if (lang.code == Languages.EN.code) {
                root = root.withLanguageDays(days)
            } else {
                val file = fileFor(lang.code)
                read(file)?.let { if (!frozen) write(file, it.withLanguageDays(days)) }
            }
        }
        update {
            it.withLanguageDays(byLanguage[it.language].orEmpty()).copy(
                usedDays = maxOf(it.usedDays, appDays.size, it.streakDays),
                daysSeeded = true,
            )
        }
    }

    fun reset() = update {
        Progress(languageDays = it.languageDays, languageLastDay = it.languageLastDay).withShared(it)
    }

    /** Counts one AI request of [task] that cost [cost] dollars. */
    fun addAiUse(task: String, cost: Double) = update { it.addAiUse(task, cost, today()) }

    private fun loadLanguage(code: String): Progress =
        if (code == Languages.EN.code) root else (read(fileFor(code)) ?: Progress()).withShared(root)

    private fun fileFor(code: String): File = File(Languages.folder(dir, code), FILE)

    private fun read(file: File): Progress? =
        runCatching { if (file.exists()) json.decodeFromString<Progress>(file.readText()) else null }.getOrNull()

    private fun save(p: Progress) {
        if (frozen) return
        root = if (p.language == Languages.EN.code) p else root.withShared(p).also { write(fileFor(p.language), p) }
        write(rootFile, root)
    }

    private fun write(file: File, p: Progress) {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(json.encodeToString(p))
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        }
    }

    companion object {
        const val FILE = "progress.json"

        fun today(): Long = LocalDate.now().toEpochDay()
    }
}
