package com.mocuscuk.yoldaingilizce.lesson

import com.mocuscuk.yoldaingilizce.data.Reports
import com.mocuscuk.yoldaingilizce.data.Skill
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * The spoken weekly report, about a minute: how much you studied last week, what improved,
 * the weakest skill and this week's focus, which the journey then plays more often.
 * Given once a week, on the first journey of the week (Monday, or the first drive after it).
 * [force] plays it again on request (the "Haftalık rapor" item). The next button skips it.
 */
suspend fun LessonContext.weeklyReport(force: Boolean = false) {
    val today = LocalDate.now()
    val thisWeek = Reports.weekStart(today).toEpochDay()
    if (!force && reports.value.spokenWeek >= thisWeek) return
    runCatching { withContext(Dispatchers.IO) { reports.refresh(events, memory.value.trips, today) } }
    val state = reports.value
    val last = state.week(thisWeek - 7)
    val studiedBefore = state.weeks.any { it.week < thisWeek && it.answers > 0 }
    if (last == null || last.answers == 0) {
        // Nothing to report on the very first weeks; a missed week is said only when there was study before.
        reports.update { it.copy(spokenWeek = thisWeek) }
        if (force) {
            show("Haftalık rapor", "Geçen hafta çalışma yok")
            tr(if (studiedBefore) "Geçen hafta hiç çalışmadık. Bu hafta kısa yolculuklarla yeniden başlayalım." else "Haftalık rapor için henüz yeterli çalışma yok. Gelecek pazartesi ilk raporunu söyleyeceğim.")
        } else if (studiedBefore) {
            tr("Geçen hafta hiç çalışmadık. Bu hafta kısa yolculuklarla yeniden başlayalım.")
        }
        return
    }
    val available = journeyBlocks().filter { it.available(this) }.map { it.skill }.toSet()
    val report = Reports.weeklyReport(last, state.week(thisWeek - 14), available)
    // Saved before speaking: if the drive ends halfway, the report is not repeated every trip.
    reports.update {
        it.copy(spokenWeek = thisWeek, focus = report.focus?.name.orEmpty(), focusWeek = if (report.focus != null) thisWeek else -1)
    }
    show("Haftalık rapor", report.focus?.let { "Bu haftanın odağı: ${Reports.title(it).lowercase()}" } ?: "Geçen hafta")
    clearInput()
    for ((i, line) in report.lines.withIndex()) {
        tr(line, interruptible = true)
        if (hasPendingInput) {
            // Next skips the rest of the report.
            clearInput()
            report.focus?.let { tr("Raporu geçiyorum. Bu haftanın odağı ${Reports.name(it)}.") }
            break
        }
        if (i == 0) gap(300)
    }
    gap(600)
}

/** This week's focus skill from the weekly report, or null. */
fun LessonContext.weeklyFocus(): Skill? = reports.focus()
