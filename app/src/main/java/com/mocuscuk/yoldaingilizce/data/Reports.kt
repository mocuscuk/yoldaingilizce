package com.mocuscuk.yoldaingilizce.data

import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.roundToInt

/** Right answers out of all answers for one skill in one period. */
@Serializable
data class SkillTally(val n: Int = 0, val ok: Int = 0) {
    operator fun plus(o: SkillTally) = SkillTally(n + o.n, ok + o.ok)
}

/**
 * One week (Monday to Sunday) of progress: the five skill measures and how much was done.
 * Kept in reports.json, so last week can be compared with this week.
 */
@Serializable
data class WeekStats(
    /** Epoch day of the Monday the week starts on. */
    val week: Long,
    /** Measure per skill (Skill name), see [Reports.measure]. */
    val skills: Map<String, SkillTally> = emptyMap(),
    /** Every answer given, all modes. */
    val answers: Int = 0,
    /** Days with at least one answer. */
    val days: Int = 0,
    val trips: Int = 0,
    val minutes: Int = 0,
    /** Days with at least one answer, per language code. */
    val langDays: Map<String, Int> = emptyMap(),
    /** True once the week was over when it was worked out: it is not worked out again. */
    val final: Boolean = false,
) {
    fun tally(skill: Skill): SkillTally = skills[skill.name] ?: SkillTally()
    fun rate(skill: Skill): Int? = Reports.rate(skill, tally(skill))
}

/** One calendar month for the monthly report on the phone. */
data class MonthStats(
    val month: YearMonth,
    val skills: Map<String, SkillTally>,
    val answers: Int,
    val days: Int,
    val trips: Int,
    val minutes: Int,
    /** Words answered for the first time this month. */
    val newWords: Int,
    val scenarios: Int,
    /** Days with at least one answer, per language code. */
    val langDays: Map<String, Int> = emptyMap(),
) {
    fun tally(skill: Skill): SkillTally = skills[skill.name] ?: SkillTally()
    fun rate(skill: Skill): Int? = Reports.rate(skill, tally(skill))
}

/** Up, down or about the same, between two periods. */
enum class Trend { UP, DOWN, SAME }

/**
 * The weekly and monthly progress reports, worked out from the event log.
 * XP and the streak stay as they are, but success is measured per skill, the hard way:
 *  - Vocabulary: a word asked again a week or more after it was last asked: did you still know it?
 *  - Grammar: sentences you had never been asked before.
 *  - Listening: questions about the dialogues.
 *  - Speaking: Turkish sentences you said in English (sentence building and the error notebook).
 *  - Communication: role play scenarios where you reached the goal.
 * Plain functions, so they can be tested without Android.
 */
object Reports {
    /** "About a week": a word counts as delayed recall when its last answer is at least this many days old. */
    const val DELAY_DAYS = 6

    /** A change of at least this many points counts as up or down. */
    const val TREND_POINTS = 5

    /** Weeks kept in reports.json. */
    const val KEEP_WEEKS = 26

    /** Below this many answers a skill has no rate for the period. */
    fun minAnswers(skill: Skill): Int = when (skill) {
        Skill.COMMUNICATION -> 1
        Skill.VOCAB, Skill.SPEAKING -> 3
        Skill.GRAMMAR, Skill.LISTENING -> 4
    }

    /** Percent right, or null when there were too few answers. */
    fun rate(skill: Skill, t: SkillTally): Int? =
        if (t.n < minAnswers(skill) || t.n == 0) null else (t.ok * 100.0 / t.n).roundToInt()

    fun trend(now: Int?, before: Int?): Trend? = when {
        now == null || before == null -> null
        now - before >= TREND_POINTS -> Trend.UP
        before - now >= TREND_POINTS -> Trend.DOWN
        else -> Trend.SAME
    }

    fun weekStart(day: LocalDate): LocalDate = day.with(DayOfWeek.MONDAY)
    fun weekOf(epochDay: Long): Long = weekStart(LocalDate.ofEpochDay(epochDay)).toEpochDay()
    fun dayOf(t: Long, zone: ZoneId): Long = Instant.ofEpochMilli(t).atZone(zone).toLocalDate().toEpochDay()

    /**
     * Walks the events (oldest first) and gives each answer to the skill measure it counts for,
     * or to none. [into] is called with the event, its measure skill (or null) and whether it was
     * the first answer ever seen for that word.
     */
    private inline fun walk(events: List<LearningEvent>, zone: ZoneId, into: (LearningEvent, Skill?, Boolean) -> Unit) {
        val lastWord = HashMap<String, Long>()
        val seenGrammar = HashSet<String>()
        for (e in events) {
            val day = dayOf(e.t, zone)
            var firstWord = false
            val skill: Skill? = when (e.kind) {
                "word" -> {
                    val key = e.lang + ":" + e.item.lowercase()
                    val before = lastWord[key]
                    firstWord = before == null
                    if (e.ok != null) lastWord[key] = day
                    if (before != null && day - before >= DELAY_DAYS) Skill.VOCAB else null
                }
                "grammar" -> if (seenGrammar.add(e.lang + ":" + e.item.lowercase().trim())) Skill.GRAMMAR else null
                "listening" -> Skill.LISTENING
                "build", "error_recall" -> Skill.SPEAKING
                "scenario" -> Skill.COMMUNICATION
                else -> null
            }
            into(e, skill, firstWord)
        }
    }

    /**
     * The skill measures of every event in [from, until) (epoch days), using everything
     * earlier in [events] as history. [events] must be sorted oldest first.
     */
    fun measure(events: List<LearningEvent>, from: Long, until: Long, zone: ZoneId): Map<String, SkillTally> {
        val out = HashMap<String, SkillTally>()
        walk(events, zone) { e, skill, _ ->
            val ok = e.ok ?: return@walk
            skill ?: return@walk
            val day = dayOf(e.t, zone)
            if (day < from || day >= until) return@walk
            out[skill.name] = (out[skill.name] ?: SkillTally()) + SkillTally(1, if (ok) 1 else 0)
        }
        return out
    }

    /** The week starting on [monday] (epoch day). */
    fun week(events: List<LearningEvent>, trips: List<TripSummary>, monday: Long, zone: ZoneId): WeekStats {
        val until = monday + 7
        val inWeek = events.filter { dayOf(it.t, zone) in monday until until && it.ok != null }
        val weekTrips = trips.filter { it.day in monday until until }
        return WeekStats(
            week = monday,
            skills = measure(events, monday, until, zone),
            answers = inWeek.size,
            days = inWeek.map { dayOf(it.t, zone) }.distinct().size,
            trips = weekTrips.size,
            minutes = weekTrips.sumOf { it.minutes },
            langDays = langDays(inWeek, zone),
        )
    }

    fun month(events: List<LearningEvent>, trips: List<TripSummary>, month: YearMonth, zone: ZoneId): MonthStats {
        val from = month.atDay(1).toEpochDay()
        val until = month.plusMonths(1).atDay(1).toEpochDay()
        var answers = 0
        val days = HashSet<Long>()
        val inMonth = mutableListOf<LearningEvent>()
        var newWords = 0
        var scenarios = 0
        walk(events, zone) { e, _, firstWord ->
            val day = dayOf(e.t, zone)
            if (day < from || day >= until || e.ok == null) return@walk
            answers++
            days.add(day)
            inMonth += e
            if (e.kind == "word" && firstWord) newWords++
            if (e.kind == "scenario") scenarios++
        }
        val monthTrips = trips.filter { it.day in from until until }
        return MonthStats(
            month = month,
            skills = measure(events, from, until, zone),
            answers = answers,
            days = days.size,
            trips = monthTrips.size,
            minutes = monthTrips.sumOf { it.minutes },
            newWords = newWords,
            scenarios = scenarios,
            langDays = langDays(inMonth, zone),
        )
    }

    /** Days with at least one answer, per language code. */
    fun langDays(events: List<LearningEvent>, zone: ZoneId): Map<String, Int> =
        events.groupBy { it.lang }.mapValues { (_, list) -> list.map { dayOf(it.t, zone) }.distinct().size }

    /**
     * "3 gün İngilizce, 2 gün Yunanca": the languages studied, most days first.
     * Null when only one language was studied, so reports read as before.
     */
    fun languagesSaid(langDays: Map<String, Int>): String? {
        if (langDays.size < 2) return null
        return langDays.entries.sortedByDescending { it.value }
            .joinToString(", ") { (code, d) -> "${times(d)} gün ${Languages.nameOf(code)}" }
    }

    /** Adds or replaces a week in the stored list, newest last, keeping [KEEP_WEEKS]. */
    fun keep(weeks: List<WeekStats>, w: WeekStats): List<WeekStats> =
        (weeks.filter { it.week != w.week } + w).sortedBy { it.week }.takeLast(KEEP_WEEKS)

    // ---- what to say and show ----

    /** Turkish name of a skill, as said in the reports. */
    fun name(skill: Skill): String = when (skill) {
        Skill.VOCAB -> "kelime"
        Skill.GRAMMAR -> "gramer"
        Skill.LISTENING -> "dinleme"
        Skill.SPEAKING -> "konuşma"
        Skill.COMMUNICATION -> "iletişim"
    }

    /** Title for the phone screen. */
    fun title(skill: Skill): String = when (skill) {
        Skill.VOCAB -> "Kelime"
        Skill.GRAMMAR -> "Gramer"
        Skill.LISTENING -> "Dinleme"
        Skill.SPEAKING -> "Konuşma"
        Skill.COMMUNICATION -> "İletişim"
    }

    /** What the number means, short, for the phone screen. */
    fun measureNote(skill: Skill): String = when (skill) {
        Skill.VOCAB -> "1 hafta sonra hatırlama"
        Skill.GRAMMAR -> "yeni cümlelerde doğru"
        Skill.LISTENING -> "konuşmayı anlama"
        Skill.SPEAKING -> "doğru kurulan cümle"
        Skill.COMMUNICATION -> "senaryoda hedefe ulaşma"
    }

    /** A spoken phrase for the rate, e.g. "dinleme sorularında başarın yüzde 70". */
    private fun said(skill: Skill, rate: Int): String = when (skill) {
        Skill.VOCAB -> "bir hafta sonra sorulan kelimeleri hatırlama oranın yüzde $rate"
        Skill.GRAMMAR -> "ilk kez gördüğün gramer cümlelerinde başarın yüzde $rate"
        Skill.LISTENING -> "dinleme sorularında başarın yüzde $rate"
        Skill.SPEAKING -> "Türkçeden ${learning.dat} cümlelerde başarın yüzde $rate"
        Skill.COMMUNICATION -> "senaryolarda hedefe ulaşma oranın yüzde $rate"
    }

    /** One practical tip for the weakest skill. */
    fun advice(skill: Skill): String = when (skill) {
        Skill.VOCAB -> "Kelimeler bir hafta sonra unutuluyor. Tekrar gelen kelimeleri yüksek sesle söyle, bir cümlede kullanmayı dene."
        Skill.GRAMMAR -> "Yeni cümlelerde zorlanıyorsun. Yanlış yaptığında anlat diyerek kuralı bir daha dinle."
        Skill.LISTENING -> "Konuşmaları anlamakta zorlanıyorsun. Gerekirse yavaş konuşma ayarını aç, takıldığın cümleyi tekrar dinle."
        Skill.SPEAKING -> "Cümle kurarken zorlanıyorsun. Önce kısa ve basit bir cümle kur, sonra uzat."
        Skill.COMMUNICATION -> "Senaryolarda hedefe ulaşmak zor geliyor. Takılınca ipucu de, verdiğim cümleyi tekrar et."
    }

    /** A Turkish number for speech, simple and short. */
    private fun times(n: Int): String = if (n == 1) "bir" else "$n"

    /** The spoken weekly report: about a minute. [focus] is the skill to work on this week. */
    data class Weekly(val lines: List<String>, val focus: Skill?)

    /**
     * What happened last week ([last]) compared to the week before ([before]):
     * how much you studied, what improved, the weakest skill and this week's focus.
     * [available] are the skills the journey can play now (communication needs the AI and microphone).
     */
    fun weeklyReport(last: WeekStats, before: WeekStats?, available: Set<Skill> = Skill.entries.toSet()): Weekly {
        val lines = mutableListOf<String>()
        lines += "Haftalık rapor."
        if (last.answers == 0) {
            lines += "Geçen hafta hiç çalışmadık. Bu hafta kısa yolculuklarla yeniden başlayalım."
            return Weekly(lines, null)
        }
        lines += buildString {
            append("Geçen hafta ${times(last.days)} gün")
            if (last.trips > 0) append(", ${times(last.trips)} yolculukta")
            if (last.minutes > 0) append(" toplam ${last.minutes} dakika")
            append(" çalıştın ve ${last.answers} soruya cevap verdin.")
        }
        languagesSaid(last.langDays)?.let { lines += "Dillere göre: $it." }
        val rates = Skill.entries.mapNotNull { s -> last.rate(s)?.let { s to it } }
        val prev = Skill.entries.associateWith { before?.rate(it) }
        val mentioned = mutableSetOf<Skill>()

        // What improved most.
        val gains = rates.mapNotNull { (s, r) -> prev[s]?.let { p -> Triple(s, p, r) } }
            .filter { (_, p, r) -> r - p >= TREND_POINTS }
            .sortedByDescending { (_, p, r) -> r - p }
        if (gains.isNotEmpty()) {
            val (s, p, r) = gains.first()
            lines += "En çok ilerlediğin alan ${name(s)}: önceki hafta yüzde $p iken geçen hafta yüzde $r oldu. Harika!"
            mentioned += s
            gains.getOrNull(1)?.let { (s2, p2, r2) ->
                lines += "${name(s2).replaceFirstChar { it.uppercase() }} alanında da yüzde $p2 iken yüzde $r2 oldu."
                mentioned += s2
            }
        } else if (rates.isNotEmpty()) {
            val (s, r) = rates.maxBy { it.second }
            lines += "En iyi olduğun alan ${name(s)}: ${said(s, r)}."
            mentioned += s
        }

        // The weakest skill and this week's focus.
        val weak = rates.filter { it.first in available }.minByOrNull { it.second }
            ?.takeIf { (s, r) -> s !in mentioned || r < 60 }
        val untouched = Skill.entries.filter { it in available && last.tally(it).n == 0 }
        val focus: Skill? = when {
            weak != null && weak.second < 80 -> weak.first
            untouched.isNotEmpty() -> untouched.first()
            weak != null -> weak.first
            else -> null
        }

        // A short line on the other measured skills.
        val others = rates.filter { it.first !in mentioned && it.first != focus }
        if (others.isNotEmpty()) {
            lines += others.joinToString(", ", prefix = "Diğer alanlarda: ", postfix = ".") { (s, r) ->
                "${name(s)} yüzde $r" + when (trend(r, prev[s])) {
                    Trend.UP -> ", yükseliyor"
                    Trend.DOWN -> ", biraz düştü"
                    else -> ""
                }
            }
        }

        if (focus != null) {
            val r = last.rate(focus)
            if (r != null) {
                val p = prev[focus]
                lines += "En zayıf alanın ${name(focus)}: ${said(focus, r)}" +
                    (if (p != null && p - r >= TREND_POINTS) ", önceki haftadan düşük." else ".")
                lines += advice(focus)
            } else {
                lines += when (focus) {
                    Skill.COMMUNICATION -> "Geçen hafta hiç senaryo oynamadın."
                    Skill.LISTENING -> "Geçen hafta hiç dinleme yapmadın."
                    Skill.SPEAKING -> "Geçen hafta hiç Türkçeden ${learning.dat} cümle kurmadın."
                    Skill.GRAMMAR -> "Geçen hafta yeni gramer cümlesi çalışmadın."
                    Skill.VOCAB -> "Geçen hafta bir hafta önceki kelimeleri tekrar etmedin."
                }
            }
            lines += "Bu hafta ${name(focus)} alanına odaklanıyoruz. Yolculuklarda ona daha sık yer vereceğim."
        } else {
            lines += "Bütün alanlarda iyi gidiyorsun. Bu hafta da aynı tempoyla devam edelim."
        }
        return Weekly(lines, focus)
    }

    /** Short sentences for the bottom of the monthly report: strongest, weakest, what to do next. */
    fun monthlyNotes(m: MonthStats, before: MonthStats?): List<String> = buildList {
        val rates = Skill.entries.mapNotNull { s -> m.rate(s)?.let { s to it } }
        if (m.answers == 0) {
            add("Bu ay henüz çalışma yok.")
            return@buildList
        }
        languagesSaid(m.langDays)?.let { add("Bu ay: $it.") }
        if (rates.isEmpty()) {
            add("Ölçüm için biraz daha cevap gerekiyor. Birkaç yolculuk sonra burada başarı oranlarını göreceksin.")
            return@buildList
        }
        val best = rates.maxBy { it.second }
        add("En güçlü alanın ${name(best.first)} (%${best.second}).")
        val ups = rates.filter { (s, r) -> trend(r, before?.rate(s)) == Trend.UP }.map { name(it.first) }
        if (ups.isNotEmpty()) add("Geçen aya göre ilerleyen: ${ups.joinToString(", ")}.")
        val downs = rates.filter { (s, r) -> trend(r, before?.rate(s)) == Trend.DOWN }.map { name(it.first) }
        if (downs.isNotEmpty()) add("Geçen aya göre düşen: ${downs.joinToString(", ")}.")
        val weak = rates.minBy { it.second }
        if (weak.first != best.first) {
            add("En zayıf alanın ${name(weak.first)} (%${weak.second}). ${advice(weak.first)}")
        }
        val missing = Skill.entries.filter { m.tally(it).n == 0 }.map { name(it) }
        if (missing.isNotEmpty()) add("Bu ay ölçülemeyen: ${missing.joinToString(", ")}.")
    }
}
