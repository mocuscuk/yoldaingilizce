package com.mocuscuk.yoldaingilizce.data

import android.content.Context
import com.mocuscuk.yoldaingilizce.ai.AiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.serializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Lesson content: the seed lists bundled in assets, plus anything the AI
 * generated earlier (cached on disk, so it also works offline in a tunnel).
 */
class ContentRepository(private val context: Context, language: String = Languages.EN.code) {
    private val json = Json { ignoreUnknownKeys = true }

    /** Content of one language: bundled seed lists and the AI cache, each in the language's own folder. */
    private inner class Pack(val code: String) {
        private val folder = Languages.folder(context.filesDir, code)
        val aiWordsFile = File(folder, "ai_words.json")
        val aiGrammarFile = File(folder, "ai_grammar.json")
        val aiBuildFile = File(folder, "ai_build.json")
        val aiDialoguesFile = File(folder, "ai_dialogues.json")

        val seedWords: List<Word> by lazy { readAsset(code, "words.json", serializer<List<Word>>()) ?: emptyList() }
        val topicWords: List<Word> by lazy { readAsset(code, "topic_words.json", serializer<List<Word>>()) ?: emptyList() }
        val warmupWords: List<Word> by lazy { readAsset(code, "warmup.json", serializer<List<Word>>()) ?: emptyList() }
        val seedGrammar: GrammarFile by lazy {
            readAsset(code, "grammar.json", serializer<GrammarFile>()) ?: GrammarFile(emptyList(), emptyList())
        }
        val listening: List<ListenItem> by lazy { readAsset(code, "listening.json", serializer<List<ListenItem>>()) ?: emptyList() }
        val seedDialogues: List<Dialogue> by lazy { readAsset(code, "dialogues.json", serializer<List<Dialogue>>()) ?: emptyList() }

        @Volatile var aiWords: List<Word> = readFile(aiWordsFile, serializer<List<Word>>()) ?: emptyList()
        @Volatile var aiGrammar: List<GrammarItem> = readFile(aiGrammarFile, serializer<List<GrammarItem>>()) ?: emptyList()
        @Volatile var aiBuild: List<BuildItem> = readFile(aiBuildFile, serializer<List<BuildItem>>()) ?: emptyList()
        @Volatile var aiDialogues: List<Dialogue> = readFile(aiDialoguesFile, serializer<List<Dialogue>>()) ?: emptyList()
    }

    @Volatile private var pack = Pack(language)
    private val c: Pack get() = pack

    /** Code of the language whose content is loaded. */
    val language: String get() = pack.code

    /** Loads another language's content. */
    fun switchLanguage(code: String) {
        if (code != pack.code) pack = Pack(code)
    }

    val topics: List<GrammarTopic> get() = c.seedGrammar.topics

    /** Words taught first to a beginner, in teaching order (see [Warmup]). */
    fun warmupWords(): List<Word> = c.warmupWords

    /**
     * All words, easiest level first, without duplicates. Warm-up words come first and win over
     * the others; themed words win over plain ones.
     */
    fun allWords(): List<Word> =
        (c.warmupWords + c.topicWords + c.aiWords.filter { it.tp.isNotEmpty() } + c.seedWords + c.aiWords.filter { it.tp.isEmpty() })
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
    fun aiItemsFor(topicId: String): List<GrammarItem> = c.aiGrammar.filter { it.topic == topicId }

    fun itemsFor(topicId: String): List<GrammarItem> =
        c.seedGrammar.items.filter { it.topic == topicId } + c.aiGrammar.filter { it.topic == topicId }

    fun seedItemsAt(level: String): List<GrammarItem> {
        val ids = topics.filter { it.lv == level }.map { it.id }.toSet()
        return c.seedGrammar.items.filter { it.topic in ids }
    }

    /** Listening questions at this level. */
    fun listeningAt(level: String): List<ListenItem> = c.listening.filter { it.lv == level }

    /** All listening dialogues: the bundled set first, then the checked AI ones. */
    fun dialogues(): List<Dialogue> = (c.seedDialogues + c.aiDialogues).distinctBy { it.id }

    fun dialoguesAt(level: String): List<Dialogue> = dialogues().filter { it.lv == level }

    fun dialogue(id: String): Dialogue? = dialogues().firstOrNull { it.id == id }

    /**
     * Asks the AI for new dialogues at this level. The server writes them and has a second
     * pass answer the questions; here they must also pass [DialogueCheck]. Returns how many were added.
     */
    suspend fun expandDialogues(ai: AiClient, level: String, count: Int = 3): Int {
        val c = pack
        val existing = dialogues()
        val titles = existing.filter { it.lv == level }.map { it.tr }
        val fresh = ai.dialogues(level, count, titles)
            .mapIndexed { i, d -> d.copy(id = "ai_${level.lowercase()}_${System.currentTimeMillis()}_$i", lv = level) }
            .filter { DialogueCheck.isValid(it) }
        val seenTitles = existing.map { it.tr.lowercase() }.toMutableSet()
        val added = fresh.filter { seenTitles.add(it.tr.lowercase()) }
        if (added.isNotEmpty()) {
            c.aiDialogues = c.aiDialogues + added
            writeFile(c.aiDialoguesFile, c.aiDialogues)
        }
        return added.size
    }

    /**
     * Asks the AI for new words at this level (and theme). The server keeps only words a second
     * pass agreed with, and [ContentCheck] drops what is still broken. Returns how many were added.
     */
    suspend fun expandWords(ai: AiClient, level: String, count: Int = 30, topic: WordTopic? = null): Int {
        val c = pack
        val known = allWords().map { it.w }
        val fresh = ai.words(level, count, known, topic)
            .map { it.copy(w = it.w.trim(), tr = it.tr.trim(), ex = it.ex.trim(), lv = level, tp = topic?.id.orEmpty()) }
            .filter { ContentCheck.word(it) }
        val existing = known.map { it.lowercase() }.toSet()
        val added = fresh.filter { it.w.lowercase() !in existing }.distinctBy { it.w.lowercase() }
        if (added.isNotEmpty()) {
            c.aiWords = c.aiWords + added
            writeFile(c.aiWordsFile, c.aiWords)
        }
        return added.size
    }

    /** Asks the AI for new true/false sentences on this topic. */
    suspend fun expandGrammar(ai: AiClient, topic: GrammarTopic, count: Int = 10): Int {
        val c = pack
        val fresh = ai.grammar(topic, count).map { it.copy(topic = topic.id) }
        val existing = itemsFor(topic.id).map { it.s.lowercase() }.toSet()
        val added = fresh.filter { ContentCheck.grammar(it) && it.s.lowercase() !in existing }
            .distinctBy { it.s.lowercase() }
        if (added.isNotEmpty()) {
            c.aiGrammar = c.aiGrammar + added
            writeFile(c.aiGrammarFile, c.aiGrammar)
        }
        return added.size
    }

    /** Turkish sentences to say in English for this grammar topic (written by the AI, kept offline). */
    fun buildItemsFor(topicId: String): List<BuildItem> = c.aiBuild.filter { it.topic == topicId }

    /** Asks the AI for new Turkish sentences to build on this topic. Returns how many were added. */
    suspend fun expandBuild(ai: AiClient, topic: GrammarTopic, count: Int = 12): Int {
        val c = pack
        val existing = buildItemsFor(topic.id).map { it.tr.lowercase() }.toSet()
        val added = ai.buildSentences(topic, count, existing.toList())
            .map { it.copy(topic = topic.id) }
            .filter { ContentCheck.build(it) && it.tr.lowercase() !in existing }
            .distinctBy { it.tr.lowercase() }
        if (added.isNotEmpty()) {
            c.aiBuild = c.aiBuild + added
            writeFile(c.aiBuildFile, c.aiBuild)
        }
        return added.size
    }

    /** A bundled content file of a language, or null when the language has none. */
    private fun <T> readAsset(code: String, name: String, serializer: KSerializer<T>): T? =
        runCatching {
            context.assets.open(Languages.asset(code, name)).bufferedReader().use { json.decodeFromString(serializer, it.readText()) }
        }.getOrNull()

    private fun <T> readFile(file: File, serializer: KSerializer<T>): T? =
        runCatching { if (file.exists()) json.decodeFromString(serializer, file.readText()) else null }.getOrNull()

    private suspend inline fun <reified T> writeFile(file: File, value: T) = withContext(Dispatchers.IO) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(json.encodeToString(value))
        tmp.renameTo(file)
    }
}
