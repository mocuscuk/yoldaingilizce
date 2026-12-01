package com.mocuscuk.yoldaingilizce.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun File.put(path: String, text: String) = File(this, path).apply { parentFile.mkdirs(); writeText(text) }

    @Test
    fun `a backup brings every language, the reports and the AI content to another phone`() {
        val phone = tmp.newFolder()
        phone.put("progress.json", """{"xp":1234,"language":"it"}""")
        phone.put("memory.json", """{"errors":[]}""")
        phone.put("reports.json", "{}")
        phone.put("events/2026-11.jsonl", "line")
        phone.put("lang/it/progress.json", """{"level":"A2"}""")
        phone.put("ai_words.json", "[]")
        phone.put("backups/progress-s1-2026-11-01.json", "old")
        phone.put("progress.json.tmp", "half written")

        val zip = ByteArrayOutputStream()
        assertEquals(6, Backup.export(phone, zip))

        val newPhone = tmp.newFolder()
        newPhone.put("progress.json", """{"xp":5}""")
        newPhone.put("lang/el/progress.json", "{}")
        assertTrue(Backup.restore(newPhone, ByteArrayInputStream(zip.toByteArray())))

        assertEquals("""{"xp":1234,"language":"it"}""", File(newPhone, "progress.json").readText())
        assertEquals("""{"level":"A2"}""", File(newPhone, "lang/it/progress.json").readText())
        assertEquals("line", File(newPhone, "events/2026-11.jsonl").readText())
        assertTrue(File(newPhone, "ai_words.json").exists())
        assertFalse(File(newPhone, "lang/el/progress.json").exists())
        assertFalse(File(newPhone, "backups").exists())
        assertFalse(File(newPhone, "restore-staging").exists())

        val store = ProgressStore(newPhone).value
        assertEquals("it", store.language)
        assertEquals("A2", store.level)
        assertEquals(1234, store.xp)
    }

    @Test
    fun `a file that is not a backup changes nothing`() {
        val phone = tmp.newFolder()
        phone.put("progress.json", """{"xp":5}""")
        val other = ByteArrayOutputStream()
        ZipOutputStream(other).use { zip ->
            zip.putNextEntry(ZipEntry("progress.json"))
            zip.write("{}".toByteArray())
            zip.closeEntry()
        }
        assertFalse(Backup.restore(phone, ByteArrayInputStream(other.toByteArray())))
        assertFalse(Backup.restore(phone, ByteArrayInputStream("not a zip".toByteArray())))
        assertEquals("""{"xp":5}""", File(phone, "progress.json").readText())
    }

    @Test
    fun `entries that point outside the app folder are skipped`() {
        val phone = tmp.newFolder()
        val zip = ByteArrayOutputStream()
        ZipOutputStream(zip).use { z ->
            z.putNextEntry(ZipEntry(Backup.MARKER)); z.closeEntry()
            z.putNextEntry(ZipEntry("progress.json")); z.write("{}".toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry("lang/../../evil.json")); z.write("x".toByteArray()); z.closeEntry()
        }
        assertTrue(Backup.restore(phone, ByteArrayInputStream(zip.toByteArray())))
        assertFalse(File(phone.parentFile, "evil.json").exists())
    }
}
