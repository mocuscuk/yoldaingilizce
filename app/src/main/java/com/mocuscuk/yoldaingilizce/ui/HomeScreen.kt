package com.mocuscuk.yoldaingilizce.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import com.mocuscuk.yoldaingilizce.data.WORD_TOPICS
import com.mocuscuk.yoldaingilizce.lesson.Lessons
import com.mocuscuk.yoldaingilizce.lesson.tripLines
import com.mocuscuk.yoldaingilizce.playback.Catalog

private val PauseIcon: ImageVector = materialIcon(name = "Filled.Pause") {
    materialPath {
        moveTo(6f, 19f); horizontalLineToRelative(4f); verticalLineTo(5f); horizontalLineTo(6f); close()
        moveTo(14f, 5f); verticalLineToRelative(14f); horizontalLineToRelative(4f); verticalLineTo(5f); close()
    }
}

private fun emojiFor(id: String): String = when (id) {
    Lessons.JOURNEY -> "🚗"
    Lessons.CHAT -> "💬"
    Lessons.VOCAB -> "📚"
    Lessons.REVIEW -> "🔁"
    Lessons.GRAMMAR -> "📈"
    Lessons.PLACEMENT -> "🎯"
    Lessons.SUMMARY -> "📝"
    else -> "▶️"
}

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
) {
    val app = App.instance
    val progress by app.progress.state.collectAsStateWithLifecycle()
    var uid by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { uid = app.ai.uid() }

    val journey = Catalog.lessons.first { it.mediaId == Lessons.JOURNEY }
    val others = Catalog.lessons.filter { it.mediaId != Lessons.JOURNEY }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Header(progress)
        StatsCard(progress)
        PlayerCard(nowTitle, nowSubtitle, isPlaying, onPrevious, onPlayPause, onNext, onEndTrip)
        JourneyHero(journey, progress) { onStart(journey.mediaId) }

        SectionTitle("Diğer modlar")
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

        SectionTitle("Ayarlar")
        SettingsCard(progress, micAllowed, onVoiceEnabled)

        AiCard(configured = app.ai.configured, uid = uid)
    }
}

@Composable
private fun Header(p: Progress) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text("Yolda İngilizce", fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text(
                "Direksiyondan, sesle öğren",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer)
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Text(
                if (p.placementDone) p.level else "Seviye ?",
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

@Composable
private fun StatsCard(p: Progress) {
    val topic = App.instance.content.topics.getOrNull(p.grammarTopic)
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                StatTile("🔥", "${p.streakDays}", "günlük seri", Accent.streak, Modifier.weight(1f))
                StatTile("⭐", "${p.xp}", "XP", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                StatTile("🧠", "${p.seenWords}", "kelime çalıştın", Accent.known, Modifier.weight(1f))
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LabelValue(
                    "Kelimeler",
                    if (p.learnedWords > 0) "${p.seenWords} çalışıldı · ${p.learnedWords} kalıcı" else "${p.seenWords} çalışıldı",
                )
                LinearProgressIndicator(
                    progress = { if (p.seenWords == 0) 0f else p.learnedWords.toFloat() / p.seenWords },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                    color = Accent.known,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                LabelValue(
                    "Gramer",
                    if (p.grammarAnswered > 0) "%${p.grammarCorrect * 100 / p.grammarAnswered} doğru" else "",
                )
                Text(
                    "${p.grammarTopic + 1}. basamak · ${topic?.tr ?: ""}",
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

@Composable
private fun StatTile(emoji: String, value: String, label: String, tint: Color, modifier: Modifier) {
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(emoji, fontSize = 18.sp)
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = tint, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    color = MaterialTheme.colorScheme.primary,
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
                    FilledIconButton(onClick = onPlayPause, modifier = Modifier.size(76.dp)) {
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
                containerColor = tint.copy(alpha = 0.16f),
                contentColor = tint,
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
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(listOf(Color(0xFF3B4FB0), Color(0xFF2A7F86))),
                )
                .padding(20.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("${emojiFor(item.mediaId)}  ÖNERİLEN", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f), letterSpacing = 1.2.sp)
                Text(
                    item.mediaMetadata.title?.toString().orEmpty(),
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
                Text(
                    "${item.mediaMetadata.artist ?: ""} · $topic",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.85f),
                )
            }
            Spacer(Modifier.width(12.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(56.dp).clip(CircleShape).background(Color.White),
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = "Başlat", tint = Color(0xFF26346B), modifier = Modifier.size(32.dp))
            }
        }
    }
}

@Composable
private fun ModeCard(item: MediaItem, highlight: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = modifier.heightIn(min = 128.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (highlight) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            ) {
                Text(emojiFor(item.mediaId), fontSize = 20.sp)
            }
            Text(item.mediaMetadata.title?.toString().orEmpty(), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            Text(
                if (highlight) "Önce bunu yap · ${item.mediaMetadata.artist ?: ""}" else item.mediaMetadata.artist?.toString().orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
private fun SettingsCard(p: Progress, micAllowed: Boolean, onVoiceEnabled: () -> Unit) {
    val progress = App.instance.progress
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(vertical = 8.dp)) {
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
                            label = { Text(topic.tr.removeSuffix(" İngilizcesi").removeSuffix(" konuşma")) },
                        )
                    }
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
            SettingRow(
                title = "Yavaş konuş",
                subtitle = "İngilizce cümleler daha yavaş okunur",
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
        }
    }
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
