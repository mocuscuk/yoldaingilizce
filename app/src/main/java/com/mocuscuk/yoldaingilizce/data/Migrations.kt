package com.mocuscuk.yoldaingilizce.data

import java.io.File
import java.time.LocalDate

/**
 * Data format upgrades that run when the app starts. They only ever add: nothing in
 * progress.json is moved, renamed or removed, so an older version of the app can still
 * read it (it ignores fields it does not know, and never opens memory.json).
 * Before the format number goes up, progress.json is copied to backups/.
 */
object Migrations {
    /** 1 = files saved before the learning memory, 2 = with memory.json and the event log. */
    const val SCHEMA = 2

    const val BACKUP_FOLDER = "backups"
    const val KEEP_BACKUPS = 3

    fun run(dir: File, progress: ProgressStore, memory: MemoryStore, today: LocalDate = LocalDate.now()) {
        val p = progress.value
        if (p.schema < SCHEMA) {
            backup(dir, p.schema, today)
            progress.update { it.copy(schema = SCHEMA) }
        }
        // First start with the memory: the last trip becomes the first entry of the trip history.
        if (!memory.existed && memory.value.trips.isEmpty()) {
            p.lastTrip?.takeIf { !it.empty }?.let { memory.saveTrip(it) }
        }
    }

    /** Copies progress.json to backups/progress-s<schema>-<date>.json and keeps the newest [KEEP_BACKUPS]. */
    fun backup(dir: File, schema: Int, today: LocalDate): File? {
        val source = File(dir, ProgressStore.FILE)
        if (!source.exists()) return null
        val folder = File(dir, BACKUP_FOLDER).apply { mkdirs() }
        val target = File(folder, "progress-s$schema-$today.json")
        val copied = runCatching { source.copyTo(target, overwrite = true) }.getOrNull()
        folder.listFiles { f -> f.name.startsWith("progress-") }
            // Newest date first; the date is the part after "progress-s<n>-".
            ?.sortedWith(compareByDescending<File> { it.name.substringAfter("progress-s").substringAfter("-") }.thenByDescending { it.name })
            ?.drop(KEEP_BACKUPS)
            ?.forEach { it.delete() }
        return copied
    }
}
