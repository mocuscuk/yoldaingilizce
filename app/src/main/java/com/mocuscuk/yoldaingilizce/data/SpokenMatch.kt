package com.mocuscuk.yoldaingilizce.data

/**
 * Forgiving comparison of what speech recognition wrote with what the learner was asked
 * to say. Recognition often writes a word that sounds the same ("no" for "know", "4" for
 * "four", "I'm" for "I am"), or one letter off when the accent is Turkish ("plane" for
 * "plan"). Those count as right: the learner said the word.
 */
object SpokenMatch {
    private val enNumbers = mapOf(
        "0" to "zero", "1" to "one", "2" to "two", "3" to "three", "4" to "four", "5" to "five",
        "6" to "six", "7" to "seven", "8" to "eight", "9" to "nine", "10" to "ten",
        "11" to "eleven", "12" to "twelve", "13" to "thirteen", "14" to "fourteen", "15" to "fifteen",
        "16" to "sixteen", "17" to "seventeen", "18" to "eighteen", "19" to "nineteen", "20" to "twenty",
        "30" to "thirty", "40" to "forty", "50" to "fifty", "60" to "sixty", "70" to "seventy",
        "80" to "eighty", "90" to "ninety", "100" to "hundred", "1000" to "thousand",
        "1st" to "first", "2nd" to "second", "3rd" to "third",
    )

    /** English words that sound the same; recognition picks one of them at random. */
    private val enHomophones: List<List<String>> = listOf(
        listOf("know", "no"), listOf("new", "knew"), listOf("see", "sea", "c"), listOf("meet", "meat"),
        listOf("wait", "weight"), listOf("way", "weigh"), listOf("right", "write", "rite"),
        listOf("two", "to", "too"), listOf("four", "for", "fore"), listOf("one", "won"),
        listOf("eight", "ate"), listOf("hour", "our"), listOf("buy", "by", "bye"), listOf("eye", "i", "aye"),
        listOf("hear", "here"), listOf("week", "weak"), listOf("son", "sun"), listOf("road", "rode", "rowed"),
        listOf("pair", "pear", "pare"), listOf("peace", "piece"), listOf("mail", "male"), listOf("sale", "sail"),
        listOf("there", "their", "they're"), listOf("whole", "hole"), listOf("flour", "flower"),
        listOf("plane", "plain"), listOf("blue", "blew"), listOf("break", "brake"), listOf("steal", "steel"),
        listOf("sell", "cell"), listOf("fair", "fare"), listOf("tail", "tale"), listOf("night", "knight", "nite"),
        listOf("not", "knot"), listOf("so", "sew", "sow"), listOf("would", "wood"), listOf("wear", "where"),
        listOf("weather", "whether"), listOf("which", "witch"), listOf("allowed", "aloud"), listOf("bear", "bare"),
        listOf("dear", "deer"), listOf("die", "dye"), listOf("flu", "flew"), listOf("hi", "high"),
        listOf("made", "maid"), listOf("red", "read"), listOf("rain", "reign", "rein"), listOf("sent", "cent", "scent"),
        listOf("some", "sum"), listOf("stair", "stare"),
        listOf("be", "bee", "b"), listOf("you", "u", "ewe"), listOf("are", "r"), listOf("why", "y"),
        listOf("okay", "ok"), listOf("check", "cheque"), listOf("color", "colour"), listOf("center", "centre"),
        listOf("theater", "theatre"), listOf("favorite", "favourite"), listOf("tire", "tyre"),
    )
    private val enSoundsLike: Map<String, String> =
        enHomophones.flatMap { g -> g.map { it to g.first() } }.toMap()

    /** Applied in order; specific forms come before the general "n't". */
    private val enContractions: List<Pair<Regex, String>> = listOf(
        Regex("\\bcan't\\b") to "cannot",
        Regex("\\bcan not\\b") to "cannot",
        Regex("\\bwon't\\b") to "will not",
        Regex("\\bshan't\\b") to "shall not",
        Regex("n't\\b") to " not",
        Regex("'re\\b") to " are",
        Regex("'m\\b") to " am",
        Regex("'ll\\b") to " will",
        Regex("'ve\\b") to " have",
        Regex("\\b(it|that|he|she|what|there|here|where|who|how)'s\\b") to "$1 is",
        Regex("\\blet's\\b") to "let us",
        Regex("\\bgonna\\b") to "going to",
        Regex("\\bwanna\\b") to "want to",
        Regex("\\bokay\\b") to "ok",
    )

    /**
     * [plain] text, and for English also contractions opened ("I'm" as "i am") and
     * numbers written as words ("5" as "five"), so that both ways of writing compare equal.
     */
    fun words(s: String, code: String): String {
        var t = plain(s)
        if (code != "en") return t
        for ((re, to) in enContractions) t = re.replace(t, to)
        return t.split(" ").filter { it.isNotEmpty() }.joinToString(" ") { enNumbers[it] ?: it }
    }

    /** A word reduced to how it sounds: homophones share one form, silent letters and double letters go. */
    fun soundKey(word: String, code: String): String {
        var w = word
        if (code == "en") {
            enSoundsLike[w]?.let { return it }
            w = w.replace(Regex("^wr"), "r").replace(Regex("^kn"), "n").replace(Regex("^wh"), "w")
                .replace("ph", "f").replace("ck", "k")
        }
        return w.replace(Regex("(.)\\1+"), "$1")
    }

    /**
     * True when the heard word is the target word, sounds the same, or is a small slip:
     * one letter off in words of four letters or more (a four-letter word must keep its
     * first sound, so "food" is not "good"), two letters off in words of eight or more.
     */
    fun sameWord(heard: String, target: String, code: String): Boolean {
        if (heard == target) return true
        val h = soundKey(heard, code)
        val t = soundKey(target, code)
        if (h == t) return true
        val allowed = when {
            target.length >= 8 -> 2
            target.length >= 5 -> 1
            target.length == 4 && h.firstOrNull() == t.firstOrNull() -> 1
            else -> 0
        }
        return allowed > 0 && editDistance(heard, target, allowed) <= allowed
    }

    /**
     * True when [heard] says [target]. Both are already in [words] form. The target may
     * come inside a short phrase ("the time", "it is time"), but not in a long sentence;
     * written together or apart counts the same ("ice cream", "icecream").
     */
    fun saysWord(heard: String, target: String, code: String): Boolean {
        val h = heard.split(" ").filter { it.isNotEmpty() }
        val t = target.split(" ").filter { it.isNotEmpty() }
        if (h.isEmpty() || t.isEmpty() || h.size > t.size + 2) return false
        if (h.joinToString("") == t.joinToString("")) return true
        for (start in 0..h.size - t.size) {
            if (t.indices.all { sameWord(h[start + it], t[it], code) }) return true
        }
        val tj = t.joinToString(" ")
        return tj.length >= 5 && editDistance(h.joinToString(" "), tj, 1) <= 1
    }

    /** Levenshtein distance, or [limit] + 1 as soon as it is clear it is larger. */
    fun editDistance(a: String, b: String, limit: Int): Int {
        if (kotlin.math.abs(a.length - b.length) > limit) return limit + 1
        val prev = IntArray(b.length + 1) { it }
        val cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            cur.copyInto(prev)
        }
        return prev[b.length]
    }
}
