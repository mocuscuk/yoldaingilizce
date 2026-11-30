package com.mocuscuk.yoldaingilizce.data

/**
 * Last checks in the app before AI words and sentences are saved. The server already has
 * a second pass judge every item; these catch what is plainly broken, so the app keeps
 * control of what goes into the learning pool.
 */
object ContentCheck {
    private val badChars = Regex("[\\[\\]{}<>*#_|\\\\/@]")

    private fun words(s: String): Int = s.split(Regex("\\s+")).count { it.isNotBlank() }

    private fun clean(s: String, maxLen: Int): Boolean = s.isNotBlank() && s.length <= maxLen && !badChars.containsMatchIn(s)

    /** A word with a Turkish meaning and a short example sentence. */
    fun word(w: Word): Boolean =
        clean(w.w, 60) && w.tr.isNotBlank() && w.tr.length <= 80 && clean(w.ex, 200) &&
            words(w.w) <= 5 && words(w.ex) in 3..16 &&
            !ErrorBook.same(w.w, w.ex)

    /**
     * A true/false grammar sentence. A wrong sentence needs a fix that differs from it and a
     * reason; a right one must not carry a different "fix".
     */
    fun grammar(g: GrammarItem): Boolean {
        if (!clean(g.s, 200) || words(g.s) !in 3..18) return false
        return if (g.ok) {
            g.fix.isBlank() || ErrorBook.same(g.fix, g.s)
        } else {
            clean(g.fix, 200) && g.why.isNotBlank() && !ErrorBook.same(g.fix, g.s)
        }
    }

    /** A Turkish sentence to say in English, with one good English answer. */
    fun build(b: BuildItem): Boolean =
        clean(b.tr, 200) && clean(b.en, 200) && words(b.tr) in 2..14 && words(b.en) in 3..20 &&
            !ErrorBook.same(b.tr, b.en)
}
