package com.mocuscuk.yoldaingilizce.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate

class MigrationsTest {
    @get:Rule
    val tmp = TemporaryFolder()

    /** A progress file as the app wrote it before the learning memory (no "schema", trips without ids). */
    private val oldProgress = """
        {"placementDone":true,"level":"B1","grammarLevel":"A2",
         "words":{"achieve":{"box":3,"due":20010,"seen":5,"right":4}},
         "grammarTopic":12,"grammarTopicId":"past_simple","grammarIntros":["be_present"],
         "grammarMistakes":{"past_simple":2},"grammarReview":{"articles":3},
         "grammarCheckpoints":[0],"xp":1234,"streakDays":6,"lastActiveDay":20005,
         "voice":true,"wordTopic":"travel",
         "lastTrip":{"day":20005,"minutes":42,"words":30,"known":20,"newWords":5,"grammar":16,"grammarRight":12,"chatTurns":4,"xp":300,"spoken":false}}
    """.trimIndent()

    private fun write(dir: File) = File(dir, ProgressStore.FILE).writeText(oldProgress)

    @Test
    fun `old progress is read, backed up and kept as it was`() {
        val dir = tmp.newFolder()
        write(dir)
        val progress = ProgressStore(dir)
        val memory = MemoryStore(dir)
        assertEquals(1, progress.value.schema)

        Migrations.run(dir, progress, memory, LocalDate.of(2026, 12, 1))

        val backup = File(dir, "backups/progress-s1-2026-12-01.json")
        assertTrue(backup.exists())
        assertEquals(oldProgress, backup.readText())

        val p = ProgressStore(dir).value
        assertEquals(Migrations.SCHEMA, p.schema)
        assertEquals("B1", p.level)
        assertEquals("A2", p.grammarLevel)
        assertEquals(3, p.words.getValue("achieve").box)
        assertEquals("past_simple", p.grammarTopicId)
        assertEquals(mapOf("articles" to 3), p.grammarReview)
        assertEquals(1234, p.xp)
        assertEquals(6, p.streakDays)
        assertEquals("travel", p.wordTopic)

        // The last trip becomes the first entry of the trip history.
        memory.flush()
        assertEquals(42, MemoryStore(dir).value.trips.single().minutes)
    }

    @Test
    fun `every old field is still in the file after the upgrade`() {
        val dir = tmp.newFolder()
        write(dir)
        Migrations.run(dir, ProgressStore(dir), MemoryStore(dir), LocalDate.of(2026, 12, 1))
        val before = Json.parseToJsonElement(oldProgress).jsonObject
        val after = Json.parseToJsonElement(File(dir, ProgressStore.FILE).readText()).jsonObject
        for ((key, value) in before) {
            if (key == "lastTrip") continue // only gains fields with defaults
            assertEquals(key, value, after[key])
        }
        val trip = after["lastTrip"] as JsonObject
        for ((key, value) in before["lastTrip"] as JsonObject) assertEquals(key, value, trip[key])
    }

    @Test
    fun `running again changes nothing`() {
        val dir = tmp.newFolder()
        write(dir)
        val progress = ProgressStore(dir)
        val memory = MemoryStore(dir)
        Migrations.run(dir, progress, memory, LocalDate.of(2026, 12, 1))
        Migrations.run(dir, progress, memory, LocalDate.of(2026, 12, 2))
        assertFalse(File(dir, "backups/progress-s2-2026-12-02.json").exists())
        assertEquals(1, memory.value.trips.size)
    }

    @Test
    fun `a fresh install needs no backup`() {
        val dir = tmp.newFolder()
        val progress = ProgressStore(dir)
        Migrations.run(dir, progress, MemoryStore(dir), LocalDate.of(2026, 12, 1))
        assertNull(File(dir, "backups").listFiles()?.firstOrNull())
        assertEquals(Migrations.SCHEMA, progress.value.schema)
    }

    @Test
    fun `only the newest backups are kept`() {
        val dir = tmp.newFolder()
        write(dir)
        for (d in 1..5) Migrations.backup(dir, 1, LocalDate.of(2026, 12, d))
        val names = File(dir, "backups").list()!!.sorted()
        assertEquals(
            listOf("progress-s1-2026-12-03.json", "progress-s1-2026-12-04.json", "progress-s1-2026-12-05.json"),
            names,
        )
    }

    @Test
    fun `an older app version can still read the new files`() {
        val dir = tmp.newFolder()
        write(dir)
        val progress = ProgressStore(dir)
        Migrations.run(dir, progress, MemoryStore(dir), LocalDate.of(2026, 12, 1))
        progress.update { it.copy(lastTrip = it.lastTrip!!.copy(id = 99, newErrors = 2)) }
        // The old app reads with ignoreUnknownKeys; unknown fields such as "schema" must not break it.
        val oldReader = Json { ignoreUnknownKeys = true }
        val text = File(dir, ProgressStore.FILE).readText()
        val obj = oldReader.parseToJsonElement(text).jsonObject
        assertTrue("schema" in obj)
        val p = oldReader.decodeFromString(Progress.serializer(), text)
        assertEquals(1234, p.xp)
    }

    @Test
    fun `a broken memory file does not stop the app`() {
        val dir = tmp.newFolder()
        File(dir, MemoryStore.FILE).writeText("{not json")
        val memory = MemoryStore(dir)
        assertTrue(memory.value.errors.isEmpty())
    }

    @Test
    fun `memory is written to disk and read back`() {
        val dir = tmp.newFolder()
        val memory = MemoryStore(dir)
        assertTrue(memory.addFix("He don't like it", "He doesn't like it", "Üçüncü tekil şahıs", "Onu sevmiyor.", "third person"))
        assertFalse(memory.addFix("Fine", "fine", "", "", ""))
        memory.flush()
        val again = MemoryStore(dir)
        assertTrue(again.existed)
        assertEquals("He doesn't like it", again.value.errors.single().fixed)
    }
}
