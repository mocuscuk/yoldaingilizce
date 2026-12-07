package com.mocuscuk.yoldaingilizce.data

/**
 * Texts for the usage day counters, which replaced the daily streak. A day without
 * driving is a day without the app, so nothing is ever reset: "Bu uygulamayı kullandığın
 * 8. gün, İngilizcenin 4. günü."
 */
object UsageDays {
    /** Spoken at the start of a drive; [today] counts even before the first answer. */
    fun spokenToday(p: Progress, lang: TargetLanguage, today: Long): String =
        "Bugün bu uygulamayı kullandığın ${ordinal(p.usedDayNumber(today))} gün, " +
            "${lang.gen} ${ordinal(p.languageDayNumber(today))} günü."

    /** Spoken at the end of a drive. */
    fun spokenSummary(p: Progress, lang: TargetLanguage, today: Long): String? = when {
        p.lastActiveDay == today -> spokenToday(p, lang, today)
        p.usedDays > 0 -> "Şimdiye kadar bu uygulamayı ${p.usedDays} gün kullandın, ${lang.nameTr} ${p.languageDays} gün çalıştın."
        else -> null
    }

    /** "Uygulamada 8 gün · İngilizce 4 gün", for the screens. */
    fun shown(p: Progress, lang: TargetLanguage): String = "Uygulamada ${p.usedDays} gün · ${lang.nameTr} ${p.languageDays} gün"

    /**
     * A Turkish ordinal written the way voices read it: 1'inci, 2'nci, 3'üncü, 6'ncı, 9'uncu,
     * 40'ıncı, 100'üncü. The suffix follows the last spoken word of the number.
     */
    fun ordinal(n: Int): String {
        val suffix = when {
            n % 10 != 0 -> ONES[n % 10]
            n % 100 != 0 -> TENS[(n / 10) % 10]
            n % 1000 != 0 -> "üncü"
            else -> "inci"
        }
        return "$n'$suffix"
    }

    private val ONES = listOf("", "inci", "nci", "üncü", "üncü", "inci", "ncı", "nci", "inci", "uncu")
    private val TENS = listOf("", "uncu", "nci", "uncu", "ıncı", "nci", "ıncı", "inci", "inci", "ıncı")
}
