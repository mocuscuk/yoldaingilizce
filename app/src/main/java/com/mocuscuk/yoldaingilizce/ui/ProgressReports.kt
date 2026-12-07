package com.mocuscuk.yoldaingilizce.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mocuscuk.yoldaingilizce.App
import com.mocuscuk.yoldaingilizce.data.Languages
import com.mocuscuk.yoldaingilizce.data.MonthStats
import com.mocuscuk.yoldaingilizce.data.ReportState
import com.mocuscuk.yoldaingilizce.data.Reports
import com.mocuscuk.yoldaingilizce.data.Skill
import com.mocuscuk.yoldaingilizce.data.Trend
import com.mocuscuk.yoldaingilizce.data.UsageDays
import com.mocuscuk.yoldaingilizce.data.WeekStats
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val TR = Locale.forLanguageTag("tr-TR")

private fun emoji(skill: Skill): String = when (skill) {
    Skill.VOCAB -> "🧠"
    Skill.GRAMMAR -> "🧩"
    Skill.LISTENING -> "🎧"
    Skill.SPEAKING -> "🗣️"
    Skill.COMMUNICATION -> "🎭"
}

private val Up = Color(0xFF2BD99A)
private val Down = Color(0xFFFF5C7A)

@Composable
private fun TrendMark(trend: Trend?) {
    val (text, color) = when (trend) {
        Trend.UP -> "▲" to Up
        Trend.DOWN -> "▼" to Down
        Trend.SAME -> "＝" to MaterialTheme.colorScheme.onSurfaceVariant
        null -> "" to Color.Transparent
    }
    Text(text, color = color, fontWeight = FontWeight.Black, fontSize = 16.sp, modifier = Modifier.width(22.dp))
}

/** One skill: name and what is measured on the left, then before, now and the arrow. */
@Composable
private fun SkillRow(skill: Skill, now: Int?, before: Int?, beforeLabel: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(emoji(skill), fontSize = 20.sp, modifier = Modifier.width(32.dp))
        Column(Modifier.weight(1f)) {
            Text(Reports.title(skill), fontWeight = FontWeight.Bold)
            Text(
                Reports.measureNote(skill),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            before?.let { "$beforeLabel %$it" } ?: "",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 8.dp),
        )
        Text(
            now?.let { "%$it" } ?: "—",
            fontWeight = FontWeight.Black,
            fontSize = 18.sp,
            modifier = Modifier.width(52.dp),
        )
        TrendMark(Reports.trend(now, before))
    }
}

/**
 * The "Gelişim" card on the home screen: each skill this week against last week.
 * XP and the usage days stay above; this is where success is measured.
 */
@Composable
fun ProgressCard(r: ReportState, onMonthly: () -> Unit) {
    val thisWeek = Reports.weekStart(LocalDate.now()).toEpochDay()
    val now = r.week(thisWeek)
    val last = r.week(thisWeek - 7)
    val focus = Skill.entries.firstOrNull { it.name == r.focus }?.takeIf { r.focusWeek == thisWeek }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("📈 Gelişim", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(
                    "bu hafta · geçen hafta",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            focus?.let {
                Text(
                    "🎯 Bu haftanın odağı: ${Reports.title(it)}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
            Skill.entries.forEach { s ->
                SkillRow(s, now?.rate(s), last?.rate(s), "geçen")
            }
            Text(
                if (now == null || now.answers == 0) "Bu hafta henüz cevap yok. Oranlar ilk yolculukla dolmaya başlar."
                else "Bu hafta ${now.days} gün · ${now.answers} cevap" +
                    (Reports.languagesSaid(now.langDays)?.let { " ($it)" } ?: "") +
                    ". — işareti: ölçmek için henüz yeterli cevap yok.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FilledTonalButton(onClick = onMonthly, modifier = Modifier.fillMaxWidth()) {
                Text("📅 Aylık rapor")
            }
        }
    }
}

/** What the monthly screen shows, worked out from the event log. */
private class MonthData(val now: MonthStats, val before: MonthStats, val notes: List<String>)

private fun monthName(m: YearMonth): String =
    m.month.getDisplayName(TextStyle.FULL_STANDALONE, TR).replaceFirstChar { it.uppercase(TR) } + " ${m.year}"

/** The monthly report: a simple summary on the phone, this month against last month. */
@Composable
fun MonthlyReportScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val app = App.instance
    val reports by app.reports.state.collectAsStateWithLifecycle()
    var data by remember { mutableStateOf<MonthData?>(null) }
    LaunchedEffect(Unit) {
        data = runCatching {
            withContext(Dispatchers.IO) {
                val today = LocalDate.now()
                val month = YearMonth.from(today)
                val zone = ZoneId.systemDefault()
                // Enough months for last month's history too.
                val events = app.reports.history(app.events, today, months = 5)
                val trips = app.memory.value.trips
                val now = Reports.month(events, trips, month, zone)
                val before = Reports.month(events, trips, month.minusMonths(1), zone)
                MonthData(now, before, Reports.monthlyNotes(now, before))
            }
        }.getOrNull()
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF1B4D5C), Color(0xFF140D26), Color(0xFF140D26))))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("← Geri") }
            Spacer(Modifier.weight(1f))
        }
        val d = data
        Text("📅 Aylık rapor", fontSize = 28.sp, fontWeight = FontWeight.Black)
        if (d == null) {
            Text("Hazırlanıyor…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }
        Text(
            "${monthName(d.now.month)} · geçen ay ile karşılaştırma",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Tile("📆", "${d.now.days}", "gün", Modifier.weight(1f))
            Tile("⏱️", "${d.now.minutes}", "dakika", Modifier.weight(1f))
            Tile("🆕", "${d.now.newWords}", "yeni kelime", Modifier.weight(1f))
            Tile("🎭", "${d.now.scenarios}", "senaryo", Modifier.weight(1f))
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Beceriler", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Bu ayın başarı oranı, yanında geçen ay",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Skill.entries.forEach { s -> SkillRow(s, d.now.rate(s), d.before.rate(s), "önce") }
            }
        }

        WeeksCard(reports.weeks.takeLast(6))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Özet ve öneri", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                d.notes.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                val p = app.progress.value
                Text(
                    "XP ve gün sayısı motivasyon için: ${p.xp} XP · ${UsageDays.shown(p, Languages.byCode(p.language))}. Asıl ölçü yukarıdaki oranlar.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Tile(emoji: String, value: String, label: String, modifier: Modifier) {
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(emoji, fontSize = 18.sp)
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.Black, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** The last weeks per skill as small bars, oldest left. */
@Composable
private fun WeeksCard(weeks: List<WeekStats>) {
    if (weeks.size < 2) return
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Haftalar", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "Son ${weeks.size} hafta, en sağdaki bu hafta",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Skill.entries.forEach { s ->
                Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.fillMaxWidth()) {
                    Text(emoji(s), fontSize = 18.sp, modifier = Modifier.width(32.dp))
                    Text(Reports.title(s), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(76.dp))
                    weeks.forEach { w ->
                        val r = w.rate(s)
                        Box(Modifier.weight(1f).height(30.dp).padding(horizontal = 2.dp), contentAlignment = Alignment.BottomCenter) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(if (r == null) 3.dp else (4 + r * 26 / 100).dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(
                                        if (r == null) MaterialTheme.colorScheme.surfaceContainerHighest
                                        else if (w == weeks.last()) Color(0xFF5C7CFA) else Color(0xFF20C997)
                                    ),
                            )
                        }
                    }
                }
            }
        }
    }
}
