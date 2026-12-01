package com.mocuscuk.yoldaingilizce.ui

import com.mocuscuk.yoldaingilizce.audio.LongAnswer
import androidx.compose.foundation.background
import androidx.compose.ui.text.style.TextDecoration
import com.mocuscuk.yoldaingilizce.data.ErrorBook
import com.mocuscuk.yoldaingilizce.data.MemoryState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import com.mocuscuk.yoldaingilizce.App
import com.mocuscuk.yoldaingilizce.data.Progress
import com.mocuscuk.yoldaingilizce.data.AiCredits
import com.mocuscuk.yoldaingilizce.data.Languages
import com.mocuscuk.yoldaingilizce.data.ProgressStore
import com.mocuscuk.yoldaingilizce.data.aiCreditsLeft
import com.mocuscuk.yoldaingilizce.data.aiSince
import com.mocuscuk.yoldaingilizce.data.aiToday
import com.mocuscuk.yoldaingilizce.data.WORD_TOPICS
import com.mocuscuk.yoldaingilizce.data.learning
import com.mocuscuk.yoldaingilizce.lesson.Lessons
import com.mocuscuk.yoldaingilizce.lesson.tripLines
import com.mocuscuk.yoldaingilizce.playback.Catalog
import com.mocuscuk.yoldaingilizce.playback.ModeStyle
import com.mocuscuk.yoldaingilizce.playback.ModeStyles

private val PauseIcon: ImageVector = materialIcon(name = "Filled.Pause") {
    materialPath {
        moveTo(6f, 19f); horizontalLineToRelative(4f); verticalLineTo(5f); horizontalLineTo(6f); close()
        moveTo(14f, 5f); verticalLineToRelative(14f); horizontalLineToRelative(4f); verticalLineTo(5f); close()
    }
}

private const val XP_PER_LEVEL = 100

private fun styleOf(id: String): ModeStyle = ModeStyles.of(id)

private fun ModeStyle.brush(): Brush = Brush.linearGradient(listOf(Color(from), Color(to)))

private fun gradient(vararg colors: Long): Brush = Brush.linearGradient(colors.map { Color(it) })

/**
 * The phone screen: progress at a glance, a player for testing at home, the main
 * journey mode up front, the other modes as a grid, and settings grouped below.
 * In the car everything works through Android Auto and the steering wheel.
 */
@Composable
fun HomeScreen(
    nowTitle: String,
    nowSubtitle: String,
    isPlaying: Boolean,
    micAllowed: Boolean,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onEndTrip: () -> Unit,
    onStart: (String) -> Unit,
    onVoiceEnabled: () -> Unit,
    onBackup: () -> Unit,
    onRestore: () -> Unit,
) {
    val app = App.instance
    val progress by app.progress.state.collectAsStateWithLifecycle()
    val memory by app.memory.state.collectAsStateWithLifecycle()
    val reports by app.reports.state.collectAsStateWithLifecycle()
    var monthly by rememberSaveable { mutableStateOf(false) }
    // Work this week's progress out again whenever a trip was saved.
    LaunchedEffect(memory.trips.size, memory.trips.lastOrNull()?.minutes) { app.refreshReports() }
    if (monthly) {
        MonthlyReportScreen(onBack = { monthly = false })
        return
    }
    var uid by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { uid = app.ai.uid() }

    val journey = Catalog.lessons.first { it.mediaId == Lessons.JOURNEY }
    val others = Catalog.lessons.filter { it.mediaId != Lessons.JOURNEY }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF2B1B63), Color(0xFF140D26), Color(0xFF140D26))))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Header(progress)
        StatsCard(progress)
        if (app.ai.configured) CreditsCard(progress)
        ProgressCard(reports) { monthly = true }
        PlayerCard(nowTitle, nowSubtitle, isPlaying, onPrevious, onPlayPause, onNext, onEndTrip)
        JourneyHero(journey, progress) { onStart(journey.mediaId) }
        ErrorBookCard(memory) { onStart(Lessons.ERRORS) }

        SectionTitle("🎮 Oyun modları")
        others.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                pair.forEach { item ->
                    ModeCard(
                        item = item,
                        highlight = item.mediaId == Lessons.PLACEMENT && !progress.placementDone,
                        modifier = Modifier.weight(1f),
                    ) { onStart(item.mediaId) }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }

        SectionTitle("⚙️ Ayarlar")
        SettingsCard(progress, micAllowed, onVoiceEnabled, onEndTrip, onBackup, onRestore)

        AiCard(configured = app.ai.configured, uid = uid)
    }
}

@Composable
private fun Header(p: Progress) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text("Merhaba! 👋", fontSize = 30.sp, fontWeight = FontWeight.Black)
            Text(
                "Yolda Öğren · bugün hangi görevi yapıyoruz?",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(gradient(0xFFFFD84D, 0xFFFF9F1C))
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Text(
                when {
                    !p.placementDone -> "🏅 ?"
                    p.grammarLevelOrWord == p.level -> "🏅 ${p.level}"
                    else -> "🏅 Kelime ${p.level} · Gramer ${p.grammarLevelOrWord}"
                },
                fontWeight = FontWeight.Black,
                color = Color(0xFF3A2400),
            )
        }
    }
}

/** A thick rounded progress bar filled with a gradient. */
@Composable
private fun GameBar(fraction: Float, fill: Brush, height: Int = 12) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(height.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        if (fraction > 0f) {
            Box(
                Modifier
                    .fillMaxWidth(fraction.coerceIn(0.04f, 1f))
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(fill),
            )
        }
    }
}

@Composable
private fun StatsCard(p: Progress) {
    val content = App.instance.content
    val topicIndex = content.topicIndex(p)
    val topic = content.topics.getOrNull(topicIndex)
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val level = p.xp / XP_PER_LEVEL + 1
                val inLevel = p.xp % XP_PER_LEVEL
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("⚡ Oyuncu seviyesi $level", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                    Text("$inLevel / $XP_PER_LEVEL XP", style = MaterialTheme.typography.labelLarge, color = Accent.xp)
                }
                GameBar(inLevel.toFloat() / XP_PER_LEVEL, gradient(0xFFFFD84D, 0xFFFF7A1A))
                Text(
                    "Sonraki seviyeye ${XP_PER_LEVEL - inLevel} XP kaldı",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                StatTile("🔥", "${p.streakDays}", "gün seri", gradient(0xFFFF8A3D, 0xFFFF3D5A), Modifier.weight(1f))
                StatTile("⭐", "${p.xp}", "toplam XP", gradient(0xFF9B6BFF, 0xFF5B3DF5), Modifier.weight(1f))
                StatTile("🧠", "${p.seenWords}", "kelime", gradient(0xFF2BD99A, 0xFF0E9AA7), Modifier.weight(1f))
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LabelValue(
                    "Kelimeler",
                    if (p.learnedWords > 0) "${p.seenWords} çalışıldı · ${p.learnedWords} kalıcı" else "${p.seenWords} çalışıldı",
                )
                GameBar(
                    if (p.seenWords == 0) 0f else p.learnedWords.toFloat() / p.seenWords,
                    gradient(0xFF2BD99A, 0xFF0E9AA7),
                    height = 8,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                LabelValue(
                    "Gramer",
                    if (p.grammarAnswered > 0) "%${p.grammarCorrect * 100 / p.grammarAnswered} doğru" else "",
                )
                Text(
                    if (p.grammarMixed) "Merdiven bitti 🎉 · karışık tekrar"
                    else "${topicIndex + 1} / ${content.topics.size}. basamak · ${topic?.tr ?: ""}",
                    style = MaterialTheme.typography.bodyLarge,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                LabelValue(
                    "Dinleme",
                    if (p.listeningAnswered > 0) "%${p.listeningCorrect * 100 / p.listeningAnswered} doğru" else "",
                )
                Text(
                    "Seviye ${p.listeningLevelOrWord} · ${p.listeningHeard.size} konuşma dinlendi",
                    style = MaterialTheme.typography.bodyLarge,
                )
            }

            p.lastTrip?.takeIf { !it.empty }?.let { trip ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Son yolculuk · ${trip.minutes} dk",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    tripLines(trip).forEach {
                        Text("• " + it.replace("Bu yolculukta ", ""), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

/** Today's AI credits, and what AI cost today, this week and this month. */
@Composable
private fun CreditsCard(p: Progress) {
    val today = ProgressStore.today()
    val day = p.aiToday(today)
    val week = p.aiSince(today, 7)
    val month = p.aiSince(today, 30)
    val limit = p.aiDailyLimit
    val left = p.aiCreditsLeft(today)
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("🪙 Yapay zeka kredisi", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                Text(
                    if (limit > 0) "${day.credits} / $limit" else "${day.credits} · sınırsız",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (left) Accent.xp else Accent.unknown,
                )
            }
            if (limit > 0) {
                GameBar(
                    day.credits.toFloat() / limit,
                    if (left) gradient(0xFFFFD84D, 0xFFFF7A1A) else gradient(0xFFFF5C7A, 0xFFFF3D5A),
                    height = 8,
                )
            }
            Text(
                if (left) "Bugün ${day.calls} istek · ${dollars(day.cost)}"
                else "Bugünkü kredi bitti: sohbet ve senaryolar yarın açılır, diğer dersler devam eder.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LabelValue("Son 7 gün", "${week.credits} kredi · ${dollars(week.cost)}")
            LabelValue("Son 30 gün", "${month.credits} kredi · ${dollars(month.cost)}")
        }
    }
}

private fun dollars(cost: Double): String = "%.2f $".format(java.util.Locale.forLanguageTag("tr-TR"), cost)

@Composable
private fun StatTile(emoji: String, value: String, label: String, fill: Brush, modifier: Modifier) {
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .background(fill)
            .padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(emoji, fontSize = 22.sp)
        Text(value, fontSize = 24.sp, fontWeight = FontWeight.Black, color = Color.White, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.9f))
    }
}

@Composable
private fun LabelValue(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(value, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun PlayerCard(
    title: String,
    subtitle: String,
    isPlaying: Boolean,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onEndTrip: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column {
                Text(
                    if (isPlaying) "ŞİMDİ ÇALIYOR" else "OYNATICI",
                    style = MaterialTheme.typography.labelSmall,
                    color = Accent.xp,
                    letterSpacing = 1.2.sp,
                )
                Text(
                    title.ifBlank { "Hazır" },
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    subtitle.ifBlank { "Oynat'a basınca yolculuk modu başlar" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Top,
                modifier = Modifier.fillMaxWidth(),
            ) {
                ControlButton("Bilmiyorum", Icons.Filled.Close, Accent.unknown, onPrevious)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    FilledIconButton(
                        onClick = onPlayPause,
                        modifier = Modifier.size(80.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = Accent.xp,
                            contentColor = Color(0xFF3A2400),
                        ),
                    ) {
                        Icon(
                            if (isPlaying) PauseIcon else Icons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) "Duraklat" else "Oynat",
                            modifier = Modifier.size(40.dp),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(if (isPlaying) "Duraklat" else "Oynat", style = MaterialTheme.typography.labelMedium)
                }
                ControlButton("Biliyorum", Icons.Filled.Check, Accent.known, onNext)
            }

            TextButton(onClick = onEndTrip, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Yolculuğu bitir ve özeti dinle")
            }
        }
    }
}

@Composable
private fun ControlButton(label: String, icon: ImageVector, tint: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 8.dp)) {
        FilledTonalIconButton(
            onClick = onClick,
            modifier = Modifier.size(60.dp),
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = tint,
                contentColor = Color.White,
            ),
        ) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun JourneyHero(item: MediaItem, p: Progress, onClick: () -> Unit) {
    val topic = WORD_TOPICS.firstOrNull { it.id == p.wordTopic }?.tr ?: "Karışık kelimeler"
    val style = styleOf(item.mediaId)
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(style.brush())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("⭐ GÜNÜN GÖREVİ", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.9f), letterSpacing = 1.2.sp)
                    Text(
                        item.mediaMetadata.title?.toString().orEmpty(),
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Black,
                        color = Color.White,
                    )
                    Text(
                        "${item.mediaMetadata.artist ?: ""} · $topic",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.9f),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(64.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f)),
                ) {
                    Text(style.emoji, fontSize = 34.sp)
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(Color.White)
                    .padding(vertical = 12.dp),
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color(style.to), modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(6.dp))
                Text("Hadi başla!", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, color = Color(style.to))
            }
        }
    }
}

@Composable
private fun ModeCard(item: MediaItem, highlight: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val style = styleOf(item.mediaId)
    Card(
        onClick = onClick,
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 150.dp)
                .background(style.brush())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(Color.White.copy(alpha = 0.22f)),
                ) {
                    Text(style.emoji, fontSize = 26.sp)
                }
                Spacer(Modifier.weight(1f))
                if (highlight) {
                    Text(
                        "ÖNCE BU",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        color = Color(0xFF3A2400),
                        modifier = Modifier.clip(CircleShape).background(Accent.xp).padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
            Text(
                item.mediaMetadata.title?.toString().orEmpty(),
                fontWeight = FontWeight.ExtraBold,
                fontSize = 16.sp,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                item.mediaMetadata.artist?.toString().orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.88f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The error notebook: how many sentences are open and learned, and the latest ones. */
@Composable
private fun ErrorBookCard(m: MemoryState, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("📝 Hata defteri", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (m.errors.isEmpty()) {
                Text(
                    "Henüz boş. Serbest sohbette düzelttiğim cümleler buraya yazılır ve sonraki yolculuklarda tekrar sorulur.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    "${m.openErrors} açık · ${m.masteredErrors} öğrenildi",
                    style = MaterialTheme.typography.bodyMedium,
                )
                ErrorBook.focus(m, 3).forEach { e ->
                    Column {
                        Text(
                            e.said,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textDecoration = TextDecoration.LineThrough,
                        )
                        Text("✓ ${e.fixed}", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.ExtraBold,
        modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
private fun SettingsCard(
    p: Progress,
    micAllowed: Boolean,
    onVoiceEnabled: () -> Unit,
    onEndTrip: () -> Unit,
    onBackup: () -> Unit,
    onRestore: () -> Unit,
) {
    val progress = App.instance.progress
    var askReset by remember { mutableStateOf(false) }
    var askRestore by remember { mutableStateOf(false) }
    if (askRestore) {
        AlertDialog(
            onDismissRequest = { askRestore = false },
            title = { Text("Yedekten yüklensin mi?") },
            text = {
                Text(
                    "Seçeceğin yedek dosyası bu telefondaki ilerlemenin yerine geçer: bütün diller, seri, XP, " +
                        "hata defteri ve raporlar. Yükleme bitince uygulama yeniden açılır."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    askRestore = false
                    onRestore()
                }) { Text("Dosya seç") }
            },
            dismissButton = { TextButton(onClick = { askRestore = false }) { Text("Vazgeç") } },
        )
    }
    if (askReset) {
        StartFromZeroDialog(
            onConfirm = {
                askReset = false
                // Stop a running lesson first, so it cannot save its old place over the reset.
                onEndTrip()
                App.instance.startFromZero()
            },
            onDismiss = { askReset = false },
        )
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(vertical = 8.dp)) {
            if (Languages.ALL.size > 1) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text("Öğrendiğim dil", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Her dilin ilerlemesi ayrı tutulur. Seri, XP ve raporlar ortak.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    ) {
                        Languages.ALL.forEach { lang ->
                            FilterChip(
                                selected = p.language == lang.code,
                                onClick = {
                                    if (p.language != lang.code) {
                                        // Stop a running lesson first, so it cannot save into the other language.
                                        onEndTrip()
                                        App.instance.switchLanguage(lang.code)
                                    }
                                },
                                label = { Text("${lang.flag} ${lang.nameTr}") },
                            )
                        }
                    }
                    VoiceSupportNote(Languages.byCode(p.language))
                }
                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
            }
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("Kelime konusu", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Yolculuk modu ve kelime turu bu konudan seçer",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                ) {
                    FilterChip(
                        selected = p.wordTopic.isEmpty(),
                        onClick = { progress.update { it.copy(wordTopic = "") } },
                        label = { Text("Karışık") },
                    )
                    WORD_TOPICS.forEach { topic ->
                        FilterChip(
                            selected = p.wordTopic == topic.id,
                            onClick = { progress.update { it.copy(wordTopic = topic.id) } },
                            label = { Text(topic.tr.removeSuffix(" ${learning.poss}").removeSuffix(" konuşma")) },
                        )
                    }
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
            SettingRow(
                title = "Yavaş konuş",
                subtitle = "${learning.nameTr} cümleler daha yavaş okunur",
                checked = p.slow,
            ) { slow -> progress.update { it.copy(slow = slow) } }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
            SettingRow(
                title = "Sesli cevap",
                subtitle = if (micAllowed) "“Biliyorum”, “bilmiyorum”, “tekrar”, “bitir” de"
                else "Mikrofon izni yok. Açınca izin isteyeceğim.",
                checked = p.voice,
            ) { on ->
                progress.update { it.copy(voice = on) }
                if (on) onVoiceEnabled()
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("Cevabımı bekle", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Konuşurken bu kadar susarsan cevabın bitti sayılır. Hemen bitirmek için ileri tuşuna bas ya da sonunda “tamam” de.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LongAnswer.PAUSE_CHOICES.forEach { ms ->
                        FilterChip(
                            selected = p.answerPauseMs == ms,
                            onClick = { progress.update { it.copy(answerPauseMs = ms) } },
                            label = { Text("%.1f sn".format(java.util.Locale.forLanguageTag("tr-TR"), ms / 1000.0)) },
                        )
                    }
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("Günlük yapay zeka kredisi", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Sohbet cevabı 1, yeni içerik paketi 4 kredi. Kredi bitince sadece sohbet ve senaryolar durur.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                ) {
                    AiCredits.LIMIT_CHOICES.forEach { n ->
                        FilterChip(
                            selected = p.aiDailyLimit == n,
                            onClick = { progress.update { it.copy(aiDailyLimit = n) } },
                            label = { Text(if (n > 0) "$n" else "Sınırsız") },
                        )
                    }
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("İlerleme yedeği", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Bütün dillerin ilerlemesini tek dosyaya kaydet. Telefon değişince dosyadan yükle.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onBackup) { Text("Dosyaya kaydet") }
                    TextButton(onClick = { askRestore = true }) { Text("Dosyadan yükle") }
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Sıfırdan başla", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Seviye testini atla, kelime ve gramere A1'den başla",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                TextButton(onClick = { askReset = true }) { Text("Sıfırla") }
            }
        }
    }
}

@Composable
private fun StartFromZeroDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sıfırdan başlansın mı?") },
        text = {
            Text(
                "Seviye testi atlanır. Kelimeler A1'den, gramer merdiveni 1. basamaktan başlar. " +
                    "Çalışılan kelimeler, merdiven, ara sınavlar ve dinleme ilerlemesi silinir. " +
                    "XP, gün serisi, hata defteri ve raporlar kalır. " +
                    "Seviye testini istediğin zaman Oyun modlarından yapabilirsin."
            )
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Sıfırla") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Vazgeç") } },
    )
}

@Composable
private fun SettingRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun AiCard(configured: Boolean, uid: String?) {
    val (dot, status) = when {
        !configured -> Color(0xFF8A8F9C) to "Kapalı"
        uid == null -> Accent.streak to "Bağlanıyor…"
        else -> Accent.known to "Bağlı"
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Yapay zeka", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
                Spacer(Modifier.width(6.dp))
                Text(status, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            when {
                !configured -> Text(
                    "Bu sürüm google-services.json olmadan derlendi. Dersler yerleşik içerikle çalışır.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                uid != null -> {
                    Text(
                        "Cihaz kimliği (ALLOWED_UIDS için)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SelectionContainer {
                        Text(uid, style = MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace))
                    }
                }
            }
        }
    }
}
