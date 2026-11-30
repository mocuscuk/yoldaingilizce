package com.mocuscuk.yoldaingilizce.lesson

import com.mocuscuk.yoldaingilizce.data.ProgressStore
import com.mocuscuk.yoldaingilizce.data.TripSummary

/** End of the drive: what you did on this trip and your daily streak, read aloud. */
suspend fun LessonContext.tripSummary() {
    val t = trip.finish(spoken = true)
    if (!t.empty) store.markActiveToday()
    val p = store.value
    show("Yolculuk özeti", if (t.empty) "Bu yolculukta ders yok" else "${t.words} kelime · ${p.streakDays} günlük seri")
    tr("Yolculuk özeti.")
    if (t.empty) {
        tr("Bu yolculukta henüz ders yapmadık.")
    } else {
        tripLines(t).forEach { tr(it) }
        if (p.seenWords > 0) {
            tr(
                if (p.learnedWords > 0) "Toplamda ${p.seenWords} kelime çalıştın, ${p.learnedWords} tanesi artık kalıcı."
                else "Toplamda ${p.seenWords} kelime çalıştın."
            )
        }
    }
    streakLine(p.streakDays, p.lastActiveDay == ProgressStore.today())?.let { tr(it) }
    tr("İyi yolculuklar!")
}

/** The spoken lines for one trip, also used for "last time" at the start of a drive. */
fun tripLines(t: TripSummary): List<String> = buildList {
    if (t.words > 0) {
        add(if (t.known > 0) "Bu yolculukta ${t.words} kelime çalıştın, ${t.known} tanesini bildin." else "Bu yolculukta ${t.words} kelime çalıştın.")
        if (t.newWords > 0) add("${t.newWords} yeni kelimeyle tanıştın.")
    }
    if (t.grammar > 0) add("Gramerde ${t.grammar} sorudan ${t.grammarRight} tanesi doğru.")
    if (t.built > 0) add("Türkçeden İngilizceye ${t.built} cümle kurdun, ${t.builtRight} tanesi doğru.")
    if (t.listening > 0) add("Dinlemede ${t.listening} sorudan ${t.listeningRight} tanesi doğru.")
    if (t.chatTurns > 0) add("Sohbette ${t.chatTurns} kez İngilizce cevap verdin.")
    if (t.scenarios > 0) add(
        if (t.scenarios == 1) (if (t.scenariosReached == 1) "Bir senaryo oynadın ve hedefe ulaştın." else "Bir senaryo oynadın.")
        else "${t.scenarios} senaryo oynadın, ${t.scenariosReached} tanesinde hedefe ulaştın."
    )
    if (t.newErrors > 0) add("Hata defterine ${t.newErrors} yeni cümle yazdım, sonra tekrar soracağım.")
    if (t.errorReview > 0) add("Hata defterinden ${t.errorReview} soruda ${t.errorRight} doğru.")
    if (t.xp > 0) add("${t.xp} puan kazandın.")
}

private fun streakLine(days: Int, activeToday: Boolean): String? = when {
    days <= 0 -> null
    !activeToday -> "Serin $days gün. Bugün biraz dinlersen seri devam eder."
    days == 1 -> "Bugün yeni bir seri başladı. Yarın da dinlersen iki gün olacak."
    else -> "Serin $days gün oldu, harika! Yarın da dinlersen ${days + 1} gün olacak."
}
