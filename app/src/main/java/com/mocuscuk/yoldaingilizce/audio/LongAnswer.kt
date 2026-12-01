package com.mocuscuk.yoldaingilizce.audio

/**
 * Builds one spoken answer from the pieces the recognizer hands back when the
 * speaker pauses in the middle. Plain logic, so it can be unit tested.
 */
object LongAnswer {
    /** Silence lengths offered in the settings, in milliseconds. */
    val PAUSE_CHOICES = listOf(1_500, 2_500, 4_000)

    /** An answer never grows longer than this, whatever the pauses. */
    const val MAX_ANSWER_MS = 60_000L

    /** The "I'm done" word: said at the end, it finishes the answer at once and is dropped. */
    private val doneWord = Regex(
        """(?:^|[\s,.;!?])(?:tamam(?:d[ıi]r)?|ta\s?mam|tamaam)[\s,.;!?]*$""",
        RegexOption.IGNORE_CASE,
    )

    /** True when the piece ends with "tamam". */
    fun endsWithDone(text: String): Boolean = doneWord.containsMatchIn(text.trim())

    /** The piece without a closing "tamam". */
    fun stripDone(text: String): String = doneWord.replace(text.trim(), "").trim().trimEnd(',', ';')

    /**
     * A short piece that already means something on its own ("bitir", "tekrar", "stop"):
     * the answer is not continued after it, so commands stay quick.
     */
    fun isQuickCommand(texts: List<String>): Boolean {
        val best = texts.firstOrNull()?.trim().orEmpty()
        if (best.isEmpty() || best.split(Regex("\\s+")).size > 2) return false
        if (VoiceCommands.isEndOfChat(best)) return true
        return when (VoiceCommands.parse(listOf(best))) {
            VoiceCommands.Command.END, VoiceCommands.Command.REPEAT -> true
            else -> false
        }
    }

    /**
     * Joins the pieces into candidate answers, best first. Each piece is the
     * recognizer's candidate list for one stretch of speech. The best guess joins
     * the best of every piece; the others swap in the alternatives of one piece.
     * A closing "tamam" is dropped. Empty pieces are skipped.
     */
    fun join(pieces: List<List<String>>, max: Int = 5): List<String> {
        val clean = pieces
            .map { alts -> alts.map { stripDone(it) }.filter { it.isNotBlank() }.distinct() }
            .filter { it.isNotEmpty() }
        if (clean.isEmpty()) return emptyList()
        val best = clean.map { it.first() }
        val out = LinkedHashSet<String>()
        out += glue(best)
        // Alternatives of the last piece first: that is where the answer usually ends.
        for (i in clean.indices.reversed()) {
            for (alt in clean[i].drop(1)) {
                if (out.size >= max) break
                out += glue(best.toMutableList().also { it[i] = alt })
            }
        }
        return out.toList().take(max)
    }

    /** Pieces are joined as they are; answer checks ignore case and punctuation. */
    private fun glue(parts: List<String>): String = parts.joinToString(" ")
}
