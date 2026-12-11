package com.mocuscuk.yoldaingilizce.data

/**
 * Texts for the usage day counters, which replaced the daily streak. A day without
 * driving is a day without the app, so nothing is ever reset: "Toplam 8 gündür benimle
 * çalışıyorsun, bunun 4 günü İngilizce." No ordinal suffixes: voices read "8'inci" badly.
 */
object UsageDays {
    /** Spoken at the start of a drive; [today] counts even before the first answer. */
    fun spokenToday(p: Progress, lang: TargetLanguage, today: Long): String {
        val used = p.usedDayNumber(today)
        val inLanguage = p.languageDayNumber(today)
        return if (inLanguage >= used) "Toplam $used gündür benimle çalışıyorsun."
        else "Toplam $used gündür benimle çalışıyorsun, bunun $inLanguage günü ${lang.nameTr}."
    }

    /** Spoken at the end of a drive. */
    fun spokenSummary(p: Progress, lang: TargetLanguage, today: Long): String? = when {
        p.lastActiveDay == today -> spokenToday(p, lang, today)
        p.usedDays > 0 -> "Şimdiye kadar bu uygulamayı ${p.usedDays} gün kullandın, ${lang.nameTr} ${p.languageDays} gün çalıştın."
        else -> null
    }

    /** "Uygulamada 8 gün · İngilizce 4 gün", for the screens. */
    fun shown(p: Progress, lang: TargetLanguage): String = "Uygulamada ${p.usedDays} gün · ${lang.nameTr} ${p.languageDays} gün"
}
