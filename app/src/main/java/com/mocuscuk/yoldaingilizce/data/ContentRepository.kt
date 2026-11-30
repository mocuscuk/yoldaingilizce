package com.mocuscuk.yoldaingilizce.data

import android.content.Context
import com.mocuscuk.yoldaingilizce.ai.AiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Lesson content: the seed lists bundled in assets, plus anything the AI
 * generated earlier (cached on disk, so it also works offline in a tunnel).
 */
class ContentRepository(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val aiWordsFile = File(context.filesDir, "ai_words.json")
    private val aiGrammarFile = File(context.filesDir, "ai_grammar.json")
    private val aiBuildFile = File(context.filesDir, "ai_build.json")
    private val aiDialoguesFile = File(context.filesDir, "ai_dialogues.json")

    private val seedWords: List<Word> by lazy { readAsset("words.json") }
    private val topicWords: List<Word> by lazy { readAsset("topic_words.json") }
    private val seedGrammar: GrammarFile by lazy { readAsset("grammar.json") }
    private val listening: List<ListenItem> by lazy { readAsset("listening.json") }
    private val seedDialogues: List<Dialogue> by lazy { readAsset("dialogues.json") }

    @Volatile private var aiWords: List<Word> = readFile(aiWordsFile) ?: emptyList()
    @Volatile private var aiGrammar: List<GrammarItem> = readFile(aiGrammarFile) ?: emptyList()
    @Volatile private var aiBuild: List<BuildItem> = readFile(aiBuildFile) ?: emptyList()
    @Volatile private var aiDialogues: List<Dialogue> = readFile(aiDialoguesFile) ?: emptyList()

    val topics: List<GrammarTopic> get() = seedGrammar.topics

    /** All words, easiest level first, without duplicates. Themed words win over plain ones. */
    fun allWords(): List<Word> =
        (topicWords + aiWords.filter { it.tp.isNotEmpty() } + seedWords + aiWords.filter { it.tp.isEmpty() })
            .distinctBy { it.w.lowercase() }
            .sortedBy { levelIndex(it.lv) }

    fun wordsAt(level: String): List<Word> = allWords().filter { it.lv == level }

    /** Where the learner is on the ladder. Old progress (index only) is mapped by topic id. */
    fun topicIndex(p: Progress): Int {
        val list = topics
        if (p.grammarTopicId.isNotEmpty()) {
            val i = list.indexOfFirst { it.id == p.grammarTopicId }
            if (i >= 0) return i
            return p.grammarTopic.coerceIn(0, list.lastIndex)
        }
        val legacy = LEGACY_GRAMMAR_ORDER.getOrNull(p.grammarTopic) ?: return p.grammarTopic.coerceIn(0, list.lastIndex)
        return list.indexOfFirst { it.id == legacy }.coerceAtLeast(0)
    }

    fun topicById(id: String): GrammarTopic? = topics.firstOrNull { it.id == id }

    /** Sentences the AI wrote for this topic. */
    fun aiItemsFor(topicId: String): List<GrammarItem> = aiGrammar.filter { it.topic == topicId }

    fun itemsFor(topicId: String): List<GrammarItem> =
        seedGrammar.items.filter { it.topic == topicId } + aiGrammar.filter { it.topic == topicId }

    fun seedItemsAt(level: String): List<GrammarItem> {
        val ids = topics.filter { it.lv == level }.map { it.id }.toSet()
        return seedGrammar.items.filter { it.topic in ids }
    }

    /** Listening questions at this level. */
    fun listeningAt(level: String): List<ListenItem> = listening.filter { it.lv == level }

    /** All listening dialogues: the bundled set first, then the checked AI ones. */
    fun dialogues(): List<Dialogue> = (seedDialogues + aiDialogues).distinctBy { it.id }

    fun dialoguesAt(level: String): List<Dialogue> = dialogues().filter { it.lv == level }

    fun dialogue(id: String): Dialogue? = dialogues().firstOrNull { it.id == id }

    /**
     * Asks the AI for new dialogues at this level. The server writes them and has a second
     * pass answer the questions; here they must also pass [DialogueCheck]. Returns how many were added.
     */
    suspend fun expandDialogues(ai: AiClient, level: String, count: Int = 3): Int {
        val existing = dialogues()
        val titles = existing.filter { it.lv == level }.map { it.tr }
        val fresh = ai.dialogues(level, count, titles)
            .mapIndexed { i, d -> d.copy(id = "ai_${level.lowercase()}_${System.currentTimeMillis()}_$i", lv = level) }
            .filter { DialogueCheck.isValid(it) }
        val seenTitles = existing.map { it.tr.lowercase() }.toMutableSet()
        val added = fresh.filter { seenTitles.add(it.tr.lowercase()) }
        if (added.isNotEmpty()) {
            aiDialogues = aiDialogues + added
            writeFile(aiDialoguesFile, aiDialogues)
        }
        return added.size
    }

    /**
     * Asks the AI for new words at this level (and theme). The server keeps only words a second
     * pass agreed with, and [ContentCheck] drops what is still broken. Returns how many were added.
     */
    suspend fun expandWords(ai: AiClient, level: String, count: Int = 30, topic: WordTopic? = null): Int {
        val known = allWords().map { it.w }
        val fresh = ai.words(level, count, known, topic)
            .map { it.copy(w = it.w.trim(), tr = it.tr.trim(), ex = it.ex.trim(), lv = level, tp = topic?.id.orEmpty()) }
            .filter { ContentCheck.word(it) }
        val existing = known.map { it.lowercase() }.toSet()
        val added = fresh.filter { it.w.lowercase() !in existing }.distinctBy { it.w.lowercase() }
        if (added.isNotEmpty()) {
            aiWords = aiWords + added
            writeFile(aiWordsFile, aiWords)
        }
        return added.size
    }

    /** Asks the AI for new true/false sentences on this topic. */
    suspend fun expandGrammar(ai: AiClient, topic: GrammarTopic, count: Int = 10): Int {
        val fresh = ai.grammar(topic, count).map { it.copy(topic = topic.id) }
        val existing = itemsFor(topic.id).map { it.s.lowercase() }.toSet()
        val added = fresh.filter { ContentCheck.grammar(it) && it.s.lowercase() !in existing }
            .distinctBy { it.s.lowercase() }
        if (added.isNotEmpty()) {
            aiGrammar = aiGrammar + added
            writeFile(aiGrammarFile, aiGrammar)
        }
        return added.size
    }

    /** Turkish sentences to say in English for this grammar topic (written by the AI, kept offline). */
    fun buildItemsFor(topicId: String): List<BuildItem> = aiBuild.filter { it.topic == topicId }

    /** Asks the AI for new Turkish sentences to build on this topic. Returns how many were added. */
    suspend fun expandBuild(ai: AiClient, topic: GrammarTopic, count: Int = 12): Int {
        val existing = buildItemsFor(topic.id).map { it.tr.lowercase() }.toSet()
        val added = ai.buildSentences(topic, count, existing.toList())
            .map { it.copy(topic = topic.id) }
            .filter { ContentCheck.build(it) && it.tr.lowercase() !in existing }
            .distinctBy { it.tr.lowercase() }
        if (added.isNotEmpty()) {
            aiBuild = aiBuild + added
            writeFile(aiBuildFile, aiBuild)
        }
        return added.size
    }

    private inline fun <reified T> readAsset(name: String): T =
        context.assets.open(name).bufferedReader().use { json.decodeFromString(it.readText()) }

    private inline fun <reified T> readFile(file: File): T? =
        runCatching { if (file.exists()) json.decodeFromString<T>(file.readText()) else null }.getOrNull()

    private suspend inline fun <reified T> writeFile(file: File, value: T) = withContext(Dispatchers.IO) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(json.encodeToString(value))
        tmp.renameTo(file)
    }
}
