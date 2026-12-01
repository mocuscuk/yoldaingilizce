package com.mocuscuk.yoldaingilizce.lesson

import com.mocuscuk.yoldaingilizce.data.Progress
import com.mocuscuk.yoldaingilizce.data.ProgressStore
import com.mocuscuk.yoldaingilizce.data.Skill
import com.mocuscuk.yoldaingilizce.data.SkillScores
import com.mocuscuk.yoldaingilizce.data.TripSummary
import com.mocuscuk.yoldaingilizce.data.learning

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
        timeLine(t)?.let { tr(it) }
        weakLine(p)?.let { tr(it) }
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
    if (t.built > 0) add("Türkçeden ${learning.dat} ${t.built} cümle kurdun, ${t.builtRight} tanesi doğru.")
    if (t.listening > 0) add("Dinlemede ${t.listening} sorudan ${t.listeningRight} tanesi doğru.")
    if (t.chatTurns > 0) add("Sohbette ${t.chatTurns} kez ${learning.nameTr} cevap verdin.")
    if (t.scenarios > 0) add(
        if (t.scenarios == 1) (if (t.scenariosReached == 1) "Bir senaryo oynadın ve hedefe ulaştın." else "Bir senaryo oynadın.")
        else "${t.scenarios} senaryo oynadın, ${t.scenariosReached} tanesinde hedefe ulaştın."
    )
    if (t.newErrors > 0) add("Hata defterine ${t.newErrors} yeni cümle yazdım, sonra tekrar soracağım.")
    if (t.errorReview > 0) add("Hata defterinden ${t.errorReview} soruda ${t.errorRight} doğru.")
    if (t.xp > 0) add("${t.xp} puan kazandın.")
}

/** "Zamanın en çok kelimeye gitti: kelime 4 dakika, gramer 2 dakika, dinleme bir dakikadan az." */
fun timeLine(t: TripSummary): String? {
    val parts = t.seconds.filter { it.value >= 20 }.entries.sortedByDescending { it.value }
    if (parts.isEmpty()) return null
    val list = parts.joinToString(", ") { (kind, s) ->
        "${skillName(kind)} " + if (s < 60) "bir dakikadan az" else "${(s + 30) / 60} dakika"
    }
    return if (parts.size == 1) "Bu yolculukta zamanın $list." else "Zaman dağılımı: $list."
}

/** Names the weakest skill, which the journey gives more room. */
private fun weakLine(p: Progress): String? {
    val scores = Skill.entries.mapNotNull { s -> SkillScores.score(p.skillRecent, s)?.let { s to it } }
    if (scores.size < 2) return null
    val (weak, score) = scores.minBy { it.second }
    if (score >= 0.8) return null
    return "Şu an en çok zorlandığın alan ${skillName(weak.name)}. Yolculukta ona daha sık yer veriyorum."
}

private fun streakLine(days: Int, activeToday: Boolean): String? = when {
    days <= 0 -> null
    !activeToday -> "Serin $days gün. Bugün biraz dinlersen seri devam eder."
    days == 1 -> "Bugün yeni bir seri başladı. Yarın da dinlersen iki gün olacak."
    else -> "Serin $days gün oldu, harika! Yarın da dinlersen ${days + 1} gün olacak."
}
