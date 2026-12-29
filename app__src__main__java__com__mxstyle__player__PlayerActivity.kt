package com.mxstyle.player

import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.session.MediaController
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import kotlin.math.abs

class PlayerActivity : ComponentActivity() {
    private var inPip by mutableStateOf(false)
    private var player: MediaController? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF3D8BF2))) {
                val c = rememberController()
                player = c
                if (c != null) VideoScreen(c)
            }
        }
    }

    @Composable
    private fun VideoScreen(c: MediaController) {
        val store = remember { Store(this) }
        val audio = remember { getSystemService(Context.AUDIO_SERVICE) as AudioManager }
        var controls by remember { mutableStateOf(true) }
        var locked by remember { mutableStateOf(false) }
        var position by remember { mutableLongStateOf(0L) }
        var duration by remember { mutableLongStateOf(0L) }
        var playing by remember { mutableStateOf(true) }
        var title by remember { mutableStateOf("") }
        var hint by remember { mutableStateOf("") }
        var speed by remember { mutableFloatStateOf(1f) }
        var resize by remember { mutableIntStateOf(0) }
        val modes = listOf(
            AspectRatioFrameLayout.RESIZE_MODE_FIT to "Fit",
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM to "Crop",
            AspectRatioFrameLayout.RESIZE_MODE_FILL to "Stretch",
        )

        val subtitlePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { sub: Uri? ->
            val item = c.currentMediaItem
            val video = item?.requestMetadata?.mediaUri ?: item?.mediaId?.let { Uri.parse(it) }
            if (sub != null && item != null && video != null) {
                val name = androidx.documentfile.provider.DocumentFile
                    .fromSingleUri(this, sub)?.name.orEmpty()
                val at = c.currentPosition
                c.setMediaItem(itemOf(video, title, true, sub, name.endsWith(".vtt", true)), at)
                c.prepare()
                c.play()
            }
        }

        LaunchedEffect(Unit) {
            var n = 0
            while (true) {
                position = c.currentPosition.coerceAtLeast(0L)
                duration = c.duration.coerceAtLeast(0L)
                playing = c.isPlaying
                title = c.mediaMetadata.title?.toString().orEmpty()
                val key = c.currentMediaItem?.mediaId
                if (++n % 6 == 0 && key != null && duration > 0) {
                    store.savePosition(key, if (position > duration - 5000) 0L else position)
                }
                delay(500)
            }
        }
        LaunchedEffect(hint) { if (hint.isNotEmpty()) { delay(900); hint = "" } }

        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(
                factory = { PlayerView(it).apply { useController = false; keepScreenOn = true } },
                update = { it.player = c; it.resizeMode = modes[resize].first },
                modifier = Modifier.fillMaxSize(),
            )
            if (inPip) return@Box

            // Gestures: tap = controls, double tap = 10 s, swipe = seek / brightness / volume.
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(locked) {
                        detectTapGestures(
                            onTap = { controls = !controls },
                            onDoubleTap = { o ->
                                if (!locked) {
                                    val step = if (o.x < size.width / 2) -10000L else 10000L
                                    c.seekTo((c.currentPosition + step).coerceAtLeast(0L))
                                    hint = if (step < 0) "-10 s" else "+10 s"
                                }
                            },
                        )
                    }
                    .pointerInput(locked) {
                        if (locked) return@pointerInput
                        var mode = 0
                        var startX = 0f
                        var dx = 0f
                        var dy = 0f
                        var baseVolume = 0
                        var baseBright = 0.5f
                        var basePos = 0L
                        detectDragGestures(
                            onDragStart = { o ->
                                mode = 0; dx = 0f; dy = 0f; startX = o.x
                                baseVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                                baseBright = window.attributes.screenBrightness.takeIf { it >= 0f } ?: 0.5f
                                basePos = c.currentPosition
                            },
                            onDragEnd = {
                                if (mode == 1) c.seekTo((basePos + (dx / size.width * 90000).toLong()).coerceAtLeast(0L))
                            },
                        ) { change, drag ->
                            change.consume()
                            dx += drag.x
                            dy += drag.y
                            if (mode == 0) mode = if (abs(dx) > abs(dy)) 1 else if (startX < size.width / 2) 2 else 3
                            val up = -dy / size.height
                            when (mode) {
                                1 -> hint = timeText((basePos + (dx / size.width * 90000).toLong()).coerceAtLeast(0L))
                                2 -> {
                                    val b = (baseBright + up).coerceIn(0.01f, 1f)
                                    window.attributes = window.attributes.apply { screenBrightness = b }
                                    hint = "Brightness ${(b * 100).toInt()}%"
                                }
                                3 -> {
                                    val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                                    val v = (baseVolume + up * max).toInt().coerceIn(0, max)
                                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0)
                                    hint = "Volume ${v * 100 / max}%"
                                }
                            }
                        }
                    }
            )

            if (hint.isNotEmpty()) {
                Surface(Modifier.align(Alignment.Center), color = Color(0xCC000000)) {
                    Text(hint, color = Color.White, modifier = Modifier.padding(20.dp, 12.dp))
                }
            }

            if (controls && locked) {
                Btn(Icons.Filled.Lock, "Unlock", Modifier.align(Alignment.CenterStart).padding(16.dp)) { locked = false }
            }
            if (controls && !locked) {
                Row(
                    Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Color(0x99000000)).padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Btn(Icons.AutoMirrored.Filled.ArrowBack, "Back") { finish() }
                    Text(title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Btn(Icons.Filled.ClosedCaption, "Add subtitle") { subtitlePicker.launch(arrayOf("*/*")) }
                    TextButton(onClick = {
                        speed = if (speed >= 2f) 0.5f else speed + 0.25f
                        c.setPlaybackSpeed(speed)
                    }) { Text("${speed}x") }
                }
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0x99000000)).padding(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(timeText(position), color = Color.White)
                        Slider(
                            value = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                            onValueChange = { position = (it * duration).toLong(); c.seekTo(position) },
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                        )
                        Text(timeText(duration), color = Color.White)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        Btn(Icons.Filled.LockOpen, "Lock") { locked = true }
                        Btn(Icons.Filled.SkipPrevious, "Previous") { c.seekToPreviousMediaItem() }
                        Btn(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Play or pause") {
                            if (c.isPlaying) c.pause() else c.play()
                        }
                        Btn(Icons.Filled.SkipNext, "Next") { c.seekToNextMediaItem() }
                        Btn(Icons.Filled.AspectRatio, "Screen size") {
                            resize = (resize + 1) % modes.size
                            hint = modes[resize].second
                        }
                        Btn(Icons.Filled.ScreenRotation, "Rotate") {
                            val land = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                            requestedOrientation = if (land) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                            else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        }
                        Btn(Icons.Filled.PictureInPictureAlt, "Mini screen") {
                            runCatching {
                                enterPictureInPictureMode(
                                    PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build()
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Btn(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
        IconButton(onClick = onClick, modifier = modifier) { Icon(icon, label, tint = Color.White) }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
    }

    override fun onStop() {
        super.onStop()
        val c = player ?: return
        val key = c.currentMediaItem?.mediaId
        if (key != null && c.duration > 0) Store(this).savePosition(key, c.currentPosition)
        if (!isChangingConfigurations) c.pause()
    }
}
