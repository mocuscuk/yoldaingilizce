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
)

object Languages {
    val EN = TargetLanguage("en", "İngilizce", "İngilizcesini", "İngilizcesi", "İngilizceye", Locale.US, "🇬🇧")

    /** Languages with content in the app. New ones are added here with their content folder. */
    val ALL = listOf(EN)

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
