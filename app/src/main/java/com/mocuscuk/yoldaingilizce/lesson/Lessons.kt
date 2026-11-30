package com.mocuscuk.yoldaingilizce.lesson

import com.mocuscuk.yoldaingilizce.data.wordTopic

/** The things you can start from the car or the phone. */
object Lessons {
    const val JOURNEY = "journey"
    const val PLACEMENT = "placement"
    const val VOCAB = "vocab"
    const val REVIEW = "review"
    const val GRAMMAR = "grammar"
    /** Plays the current grammar topic's explanation, then asks questions. */
    const val GRAMMAR_EXPLAIN = "grammar_explain"
    const val CHAT = "chat"
    /** Turkish to English: words, then short sentences on the grammar topic. */
    const val SPEAK = "speak"
    const val LISTENING = "listening"
    /** A role play that fits the level; "scenario:<id>" plays that one. */
    const val SCENARIO = "scenario"
    const val SCENARIO_PREFIX = "scenario:"
    /** Mistakes from the conversation, asked again. */
    const val ERRORS = "errors"
    const val SUMMARY = "summary"
    /** Last week's spoken progress report, again. */
    const val REPORT = "report"

    /** "topic:travel" sets the word theme and starts the journey. "topic:all" clears it. */
    const val TOPIC_PREFIX = "topic:"
    const val TOPIC_ALL = "all"

    suspend fun run(id: String, ctx: LessonContext) {
        try {
            when {
                id == SUMMARY -> ctx.tripSummary()
                id == REPORT -> ctx.weeklyReport(force = true)
                id.startsWith(TOPIC_PREFIX) -> {
                    ctx.pickTopic(id.removePrefix(TOPIC_PREFIX))
                    ctx.journey(greet = false)
                }
                id == PLACEMENT -> ctx.placementTest()
                id == VOCAB -> ctx.vocabRound(size = 25, newWords = 10)
                id == REVIEW -> ctx.reviewRound(size = 20)
                id == GRAMMAR -> ctx.grammarRound(questions = 15)
                id == GRAMMAR_EXPLAIN -> ctx.grammarRound(questions = 15, explain = true)
                id == SPEAK -> ctx.speakRound()
                id == LISTENING -> ctx.listeningRound(dialogues = 4)
                id == CHAT -> if (!ctx.chat()) ctx.journey(greet = false)
                id == SCENARIO -> if (!ctx.scenario()) ctx.journey(greet = false)
                id.startsWith(SCENARIO_PREFIX) ->
                    if (!ctx.scenario(id.removePrefix(SCENARIO_PREFIX))) ctx.journey(greet = false)
                id == ERRORS -> ctx.errorReview(max = 15)
                else -> ctx.journey()
            }
        } catch (e: EndTrip) {
            ctx.clearEnd()
            ctx.tripSummary()
        }
    }

    /** Maps a spoken search ("Hey Google, play grammar on Yolda İngilizce") to a lesson. */
    fun fromSearch(query: String?): String {
        val q = " " + query.orEmpty().lowercase(java.util.Locale.forLanguageTag("tr-TR")) + " "
        return when {
            listOf("dinleme", "dinle ", "listening", "diyalog", "dialogue").any { it in q } -> LISTENING
            listOf("seyahat", "travel", "tatil").any { it in q } -> TOPIC_PREFIX + "travel"
            listOf("iş ingilizce", "business", "ofis", " iş ").any { it in q } -> TOPIC_PREFIX + "business"
            listOf("günlük", "daily").any { it in q } -> TOPIC_PREFIX + "daily"
            listOf("karışık", "mixed").any { it in q } -> TOPIC_PREFIX + TOPIC_ALL
            listOf("türkçeden", "cümle kur", "speak", "say it").any { it in q } -> SPEAK
            listOf("hata", "defter", "mistake").any { it in q } -> ERRORS
            listOf("senaryo", "rol ", "role play", "roleplay", "scenario", "otel", "restoran").any { it in q } -> SCENARIO
            listOf("sohbet", "konuş", "chat", "conversation", "talk").any { it in q } -> CHAT
            listOf("rapor", "report", "gelişim", "progress").any { it in q } -> REPORT
            listOf("özet", "summary", "bitir").any { it in q } -> SUMMARY
            listOf("seviye", "test", "level", "placement").any { it in q } -> PLACEMENT
            listOf("tekrar", "review", "öğrendi", "learned").any { it in q } -> REVIEW
            listOf("kelime", "word", "vocab").any { it in q } -> VOCAB
            listOf("anlatım", "anlat", "explain").any { it in q } -> GRAMMAR_EXPLAIN
            listOf("gramer", "grammar", "dilbilgisi").any { it in q } -> GRAMMAR
            else -> JOURNEY
        }
    }
}

/** Sets the word theme and says it. */
suspend fun LessonContext.pickTopic(id: String) {
    val topic = wordTopic(id)
    store.update { it.copy(wordTopic = topic?.id.orEmpty()) }
    if (topic == null) {
        show("Konu", "Karışık")
        tr("Konu seçimi kaldırıldı. Kelimeler karışık gelecek.")
    } else {
        show("Konu", topic.tr)
        tr("Konu: ${topic.tr}. Yeni kelimeler bu konudan gelecek.")
    }
}
