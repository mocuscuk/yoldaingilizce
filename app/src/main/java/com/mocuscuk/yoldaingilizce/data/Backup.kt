package com.mocuscuk.yoldaingilizce.data

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * "İlerlememi dosyaya kaydet / dosyadan yükle": every language's progress, the error
 * notebooks, the shared streak and XP, the reports and the AI made content in one zip file,
 * so nothing is lost when the phone changes. There is no account: the file is the backup.
 */
object Backup {
    /** Written into every backup, so a random zip file is not taken for one. */
    const val MARKER = "yolda-yedek.txt"

    /** The folder a restore is unpacked into before it replaces anything. */
    private const val STAGING = "restore-staging"

    /** Files (relative to the app's files folder) that belong in a backup. */
    fun belongs(path: String): Boolean {
        if (path.endsWith(".tmp")) return false
        return path == ProgressStore.FILE ||
            path == MemoryStore.FILE ||
            path == ReportStore.FILE ||
            path.startsWith(EventLog.FOLDER + "/") ||
            path.startsWith("lang/") ||
            (path.startsWith("ai_") && path.endsWith(".json") && !path.contains('/'))
    }

    /** Writes the backup of [dir] to [out]. Returns how many files went in. */
    fun export(dir: File, out: OutputStream): Int {
        var count = 0
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry(MARKER))
            zip.write("Yolda İngilizce yedeği\n".toByteArray())
            zip.closeEntry()
            dir.walkTopDown().filter { it.isFile }.forEach { f ->
                val path = f.relativeTo(dir).invariantSeparatorsPath
                if (!belongs(path)) return@forEach
                zip.putNextEntry(ZipEntry(path))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
                count++
            }
        }
        return count
    }

    /**
     * Replaces the progress in [dir] with the backup read from [input]. The backup is unpacked
     * and checked first; when it is not a backup of this app nothing is changed and false is returned.
     * The app must start again afterwards, so that everything is read from the restored files.
     */
    fun restore(dir: File, input: InputStream): Boolean {
        val staging = File(dir, STAGING)
        staging.deleteRecursively()
        staging.mkdirs()
        try {
            var marked = false
            ZipInputStream(input).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val path = entry.name
                    if (path == MARKER) marked = true
                    if (entry.isDirectory || !belongs(path) || path.split('/').any { it == ".." || it.isEmpty() }) continue
                    val target = File(staging, path)
                    if (!target.canonicalPath.startsWith(staging.canonicalPath + File.separator)) continue
                    target.parentFile?.mkdirs()
                    target.outputStream().use { zip.copyTo(it) }
                }
            }
            if (!marked || !File(staging, ProgressStore.FILE).isFile) return false

            // The backup is good: take out today's progress, then move the backup in.
            dir.walkTopDown().filter { it.isFile && belongs(it.relativeTo(dir).invariantSeparatorsPath) }.toList()
                .forEach { it.delete() }
            File(dir, "lang").deleteRecursively()
            staging.walkTopDown().filter { it.isFile }.forEach { f ->
                val target = File(dir, f.relativeTo(staging).path)
                target.parentFile?.mkdirs()
                if (!f.renameTo(target)) f.copyTo(target, overwrite = true)
            }
            return true
        } finally {
            staging.deleteRecursively()
        }
    }
}
