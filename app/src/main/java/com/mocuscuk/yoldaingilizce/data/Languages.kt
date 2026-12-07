package com.mocuscuk.yoldaingilizce.data

import java.io.File
import java.util.Locale

/** A language the app teaches. Instructions and explanations are always Turkish. */
data class TargetLanguage(
    val code: String,
    /** Turkish name, as spoken: "İngilizce" ("İngilizce konuş"). */
    val nameTr: String,
    /** "İngilizcesini" ("kelimenin İngilizcesini söyle"). */
    val acc: String,
    /** "İngilizcesi" ("İngilizcesi ne?"). */
    val poss: String,
    /** "İngilizceye" ("Türkçeden İngilizceye"). */
    val dat: String,
    /** Voice and speech recognition locale. */
    val locale: Locale,
    val flag: String,
    /** Spoken words that end the conversation and role play modes, besides "bitir" and "stop". */
    val endWords: List<String> = emptyList(),
    /** Articles and the like that may come before a word ("the time", "il tempo"); ignored when checking a spoken word. */
    val wordPrefix: Regex = Regex("^$"),
) {
    /** "İngilizcenin" ("İngilizcenin 4. günü"). Every name ends in -ca or -ce. */
    val gen: String get() = nameTr + if (nameTr.endsWith("e")) "nin" else "nın"
}

object Languages {
    val EN = TargetLanguage(
        "en", "İngilizce", "İngilizcesini", "İngilizcesi", "İngilizceye", Locale.US, "🇬🇧",
        endWords = listOf("finish", "goodbye", "bye bye", "end the conversation", "that's all"),
        wordPrefix = Regex("^(to|a|an|the) "),
    )

    val IT = TargetLanguage(
        "it", "İtalyanca", "İtalyancasını", "İtalyancası", "İtalyancaya", Locale.ITALY, "🇮🇹",
        endWords = listOf("basta", "arrivederci", "ciao ciao", "ho finito", "è tutto", "abbiamo finito"),
        wordPrefix = Regex("^(il|lo|la|i|gli|le|un|uno|una) |^(l|un|dell|nell|all)'"),
    )

    /**
     * Greek. Words are compared in [plain] form (no accents, final ς as σ), so the articles
     * here are written that way too.
     */
    val EL = TargetLanguage(
        "el", "Yunanca", "Yunancasını", "Yunancası", "Yunancaya", Locale.forLanguageTag("el-GR"), "🇬🇷",
        endWords = listOf("τέλος", "αντίο", "φτάνει", "τελείωσα", "τελειώσαμε", "αυτά ήταν"),
        wordPrefix = Regex("^(ο|η|το|οι|τα|τον|την|ενασ|μια|ενα) "),
    )

    /** Spanish as spoken in Spain. Words are compared in [plain] form, so "adiós" also matches "adios". */
    val ES = TargetLanguage(
        "es", "İspanyolca", "İspanyolcasını", "İspanyolcası", "İspanyolcaya", Locale.forLanguageTag("es-ES"), "🇪🇸",
        endWords = listOf("basta", "adiós", "hasta luego", "he terminado", "eso es todo", "hemos terminado"),
        wordPrefix = Regex("^(el|la|los|las|un|una|unos|unas) "),
    )

    /**
     * German as spoken in Germany. Words are compared in [plain] form, so "tschüss" also
     * matches "tschuss" and "ß" counts as "ss".
     */
    val DE = TargetLanguage(
        "de", "Almanca", "Almancasını", "Almancası", "Almancaya", Locale.GERMANY, "🇩🇪",
        endWords = listOf("tschüss", "auf wiedersehen", "ich bin fertig", "das ist alles", "wir sind fertig"),
        wordPrefix = Regex("^(der|die|das|den|dem|des|ein|eine|einen|einem|einer|eines) "),
    )

    /** Languages with content in the app. New ones are added here with their content folder. */
    val ALL = listOf(EN, IT, EL, ES, DE)

    /**
     * The language a spoken request names ("İtalyanca çal", "italian"), or null.
     * Only languages with content are matched.
     */
    fun fromSpoken(query: String): TargetLanguage? {
        val q = withoutAppName(query)
        val names = mapOf(
            EN.code to listOf("ingilizce", "english"),
            IT.code to listOf("italyanca", "italyan", "italian", "italiano"),
            EL.code to listOf("yunanca", "yunan", "greek", "ελληνικά", "ελληνικα"),
            ES.code to listOf("ispanyolca", "ispanyol", "spanish", "español", "espanol"),
            DE.code to listOf("almanca", "alman", "german", "deutsch"),
        )
        return ALL.firstOrNull { lang -> names[lang.code].orEmpty().any { it in q } }
    }

    /**
     * The request in lower case, without the app's name. The old name "Yolda İngilizce" names
     * English but does not ask for it, and "öğren" in the new name is not a lesson.
     */
    fun withoutAppName(query: String): String {
        var q = query.lowercase(Locale.forLanguageTag("tr-TR"))
        for (name in APP_NAMES) q = q.replace(name, " ")
        return q
    }

    private val APP_NAMES = listOf("yolda öğren", "yolda ögren", "yolda ogren", "yolda ingilizce")

    fun byCode(code: String): TargetLanguage = ALL.firstOrNull { it.code == code } ?: EN

    /** Turkish name of a language code, for the reports. */
    fun nameOf(code: String): String = ALL.firstOrNull { it.code == code }?.nameTr ?: code

    /** The language being learned right now. Set by [com.mocuscuk.yoldaingilizce.App]. */
    @Volatile var current: TargetLanguage = EN

    /**
     * Where a language keeps its own files. English stays at the top level, where its files
     * always were, so nothing of the existing progress has to move.
     */
    fun folder(dir: File, code: String): File = if (code == EN.code) dir else File(dir, "lang/$code")

    /** Path of a bundled content file of a language inside assets. */
    fun asset(code: String, name: String): String = if (code == EN.code) name else "$code/$name"
}

/** The language being learned right now, for spoken and shown texts ("${learning.nameTr} söyle"). */
val learning: TargetLanguage get() = Languages.current
