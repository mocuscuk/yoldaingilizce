package com.mocuscuk.yoldaingilizce.data

import java.text.Normalizer

private val marks = Regex("\\p{M}+")
private val notLetters = Regex("[^\\p{L}\\p{N}' ]")
private val spaces = Regex("\\s+")

/**
 * A sentence in the learned language reduced for comparing what was said with what was
 * expected: lower case, no punctuation, and accents dropped ("perché" and "perche", "città"
 * and "citta" are the same), since speech recognition is not always sure about them.
 * Apostrophes stay, so "l'amico" keeps its shape. Greek loses its accents too, and the final
 * ς counts as σ ("πότε" and "ποτε", "ΤΕΛΟΣ" and "τέλος"). German umlauts lose their dots and
 * ß counts as ss ("für" and "fur", "Straße" and "Strasse"). English text comes out as before.
 */
fun plain(s: String): String {
    val lower = s.lowercase().replace("’", "'").replace("`", "'").replace('ς', 'σ').replace("ß", "ss")
    val bare = marks.replace(Normalizer.normalize(lower, Normalizer.Form.NFD), "")
    return notLetters.replace(bare, " ").replace(spaces, " ").trim()
}
