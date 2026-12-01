package com.mocuscuk.yoldaingilizce.ui

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.mocuscuk.yoldaingilizce.App
import com.mocuscuk.yoldaingilizce.data.Backup
import com.mocuscuk.yoldaingilizce.lesson.Lessons
import com.mocuscuk.yoldaingilizce.playback.Catalog
import com.mocuscuk.yoldaingilizce.playback.LessonService
import java.time.LocalDate

/**
 * The phone screen: progress, playback controls and lesson shortcuts (see [HomeScreen]).
 * In the car everything works through Android Auto and the steering wheel.
 */
class MainActivity : ComponentActivity() {

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller by mutableStateOf<MediaController?>(null)
    private var nowTitle by mutableStateOf("")
    private var nowSubtitle by mutableStateOf("")
    private var isPlaying by mutableStateOf(false)

    private val playerListener = object : Player.Listener {
        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            nowTitle = mediaMetadata.title?.toString().orEmpty()
            nowSubtitle = mediaMetadata.artist?.toString().orEmpty()
        }

        override fun onIsPlayingChanged(playing: Boolean) {
            isPlaying = playing
        }
    }

    /** "Dosyaya kaydet": the learner picks where the backup file goes (Drive, Downloads, ...). */
    private val saveBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri?.let { writeBackup(it) }
    }

    /** "Dosyadan yükle": the learner picks a backup file. */
    private val openBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { readBackup(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val wanted = buildList {
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            // For voice answers and the conversation mode.
            if (App.instance.progress.value.voice) add(Manifest.permission.RECORD_AUDIO)
        }.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (wanted.isNotEmpty()) requestPermissions(wanted.toTypedArray(), 1)
        setContent {
            YoldaTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    HomeScreen(
                        nowTitle = nowTitle,
                        nowSubtitle = nowSubtitle,
                        isPlaying = isPlaying,
                        micAllowed = micAllowed(),
                        onPrevious = { controller?.seekToPrevious() },
                        onPlayPause = { playPause() },
                        onNext = { controller?.seekToNext() },
                        onEndTrip = { endTrip() },
                        onStart = { startLesson(it) },
                        onVoiceEnabled = {
                            if (!micAllowed()) requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 2)
                        },
                        onBackup = { saveBackup.launch("yolda-yedek-${LocalDate.now()}.zip") },
                        onRestore = { openBackup.launch(arrayOf("application/zip", "application/octet-stream")) },
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val token = SessionToken(this, ComponentName(this, LessonService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        controllerFuture = future
        future.addListener({
            val c = runCatching { future.get() }.getOrNull() ?: return@addListener
            c.addListener(playerListener)
            nowTitle = c.mediaMetadata.title?.toString().orEmpty()
            nowSubtitle = c.mediaMetadata.artist?.toString().orEmpty()
            isPlaying = c.isPlaying
            controller = c
        }, MoreExecutors.directExecutor())
    }

    override fun onStop() {
        controller?.removeListener(playerListener)
        controller = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        super.onStop()
    }

    private fun startLesson(id: String) {
        val c = controller ?: return
        c.setMediaItem(Catalog.item(id))
        c.prepare()
        c.play()
    }

    private fun endTrip() {
        controller?.sendCustomCommand(SessionCommand(LessonService.CMD_END, Bundle.EMPTY), Bundle.EMPTY)
    }

    private fun writeBackup(uri: Uri) {
        val app = App.instance
        Thread({
            val ok = runCatching {
                app.memory.flush()
                contentResolver.openOutputStream(uri)?.use { Backup.export(app.filesDir, it) } ?: error("No stream")
            }.isSuccess
            runOnUiThread {
                Toast.makeText(this, if (ok) "İlerleme dosyaya kaydedildi." else "Yedek kaydedilemedi.", Toast.LENGTH_LONG).show()
            }
        }, "backup").start()
    }

    /** Stops the lesson, puts the backup in place and starts the app again, so every store reads the restored files. */
    private fun readBackup(uri: Uri) {
        endTrip()
        val app = App.instance
        Thread({
            val ok = runCatching {
                app.memory.flush()
                // From here on the running app must not write its old progress over the backup.
                app.progress.frozen = true
                app.memory.frozen = true
                contentResolver.openInputStream(uri)?.use { Backup.restore(app.filesDir, it) } ?: false
            }.getOrDefault(false)
            if (!ok) {
                app.progress.frozen = false
                app.memory.frozen = false
            }
            runOnUiThread {
                if (!ok) {
                    Toast.makeText(this, "Bu dosya bir Yolda yedeği değil. Hiçbir şey değişmedi.", Toast.LENGTH_LONG).show()
                    return@runOnUiThread
                }
                Toast.makeText(this, "Yedek yüklendi. Uygulama yeniden açılıyor.", Toast.LENGTH_LONG).show()
                packageManager.getLaunchIntentForPackage(packageName)?.let {
                    startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                }
                Runtime.getRuntime().exit(0)
            }
        }, "restore").start()
    }

    private fun micAllowed(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun playPause() {
        val c = controller ?: return
        when {
            c.isPlaying -> c.pause()
            c.playbackState == Player.STATE_IDLE -> startLesson(Lessons.JOURNEY)
            else -> c.play()
        }
    }
}
