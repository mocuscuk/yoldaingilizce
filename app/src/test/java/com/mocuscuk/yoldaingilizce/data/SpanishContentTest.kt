package com.mocuscuk.yoldaingilizce.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The bundled Spanish content must pass the same checks AI content passes in the app. */
class SpanishContentTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val dir = File("src/main/assets/es")

    private inline fun <reified T> read(name: String): T = json.decodeFromString(File(dir, name).readText())

    @Test
    fun `grammar ladder is in order and every sentence passes the check`() {
        val g: GrammarFile = read("grammar.json")
        assertTrue(g.topics.isNotEmpty())
        assertEquals(g.topics.size, g.topics.map { it.id }.toSet().size)
        assertEquals(g.topics.map { levelIndex(it.lv) }.sorted(), g.topics.map { levelIndex(it.lv) })
        val ids = g.topics.map { it.id }.toSet()
        g.items.forEach {
            assertTrue("unknown topic: ${it.topic}", it.topic in ids)
            assertTrue("fails the check: ${it.s}", ContentCheck.grammar(it))
        }
        g.topics.forEach { t ->
            assertTrue("no Spanish examples: ${t.id}", t.intro.any { it.en })
            val items = g.items.filter { it.topic == t.id }
            assertTrue("too few sentences: ${t.id}", items.size >= 12 && items.count { it.ok } >= 4 && items.count { !it.ok } >= 4)
        }
    }

    @Test
    fun `words pass the check`() {
        val words: List<Word> = read<List<Word>>("words.json") + read<List<Word>>("topic_words.json")
        assertTrue(words.isNotEmpty())
        words.forEach { assertTrue("fails the check: ${it.w}", ContentCheck.word(it)) }
        words.filter { it.tp.isNotEmpty() }.forEach { assertTrue(it.tp in setOf("business", "travel", "daily")) }
    }

    @Test
    fun `dialogues and listening sentences pass the check`() {
        val dialogues: List<Dialogue> = read("dialogues.json")
        assertTrue(dialogues.isNotEmpty())
        dialogues.forEach { assertTrue("fails the check: ${it.id}", DialogueCheck.isValid(it)) }
        val listening: List<ListenItem> = read("listening.json")
        listening.forEach { assertTrue(it.wrong.size == 2 && it.tr !in it.wrong) }
    }
}
