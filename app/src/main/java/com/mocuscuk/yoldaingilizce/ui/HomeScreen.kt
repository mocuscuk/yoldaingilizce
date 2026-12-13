package com.mocuscuk.yoldaingilizce.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import com.mocuscuk.yoldaingilizce.App
import com.mocuscuk.yoldaingilizce.BuildConfig
import com.mocuscuk.yoldaingilizce.audio.LongAnswer
import com.mocuscuk.yoldaingilizce.data.AiCredits
import com.mocuscuk.yoldaingilizce.data.ErrorBook
import com.mocuscuk.yoldaingilizce.data.Languages
import com.mocuscuk.yoldaingilizce.data.MemoryState
import com.mocuscuk.yoldaingilizce.data.Progress
import com.mocuscuk.yoldaingilizce.data.ProgressStore
import com.mocuscuk.yoldaingilizce.data.UsageDays
import com.mocuscuk.yoldaingilizce.data.WORD_TOPICS
import com.mocuscuk.yoldaingilizce.data.aiCreditsLeft
import com.mocuscuk.yoldaingilizce.data.aiSince
import com.mocuscuk.yoldaingilizce.data.aiToday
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

/** The three phone tabs. The car keeps its own browse tree (see [Catalog]). */
private enum class Tab(val label: String, val icon: ImageVector) {
    LEARN("Dersler", Icons.Filled.Home),
    PROGRESS("İlerleme", Icons.Filled.Star),
    SETTINGS("Ayarlar", Icons.Filled.Settings),
}

/** Phone mode groups, so the list reads as three short sections instead of one long grid. */
private val MODE_GROUPS = listOf(
    "🗣️ Konuş ve dinle" to listOf(Lessons.LISTENING, Lessons.SCENARIO, Catalog.SCENARIOS, Lessons.CHAT, Lessons.SPEAK),
    "📚 Kelime ve gramer" to listOf(Lessons.VOCAB, Lessons.REVIEW, Lessons.GRAMMAR, Lessons.GRAMMAR_EXPLAIN, Lessons.PLACEMENT),
    "🏆 Tekrar ve özet" to listOf(Lessons.ERRORS, Lessons.SUMMARY, Lessons.REPORT),
)

/**
 * The phone screen, in three tabs: "Dersler" (start the journey, pick a mode), "İlerleme"
 * (stats and reports) and "Ayarlar". While a lesson is loaded a player sits above the tabs,
 * so the answer buttons are always one tap away. In the car everything works through
 * Android Auto and the steering wheel.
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
    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    var askLanguage by remember { mutableStateOf(false) }
    // Work this week's progress out again whenever a trip was saved.
    LaunchedEffect(memory.trips.size, memory.trips.lastOrNull()?.minutes) { app.refreshReports() }
    if (monthly) {
        MonthlyReportScreen(onBack = { monthly = false })
        return
    }
    var uid by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { uid = app.ai.uid() }
    val tab = Tab.entries[tabIndex]
    // Back from another tab goes to the lessons first, then leaves the app.
    BackHandler(enabled = tab != Tab.LEARN) { tabIndex = Tab.LEARN.ordinal }

    val switchLanguage: (String) -> Unit = { code ->
        if (progress.language != code) {
            // Stop a running lesson first, so it cannot save into the other language.
            onEndTrip()
            app.switchLanguage(code)
        }
    }
    if (askLanguage) {
        LanguageDialog(progress.language, onPick = { askLanguage = false; switchLanguage(it) }, onDismiss = { askLanguage = false })
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF2B1B63), Color(0xFF140D26), Color(0xFF140D26)))),
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            bottomBar = {
                Column {
                    if (nowTitle.isNotBlank() || isPlaying) {
                        MiniPlayer(nowTitle, nowSubtitle, isPlaying, onPrevious, onPlayPause, onNext, onEndTrip)
                    }
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Tab.entries.forEach { t ->
                            NavigationBarItem(
                                selected = tab == t,
                                onClick = { tabIndex = t.ordinal },
                                icon = { Icon(t.icon, contentDescription = null) },
                                label = { Text(t.label) },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            when (tab) {
                Tab.LEARN -> TabColumn(padding) {
                    Header(progress, onLanguage = { askLanguage = true }, onStats = { tabIndex = Tab.PROGRESS.ordinal })
                    JourneyHero(progress) { onStart(Lessons.JOURNEY) }
                    if (memory.openErrors > 0) ErrorsNudge(memory.openErrors) { onStart(Lessons.ERRORS) }
                    ModeGroups(progress, onStart)
                }
                Tab.PROGRESS -> TabColumn(padding) {
                    PageTitle("📈 İlerleme", "${Languages.byCode(progress.language).flag} ${learning.nameTr} · gün sayısı, XP ve beceriler")
                    StatsCard(progress)
                    ProgressCard(reports) { monthly = true }
                    ErrorBookCard(memory) { onStart(Lessons.ERRORS) }
                    if (app.ai.configured) CreditsCard(progress)
                }
                Tab.SETTINGS -> TabColumn(padding) {
                    PageTitle("⚙️ Ayarlar", "Dil, ses, yapay zeka ve yedek")
                    LanguageCard(progress.language, switchLanguage)
                    SettingsCard(progress, micAllowed, onVoiceEnabled, onEndTrip, onBackup, onRestore)
                    AiCard(configured = app.ai.configured, uid = uid)
                    Text(
                        "Sürüm ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/** One tab's scrolling page. Each tab keeps its own scroll position. */
@Composable
private fun TabColumn(padding: PaddingValues, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) { content() }
}

@Composable
private fun PageTitle(title: String, subtitle: String) {
    Column {
        Text(title, fontSize = 26.sp, fontWeight = FontWeight.Black)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Greeting, the language button and a one-line status (level, streak, XP) that opens the progress tab. */
@Composable
private fun Header(p: Progress, onLanguage: () -> Unit, onStats: () -> Unit) {
    val lang = Languages.byCode(p.language)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text("Merhaba! 👋", fontSize = 26.sp, fontWeight = FontWeight.Black)
                Text(
                    "Bugün hangi görevi yapıyoruz?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (Languages.ALL.size > 1) {
                Surface(
                    onClick = onLanguage,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                    ) {
                        Text(lang.flag, fontSize = 20.sp)
                        Spacer(Modifier.width(6.dp))
                        Text(lang.nameTr, fontWeight = FontWeight.Bold)
                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Dil değiştir")
                    }
                }
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        ) {
            StatusPill(
                when {
                    !p.placementDone -> "🏅 Seviye ?"
                    p.grammarLevelOrWord == p.level -> "🏅 ${p.level}"
                    else -> "🏅 Kelime ${p.level} · Gramer ${p.grammarLevelOrWord}"
                },
                gradient(0xFFFFD84D, 0xFFFF9F1C),
                Color(0xFF3A2400),
                onStats,
            )
            StatusPill("📅 ${p.usedDays} gün · ${lang.flag} ${p.languageDays} gün", gradient(0xFFFF8A3D, 0xFFFF3D5A), Color.White, onStats)
            StatusPill("⭐ ${p.xp} XP", gradient(0xFF9B6BFF, 0xFF5B3DF5), Color.White, onStats)
        }
    }
}

@Composable
private fun StatusPill(text: String, fill: Brush, ink: Color, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(CircleShape)
            .background(fill)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(text, fontWeight = FontWeight.Black, color = ink, maxLines = 1)
    }
}

/**
 * The player above the tabs while a lesson is loaded: what is playing, and big
 * "Bilmiyorum / Oynat / Biliyorum" buttons, the same as the steering wheel keys.
 */
@Composable
private fun MiniPlayer(
    title: String,
    subtitle: String,
    isPlaying: Boolean,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onEndTrip: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 3.dp) {
        Column(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (isPlaying) "ŞİMDİ ÇALIYOR" else "DURAKLATILDI",
                        style = MaterialTheme.typography.labelSmall,
                        color = Accent.xp,
                        letterSpacing = 1.2.sp,
                    )
                    Text(
                        title.ifBlank { "Yolda Öğren" },
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (subtitle.isNotBlank()) {
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                TextButton(onClick = onEndTrip) { Text("Bitir") }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
            ) {
                PlayerButton("Bilmiyorum", Icons.Filled.Close, Accent.unknown, Color.White, onPrevious, Modifier.weight(1f))
                PlayerButton(
                    if (isPlaying) "Duraklat" else "Oynat",
                    if (isPlaying) PauseIcon else Icons.Filled.PlayArrow,
                    Accent.xp,
                    Color(0xFF3A2400),
                    onPlayPause,
                    Modifier.weight(1f),
                )
                PlayerButton("Biliyorum", Icons.Filled.Check, Accent.known, Color(0xFF003322), onNext, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PlayerButton(label: String, icon: ImageVector, fill: Color, ink: Color, onClick: () -> Unit, modifier: Modifier) {
    Button(
        onClick = onClick,
        modifier = modifier.height(52.dp),
        colors = ButtonDefaults.buttonColors(containerColor = fill, contentColor = ink),
        contentPadding = PaddingValues(horizontal = 6.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, fontWeight = FontWeight.Bold, maxLines = 1, fontSize = 14.sp)
    }
}

/** The main mission: the journey mode, with its word topic right on the card. */
@Composable
private fun JourneyHero(p: Progress, onStart: () -> Unit) {
    val item = Catalog.lessons.firstOrNull { it.mediaId == Lessons.JOURNEY } ?: return
    val topic = WORD_TOPICS.firstOrNull { it.id == p.wordTopic }
    val style = styleOf(item.mediaId)
    var askTopic by remember { mutableStateOf(false) }
    if (askTopic) TopicDialog(p.wordTopic, onDismiss = { askTopic = false })
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(style.brush())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("⭐ GÜNÜN GÖREVİ", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.9f), letterSpacing = 1.2.sp)
                    Text(item.mediaMetadata.title?.toString().orEmpty(), fontSize = 24.sp, fontWeight = FontWeight.Black, color = Color.White)
                    Text(
                        item.mediaMetadata.artist?.toString().orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.9f),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(56.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f)),
                ) {
                    Text(style.emoji, fontSize = 30.sp)
                }
            }
            // The word topic, changed here instead of deep in the settings.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.2f))
                    .clickable { askTopic = true }
                    .padding(start = 14.dp, end = 8.dp),
            ) {
                Text(
                    "Konu: ${topic?.tr ?: "Karışık kelimeler"}",
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                )
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Konu değiştir", tint = Color.White)
            }
            Button(
                onClick = onStart,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(style.to)),
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(6.dp))
                Text("Hadi başla!", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
            }
        }
    }
}

/** A short reminder on the lessons tab when the error notebook has open sentences. */
@Composable
private fun ErrorsNudge(open: Int, onClick: () -> Unit) {
    val style = styleOf(Lessons.ERRORS)
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(40.dp).clip(MaterialTheme.shapes.small).background(style.brush()),
            ) { Text(style.emoji, fontSize = 20.sp) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Hata defterinde $open cümle bekliyor", fontWeight = FontWeight.Bold)
                Text(
                    "Dokun, tekrar edelim",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

/** The other modes in three short sections. A mode not in [MODE_GROUPS] goes to the last one. */
@Composable
private fun ModeGroups(p: Progress, onStart: (String) -> Unit) {
    val lessons = Catalog.lessons.filter { it.mediaId != Lessons.JOURNEY }.associateBy { it.mediaId }
    val listed = MODE_GROUPS.flatMap { it.second }.toSet()
    val extra = lessons.keys.filter { it !in listed }
    var askScenario by remember { mutableStateOf(false) }
    if (askScenario) {
        ScenarioDialog(onPick = { askScenario = false; onStart(it) }, onDismiss = { askScenario = false })
    }
    MODE_GROUPS.forEachIndexed { index, (title, ids) ->
        val items = (ids + if (index == MODE_GROUPS.lastIndex) extra else emptyList()).mapNotNull { id ->
            if (id == Catalog.SCENARIOS) Catalog.scenariosFolder else lessons[id]
        }
        if (items.isEmpty()) return@forEachIndexed
        SectionTitle(title)
        items.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                pair.forEach { item ->
                    ModeTile(
                        item = item,
                        highlight = item.mediaId == Lessons.PLACEMENT && !p.placementDone,
                        modifier = Modifier.weight(1f),
                    ) {
                        if (item.mediaId == Catalog.SCENARIOS) askScenario = true else onStart(item.mediaId)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ModeTile(item: MediaItem, highlight: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val style = styleOf(item.mediaId)
    Card(
        onClick = onClick,
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 118.dp)
                .background(style.brush())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(Color.White.copy(alpha = 0.22f)),
                ) {
                    Text(style.emoji, fontSize = 22.sp)
                }
                Spacer(Modifier.weight(1f))
                if (highlight) {
                    Text(
                        "ÖNCE BU",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        color = Color(0xFF3A2400),
                        modifier = Modifier.clip(CircleShape).background(Accent.xp).padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
            Text(
                item.mediaMetadata.title?.toString().orEmpty(),
                fontWeight = FontWeight.ExtraBold,
                fontSize = 15.sp,
                lineHeight = 18.sp,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                item.mediaMetadata.artist?.toString().orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.9f),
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
        fontWeight = FontWeight.ExtraBold,
        modifier = Modifier.padding(top = 6.dp),
    )
}

/** A full-width row with a radio button: a big tap target for one choice in a list. */
@Composable
private fun ChoiceRow(selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(MaterialTheme.shapes.small)
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(horizontal = 8.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f)) { content() }
    }
}

@Composable
private fun LanguageDialog(current: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Hangi dili öğreniyorsun?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Her dilin ilerlemesi ve gün sayısı ayrı tutulur. Toplam kullanım günü, XP ve raporlar ortak.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                Languages.ALL.forEach { lang ->
                    ChoiceRow(selected = current == lang.code, onClick = { onPick(lang.code) }) {
                        Text("${lang.flag}  ${lang.nameTr}", style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Kapat") } },
    )
}

@Composable
private fun TopicDialog(current: String, onDismiss: () -> Unit) {
    val progress = App.instance.progress
    val pick: (String) -> Unit = { id ->
        progress.update { it.copy(wordTopic = id) }
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Kelime konusu") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Yolculuk modu ve kelime turu bu konudan seçer.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                ChoiceRow(selected = current.isEmpty(), onClick = { pick("") }) {
                    Text("🎲  Karışık", style = MaterialTheme.typography.bodyLarge)
                }
                WORD_TOPICS.forEach { topic ->
                    ChoiceRow(selected = current == topic.id, onClick = { pick(topic.id) }) {
                        Text(
                            "${styleOf(Lessons.TOPIC_PREFIX + topic.id).emoji}  ${topic.tr}",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Kapat") } },
    )
}

/** Every role play, easiest first; the phone could only start a random one before. */
@Composable
private fun ScenarioDialog(onPick: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("🎬 Senaryo seç") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                Catalog.scenarios.forEach { s ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(MaterialTheme.shapes.small)
                            .clickable { onPick(s.mediaId) }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                        Text(s.mediaMetadata.title?.toString().orEmpty(), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                        Text(
                            s.mediaMetadata.artist?.toString().orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Kapat") } },
    )
}

/** The language list on the settings tab, with a warning when the phone lacks its voice. */
@Composable
private fun LanguageCard(current: String, onPick: (String) -> Unit) {
    if (Languages.ALL.size <= 1) return
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 12.dp)) {
            Column(Modifier.padding(horizontal = 8.dp)) {
                Text("Öğrendiğim dil", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Her dilin ilerlemesi ve gün sayısı ayrı tutulur. Toplam kullanım günü, XP ve raporlar ortak.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(4.dp))
            Languages.ALL.forEach { lang ->
                ChoiceRow(selected = current == lang.code, onClick = { onPick(lang.code) }) {
                    Text("${lang.flag}  ${lang.nameTr}", style = MaterialTheme.typography.bodyLarge)
                }
            }
            Box(Modifier.padding(horizontal = 8.dp)) { VoiceSupportNote(Languages.byCode(current)) }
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
                StatTile("📅", "${p.usedDays}", "gün kullanım", gradient(0xFFFF8A3D, 0xFFFF3D5A), Modifier.weight(1f))
                StatTile("⭐", "${p.xp}", "toplam XP", gradient(0xFF9B6BFF, 0xFF5B3DF5), Modifier.weight(1f))
                StatTile("🧠", "${p.seenWords}", "kelime", gradient(0xFF2BD99A, 0xFF0E9AA7), Modifier.weight(1f))
            }

            LabelValue("Gün sayısı", UsageDays.shown(p, Languages.byCode(p.language)))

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
private fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
            content()
        }
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

/** Sound, AI and backup settings, as three short groups. The language has its own card above. */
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
                    "Seçeceğin yedek dosyası bu telefondaki ilerlemenin yerine geçer: bütün diller, gün sayıları, XP, " +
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

    SettingsGroup("🔊 Ses ve cevap") {
        SettingRow(
            title = "Yavaş konuş",
            subtitle = "${learning.nameTr} cümleler daha yavaş okunur",
            checked = p.slow,
        ) { slow -> progress.update { it.copy(slow = slow) } }
        SettingsDivider()
        SettingRow(
            title = "Sesli cevap",
            subtitle = if (micAllowed) "“Biliyorum”, “bilmiyorum”, “tekrar”, “bitir” de"
            else "Mikrofon izni yok. Açınca izin isteyeceğim.",
            checked = p.voice,
        ) { on ->
            progress.update { it.copy(voice = on) }
            if (on) onVoiceEnabled()
        }
        SettingsDivider()
        SettingRow(
            title = "Araba / kulaklık mikrofonu",
            subtitle = "Bluetooth ile bağlı araba ya da kulaklık varsa seni onun mikrofonuyla dinler. Araba ekranında kısa bir arama simgesi görünebilir.",
            checked = p.carMic,
        ) { on -> progress.update { it.copy(carMic = on) } }
        SettingsDivider()
        if (App.instance.ai.configured) {
            SettingRow(
                title = "Bulut ses tanıma",
                subtitle = "${learning.nameTr} cevaplarını Google bulut tanıması çözer: aksanı daha iyi anlar. İnternet ister, dakikası yaklaşık 1,5 sent. İnternet yoksa telefonun tanıması kullanılır.",
                checked = p.cloudSpeech,
            ) { on -> progress.update { it.copy(cloudSpeech = on) } }
            SettingsDivider()
        }
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text("Cevabımı bekle", style = MaterialTheme.typography.bodyLarge)
            Text(
                "Konuşurken bu kadar susarsan cevabın bitti sayılır. Hemen bitirmek için ileri tuşuna bas ya da sonunda “tamam” de.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            ) {
                LongAnswer.PAUSE_CHOICES.forEach { ms ->
                    FilterChip(
                        selected = p.answerPauseMs == ms,
                        onClick = { progress.update { it.copy(answerPauseMs = ms) } },
                        label = { Text("%.1f sn".format(java.util.Locale.forLanguageTag("tr-TR"), ms / 1000.0)) },
                    )
                }
            }
        }
    }

    if (App.instance.ai.configured) {
        SettingsGroup("🪙 Yapay zeka kredisi") {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                Text(
                    "Günlük sınır. Sohbet cevabı 1, yeni içerik paketi 4 kredi. Kredi bitince sadece sohbet ve senaryolar durur.",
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
        }
    }

    SettingsGroup("💾 Yedek ve sıfırlama") {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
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
        SettingsDivider()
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
            TextButton(onClick = { askReset = true }) { Text("Sıfırla", color = MaterialTheme.colorScheme.error) }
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
                    "XP, gün sayıları, hata defteri ve raporlar kalır. " +
                    "Seviye testini istediğin zaman Dersler sekmesinden yapabilirsin."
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
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null)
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
