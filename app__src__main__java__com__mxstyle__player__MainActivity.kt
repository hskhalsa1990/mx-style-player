package com.mxstyle.player

import android.Manifest
import android.app.PictureInPictureParams
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.documentfile.provider.DocumentFile
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.PlayerView
import com.google.common.util.concurrent.MoreExecutors

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) {
            registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
                .launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = Color.Black,
                    surface = Color(0xFF121212),
                    primary = Color(0xFF90CAF9),
                ),
            ) {
                PlayerScreen(this)
            }
        }
    }
}

@Composable
fun PlayerScreen(activity: ComponentActivity) {
    val ctx = LocalContext.current
    var controller by remember { mutableStateOf<MediaController?>(null) }
    var tick by remember { mutableIntStateOf(0) }

    // Connect to the background service, which holds the actual player.
    DisposableEffect(Unit) {
        val future = MediaController.Builder(
            ctx,
            SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java)),
        ).buildAsync()
        future.addListener({ controller = future.get() }, MoreExecutors.directExecutor())
        onDispose { controller?.release() }
    }

    // Redraw whenever playback changes (play, pause, next item, and so on).
    DisposableEffect(controller) {
        val c = controller
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                tick++
            }
        }
        c?.addListener(listener)
        onDispose { c?.removeListener(listener) }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val c = controller
        if (c != null && uris.isNotEmpty()) {
            c.setMediaItems(uris.map { MediaItem.fromUri(it) })
            c.prepare()
            c.play()
        }
    }

    @Suppress("UNUSED_VARIABLE")
    val redraw = tick
    val c = controller
    val isPlaying = c?.isPlaying ?: false
    val nowIndex = c?.currentMediaItemIndex ?: -1
    val queue: List<Pair<Int, String>> = if (c == null) {
        emptyList()
    } else {
        (0 until c.mediaItemCount).map { i -> i to titleOf(ctx, c.getMediaItemAt(i)) }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().padding(8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("MX Style Player", style = MaterialTheme.typography.titleLarge)
                Button(onClick = { picker.launch(arrayOf("video/*", "audio/*")) }) { Text("Open") }
            }

            AndroidView(
                factory = { context ->
                    PlayerView(context).apply {
                        useController = true
                        setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    }
                },
                update = { view -> view.player = c },
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black),
            )

            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                OutlinedButton(onClick = { c?.seekToPreviousMediaItem() }) { Text("Prev") }
                Button(onClick = { c?.let { if (it.isPlaying) it.pause() else it.play() } }) {
                    Text(if (isPlaying) "Pause" else "Play")
                }
                OutlinedButton(onClick = { c?.seekToNextMediaItem() }) { Text("Next") }
            }

            Button(onClick = { enterMiniScreen(activity) }, modifier = Modifier.fillMaxWidth()) {
                Text("Mini screen (picture-in-picture)")
            }

            if (queue.isEmpty()) {
                Text(
                    "Tap Open to choose videos or music.",
                    Modifier.padding(top = 16.dp),
                )
            }

            LazyColumn(Modifier.weight(1f)) {
                items(queue, key = { it.first }) { (index, name) ->
                    val current = index == nowIndex
                    Text(
                        (if (current) "▶  " else "") + name,
                        color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { c?.seekTo(index, 0L) }
                            .padding(vertical = 12.dp),
                    )
                }
            }
        }
    }
}

private fun enterMiniScreen(activity: ComponentActivity) {
    val params = PictureInPictureParams.Builder()
        .setAspectRatio(Rational(16, 9))
        .build()
    activity.enterPictureInPictureMode(params)
}

private fun titleOf(ctx: Context, item: MediaItem): String {
    val uri = item.localConfiguration?.uri ?: return "Unknown"
    return DocumentFile.fromSingleUri(ctx, uri)?.name ?: uri.lastPathSegment ?: "Media"
}
