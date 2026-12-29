package com.mxstyle.player

import android.Manifest
import android.app.PictureInPictureParams
import android.content.ComponentName
import android.content.Context
import android.net.Uri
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.documentfile.provider.DocumentFile
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.PlayerView
import com.google.common.util.concurrent.MoreExecutors

// Our own design: dark list library with tabs, grid/list views, sort sheet and a mini player.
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
                    background = Color(0xFF0E0E10),
                    surface = Color(0xFF1A1A1E),
                    primary = Color(0xFF90CAF9),
                    onSurface = Color(0xFFE5E7EB),
                    onSurfaceVariant = Color(0xFF9CA3AF),
                ),
            ) {
                PlayerScreen(this)
            }
        }
    }
}

data class Track(val uri: Uri, val name: String, val isVideo: Boolean, val modified: Long)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(activity: ComponentActivity) {
    val ctx = LocalContext.current
    var controller by remember { mutableStateOf<MediaController?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var tracks by remember { mutableStateOf<List<Track>>(emptyList()) }

    var tab by remember { mutableIntStateOf(0) }            // 0 All, 1 Video, 2 Audio
    var gridView by remember { mutableStateOf(false) }
    var sortByTitle by remember { mutableStateOf(false) }
    var newestFirst by remember { mutableStateOf(true) }
    var showSort by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var menuIndex by remember { mutableStateOf<Int?>(null) }

    DisposableEffect(Unit) {
        val future = MediaController.Builder(
            ctx,
            SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java)),
        ).buildAsync()
        future.addListener({ controller = future.get() }, MoreExecutors.directExecutor())
        onDispose { controller?.release() }
    }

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
            val fresh = uris.map { toTrack(ctx, it) }
            tracks = fresh
            c.setMediaItems(fresh.map { MediaItem.fromUri(it.uri) })
            c.prepare()
            c.play()
        }
    }

    @Suppress("UNUSED_VARIABLE")
    val redraw = tick
    val c = controller
    val isPlaying = c?.isPlaying ?: false
    val nowIndex = c?.currentMediaItemIndex ?: -1
    val nowTrack = tracks.getOrNull(nowIndex)

    // Filter by tab and search, then sort. Indices point back into `tracks`,
    // so changing the view never changes what is playing.
    val filtered: List<Int> = tracks.indices.filter { i ->
        val t = tracks[i]
        val tabOk = tab == 0 || (tab == 1 && t.isVideo) || (tab == 2 && !t.isVideo)
        val searchOk = query.isBlank() || t.name.contains(query, ignoreCase = true)
        tabOk && searchOk
    }
    val ordered: List<Int> = if (sortByTitle) {
        filtered.sortedBy { tracks[it].name.lowercase() }
    } else {
        filtered.sortedBy { tracks[it].modified }
    }
    val display = if (newestFirst) ordered.reversed() else ordered

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Column(Modifier.fillMaxSize()) {
            // Header
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("MX Style Player", style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { showSearch = !showSearch }) { Text("Search") }
                    TextButton(onClick = { gridView = !gridView }) { Text(if (gridView) "List" else "Grid") }
                    TextButton(onClick = { showSort = true }) { Text("Sort") }
                }
            }

            if (showSearch) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    label = { Text("Search songs and videos") },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
            }

            // Filter chips
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf("All", "Video", "Audio").forEachIndexed { i, label ->
                    FilterChip(
                        selected = tab == i,
                        onClick = { tab = i },
                        label = { Text(label) },
                    )
                }
            }

            // Video preview when a video is playing
            if (nowTrack?.isVideo == true) {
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
            }

            if (tracks.isEmpty()) {
                Text(
                    "Tap + to choose videos or music.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            } else if (display.isEmpty()) {
                Text(
                    "Nothing matches this view.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }

            // Library list or grid
            if (gridView) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                ) {
                    gridItems(display, key = { it }) { i ->
                        val t = tracks[i]
                        val current = i == nowIndex
                        Column(
                            Modifier
                                .padding(6.dp)
                                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp))
                                .clickable { c?.seekTo(i, 0L) }
                                .padding(8.dp),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .background(Color(0xFF2A2A31), RoundedCornerShape(8.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(if (t.isVideo) "▶" else "♪")
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                t.name,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                            TextButton(onClick = { menuIndex = i }) { Text("More") }
                        }
                    }
                }
            } else {
                LazyColumn(Modifier.weight(1f)) {
                    items(display, key = { it }) { i ->
                        val t = tracks[i]
                        val current = i == nowIndex
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { c?.seekTo(i, 0L) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                Modifier
                                    .size(56.dp)
                                    .background(Color(0xFF2A2A31), RoundedCornerShape(8.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(if (t.isVideo) "▶" else "♪")
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    t.name,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    if (t.isVideo) "Video" else "Audio",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(onClick = { menuIndex = i }) { Text("⋮") }
                        }
                    }
                }
            }

            // Mini player
            if (nowTrack != null && c != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(8.dp)
                        .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        nowTrack.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { if (c.isPlaying) c.pause() else c.play() }) {
                        Text(if (isPlaying) "Pause" else "Play")
                    }
                }
            }
        }

        // Add button
        FloatingActionButton(
            onClick = { picker.launch(arrayOf("video/*", "audio/*")) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 88.dp),
        ) { Text("+") }
    }

    // Sort and view sheet
    if (showSort) {
        ModalBottomSheet(onDismissRequest = { showSort = false }) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("View", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !gridView, onClick = { gridView = false }, label = { Text("List") })
                    FilterChip(selected = gridView, onClick = { gridView = true }, label = { Text("Grid") })
                }
                Text("Sort by", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !sortByTitle, onClick = { sortByTitle = false }, label = { Text("Date") })
                    FilterChip(selected = sortByTitle, onClick = { sortByTitle = true }, label = { Text("Title") })
                }
                Text("Order", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !newestFirst, onClick = { newestFirst = false }, label = { Text("Oldest") })
                    FilterChip(selected = newestFirst, onClick = { newestFirst = true }, label = { Text("Newest") })
                }
                TextButton(onClick = { showSort = false }, modifier = Modifier.fillMaxWidth()) { Text("Done") }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // Per-item actions
    menuIndex?.let { idx ->
        val t = tracks.getOrNull(idx)
        if (t != null) {
            ModalBottomSheet(onDismissRequest = { menuIndex = null }) {
                Column(Modifier.padding(16.dp)) {
                    Text(t.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    TextButton(onClick = {
                        controller?.seekTo(idx, 0L)
                        menuIndex = null
                    }) { Text("Play") }
                    TextButton(onClick = {
                        val cc = controller
                        if (cc != null && idx < cc.mediaItemCount) cc.removeMediaItem(idx)
                        tracks = tracks.toMutableList().also { it.removeAt(idx) }
                        menuIndex = null
                    }) { Text("Remove from list") }
                    Spacer(Modifier.height(24.dp))
                }
            }
        } else {
            menuIndex = null
        }
    }
}

private fun toTrack(ctx: Context, uri: Uri): Track {
    val doc = DocumentFile.fromSingleUri(ctx, uri)
    val mime = ctx.contentResolver.getType(uri) ?: doc?.type ?: ""
    return Track(
        uri = uri,
        name = doc?.name ?: uri.lastPathSegment ?: "Media",
        isVideo = mime.startsWith("video/"),
        modified = doc?.lastModified() ?: 0L,
    )
}

private fun enterMiniScreen(activity: ComponentActivity) {
    val params = PictureInPictureParams.Builder()
        .setAspectRatio(Rational(16, 9))
        .build()
    activity.enterPictureInPictureMode(params)
}
