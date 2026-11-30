package com.mocuscuk.yoldaingilizce.ui

import android.Manifest
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import com.mocuscuk.yoldaingilizce.lesson.Lessons
import com.mocuscuk.yoldaingilizce.playback.Catalog
import com.mocuscuk.yoldaingilizce.playback.LessonService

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
