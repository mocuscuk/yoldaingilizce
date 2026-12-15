package com.mocuscuk.yoldaingilizce.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.mocuscuk.yoldaingilizce.data.Languages
import com.mocuscuk.yoldaingilizce.data.Scenarios
import com.mocuscuk.yoldaingilizce.data.WORD_TOPICS
import com.mocuscuk.yoldaingilizce.data.learning
import com.mocuscuk.yoldaingilizce.lesson.Lessons

/** The browse tree Android Auto shows: the lessons, plus a folder of word themes. */
object Catalog {
    const val ROOT = "root"
    const val TOPICS = "topics"
    const val SCENARIOS = "scenarios"
    const val LANGUAGES = "languages"
    private const val PACKAGE = "com.mocuscuk.yoldaingilizce"
    private const val LANG_DIR = "langdir:"
    private const val CONTENT_STYLE_BROWSABLE_HINT = "android.media.browse.CONTENT_STYLE_BROWSABLE_HINT"
    private const val CONTENT_STYLE_CATEGORY_GRID_ITEM = 4

    private val entries get() = listOf(
        Triple(Lessons.JOURNEY, "Yolculuk modu", "Kelime ve gramer, sırayla"),
        Triple(Lessons.LISTENING, "Dinleme", "Kısa konuşmalar, ardından doğru/yanlış soruları"),
        Triple(Lessons.SCENARIO, "Senaryolu sohbet", "Otel, restoran, toplantı: hedefe ulaş"),
        Triple(Lessons.CHAT, "Serbest sohbet", "Yapay zekayla ${learning.nameTr} konuş"),
        Triple(Lessons.SPEAK, "Türkçeden ${learning.dat}", "Türkçesini duy, ${learning.acc} söyle"),
        Triple(Lessons.ERRORS, "Hata defterim", "Sohbetteki hatalarını tekrar et"),
        Triple(Lessons.VOCAB, "Kelime turu", "En yaygın kelimeler, aralıklı tekrar"),
        Triple(Lessons.REVIEW, "Öğrenilen kelimeleri tekrar et", "Sadece çalıştığın kelimeler, yeni kelime yok"),
        Triple(Lessons.GRAMMAR, "Gramer merdiveni", "Kolaydan zora, 100 konu"),
        Triple(Lessons.GRAMMAR_EXPLAIN, "Gramer konu anlatımı", "Şu anki konuyu dinle, sonra soru çöz"),
        Triple(Lessons.PLACEMENT, "Seviye tespiti", "40 doğru/yanlış soru, yarıda kalırsa devam eder"),
        Triple(Lessons.SUMMARY, "Yolculuk özeti", "Bugün ne öğrendin, kaçıncı günün"),
        Triple(Lessons.REPORT, "Haftalık rapor", "Geçen hafta ne ilerledi, bu hafta neye odaklanıyoruz"),
    )

    val root: MediaItem = folder(ROOT, "Yolda Öğren", "")
    val topicsFolder: MediaItem = folder(TOPICS, "Kelime konusu", "İş, seyahat, günlük konuşma", "ic_tab_topics")
    val scenariosFolder: MediaItem = folder(SCENARIOS, "Senaryolar", "Bir senaryo seç", "ic_tab_scenarios")
    /**
     * Android Auto lays big tiles out four to a row on a car screen and a second row falls
     * below the edge, so this folder asks for its "category" grid: small icon tiles, which
     * fit all five languages. Those must be folders with tintable icons, so each language
     * is a folder (white "EN", "IT"... badge) holding the one item that switches to it.
     */
    val languagesFolder: MediaItem = folder(
        LANGUAGES, "Dil seç", Languages.ALL.joinToString(", ") { it.nameTr }, "ic_tab_languages",
        childStyle = CONTENT_STYLE_CATEGORY_GRID_ITEM,
    )

    /** One small tile per language, shown in the car's language tab. */
    val languageFolders: List<MediaItem> = Languages.ALL.map {
        folder(LANG_DIR + it.code, "${it.flag} ${it.nameTr}", "", "ic_lang_${it.code}")
    }

    /** Picking one switches the language being learned and starts the journey. */
    val languages: List<MediaItem> = Languages.ALL.map {
        playable(Lessons.LANG_PREFIX + it.code, "${it.flag} ${it.dat} geç ve başla", "Yolculuk modu")
    }

    /** Every role play, easiest first. */
    val scenarios: List<MediaItem> = Scenarios.ALL.map {
        playable(Lessons.SCENARIO_PREFIX + it.id, it.title, "${it.lv} · Hedef: ${it.goalTr}")
    }

    /** Playable lessons, for the phone screen. */
    val lessons: List<MediaItem> get() = perLanguage().first

    /** Picking one sets the word theme and starts the journey. */
    val topics: List<MediaItem> get() = perLanguage().second

    /** What the car shows at the top level. The language folder only once there is a choice. */
    val children: List<MediaItem> get() =
        lessons + scenariosFolder + topicsFolder + if (Languages.ALL.size > 1) listOf(languagesFolder) else emptyList()

    /** Lessons and themes name the language being learned, so they are built again when it changes. */
    @Volatile private var built: Triple<String, List<MediaItem>, List<MediaItem>>? = null

    private fun perLanguage(): Pair<List<MediaItem>, List<MediaItem>> {
        val code = Languages.current.code
        built?.takeIf { it.first == code }?.let { return it.second to it.third }
        val lessons = entries.map { (id, title, subtitle) -> playable(id, title, subtitle) }
        val topics = WORD_TOPICS.map { playable(Lessons.TOPIC_PREFIX + it.id, it.tr, "Yolculuk modu, bu konudan kelimeler") } +
            playable(Lessons.TOPIC_PREFIX + Lessons.TOPIC_ALL, "Karışık", "Konu seçimini kaldır")
        built = Triple(code, lessons, topics)
        return lessons to topics
    }

    fun childrenOf(parentId: String): List<MediaItem> = when (parentId) {
        ROOT -> children
        TOPICS -> topics
        SCENARIOS -> scenarios
        LANGUAGES -> languageFolders
        else -> if (parentId.startsWith(LANG_DIR)) languages.filter { it.mediaId == Lessons.LANG_PREFIX + parentId.removePrefix(LANG_DIR) }
        else emptyList()
    }

    fun find(id: String): MediaItem? = when (id) {
        ROOT -> root
        TOPICS -> topicsFolder
        SCENARIOS -> scenariosFolder
        LANGUAGES -> languagesFolder
        else -> languageFolders.firstOrNull { it.mediaId == id } ?: (lessons + topics + scenarios + languages).firstOrNull { it.mediaId == id } ?: languageLesson(id)
    }

    /** "lang:it:grammar", from a spoken request: the lesson, played after switching to that language. */
    private fun languageLesson(id: String): MediaItem? {
        val (code, lesson) = Lessons.splitLanguage(id)
        val language = Languages.ALL.firstOrNull { it.code == code } ?: return null
        val base = (lessons + topics + scenarios).firstOrNull { it.mediaId == lesson } ?: return null
        return playable(id, base.mediaMetadata.title.toString(), "${language.flag} ${language.nameTr}")
    }

    fun item(id: String): MediaItem = find(id)?.takeIf { it.mediaMetadata.isPlayable == true } ?: lessons.first()

    /**
     * Android Auto shows these folders as tabs at the top of the screen and tints their icon
     * to its theme, so a coloured picture turns into a plain white square. Folders with a
     * [tabIcon] get a white vector drawable instead, by resource URI.
     */
    private fun folder(
        id: String,
        title: String,
        subtitle: String,
        tabIcon: String? = null,
        childStyle: Int? = null,
    ): MediaItem =
        MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(subtitle)
                    .apply {
                        if (tabIcon != null) setArtworkUri(Uri.parse("android.resource://$PACKAGE/drawable/$tabIcon"))
                        else setArtworkData(ModeStyles.artwork(id), MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                    }
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                    .apply {
                        // Overrides the root's hint for this folder's browsable children only.
                        if (childStyle != null) setExtras(Bundle().apply { putInt(CONTENT_STYLE_BROWSABLE_HINT, childStyle) })
                    }
                    .build()
            )
            .build()

    private fun playable(id: String, title: String, subtitle: String): MediaItem =
        MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(subtitle)
                    .setArtworkData(ModeStyles.artwork(id), MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE)
                    .build()
            )
            .build()
}
