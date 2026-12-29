package com.mxstyle.player

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Size
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.session.MediaController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val Blue = Color(0xFF2F80ED)

class MainActivity : ComponentActivity() {
    private var refresh by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = Store(this)
        setContent {
            var dark by remember { mutableStateOf(store.dark) }
            MaterialTheme(
                colorScheme = if (dark) darkColorScheme(primary = Blue)
                else lightColorScheme(primary = Blue, background = Color.White, surface = Color.White)
            ) {
                androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
                Surface(Modifier.fillMaxSize()) {
                    Library(store, refresh) { dark = !dark; store.dark = dark }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh++
    }
}

private val wanted: Array<String> =
    if (Build.VERSION.SDK_INT >= 33) arrayOf(
        Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.READ_MEDIA_AUDIO,
        Manifest.permission.POST_NOTIFICATIONS,
    ) else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)

private fun allowed(ctx: Context) = wanted
    .filter { it != "android.permission.POST_NOTIFICATIONS" }
    .any { ctx.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

private val sorts = listOf("Title", "Date", "Played", "Length", "Size", "Resolution", "Path", "Type")

private fun sortMedia(list: List<Media>, by: Int, desc: Boolean, store: Store): List<Media> {
    val sorted = when (by) {
        0 -> list.sortedBy { it.name.lowercase() }
        1 -> list.sortedBy { it.modified }
        2 -> list.sortedBy { store.playedAt(it.key) }
        3 -> list.sortedBy { it.duration }
        4 -> list.sortedBy { it.size }
        5 -> list.sortedBy { it.height }
        6 -> list.sortedBy { it.path.lowercase() }
        else -> list.sortedBy { it.name.substringAfterLast('.').lowercase() }
    }
    return if (desc) sorted.reversed() else sorted
}

@Composable
private fun Library(store: Store, refresh: Int, onTheme: () -> Unit) {
    val ctx = LocalContext.current
    val c = rememberController()
    var granted by remember { mutableStateOf(allowed(ctx)) }
    var all by remember { mutableStateOf<List<Media>>(emptyList()) }
    var changed by remember { mutableIntStateOf(0) }
    var screen by remember { mutableStateOf("home") } // home, music, me, list
    var listTitle by remember { mutableStateOf("") }
    var listKind by remember { mutableStateOf("") }   // folder, album, artist, playlist, private
    var listKey by remember { mutableStateOf("") }
    var back by remember { mutableStateOf("home") }
    var musicTab by remember { mutableIntStateOf(0) }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var grid by remember { mutableStateOf(false) }
    var filesMode by remember { mutableStateOf(false) }
    var sortBy by remember { mutableIntStateOf(1) }
    var desc by remember { mutableStateOf(true) }
    var showSort by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf<Media?>(null) }
    var dialog by remember { mutableStateOf("") }     // pin, stream, help

    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = allowed(ctx)
    }
    LaunchedEffect(Unit) { if (!allowed(ctx)) ask.launch(wanted) }
    LaunchedEffect(refresh, granted) {
        granted = allowed(ctx)
        if (granted) all = withContext(Dispatchers.IO) { scanMedia(ctx) }
    }

    val hidden = remember(changed) { store.hidden() }
    val lists = remember(changed) { store.playlists() }
    val visible = all.filter { it.key !in hidden }
    val videos = visible.filter { it.isVideo }
    val music = visible.filter { !it.isVideo }

    fun open(list: List<Media>, item: Media) {
        val player = c ?: return
        val start = list.indexOf(item).coerceAtLeast(0)
        player.playList(list, start, if (item.isVideo) store.position(item.key) else 0L)
        if (item.isVideo) ctx.startActivity(Intent(ctx, PlayerActivity::class.java))
    }
    fun show(kind: String, key: String, title: String) {
        back = screen; listKind = kind; listKey = key; listTitle = title; screen = "list"
        searching = false; query = ""
    }
    fun goBack() {
        searching = false; query = ""
        screen = if (screen == "list") back else "home"
    }
    BackHandler(screen != "home" || searching) { goBack() }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        // Top bar
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (screen != "home") IconButton(onClick = { goBack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text(
                when (screen) { "home" -> if (filesMode) "Files" else "Folders"; "music" -> "Music"; "me" -> "Me"; else -> listTitle },
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 8.dp),
            )
            if (screen != "me") {
                IconButton(onClick = { searching = !searching; query = "" }) { Icon(Icons.Filled.Search, "Search") }
                IconButton(onClick = { showSort = true }) { Icon(Icons.Filled.ViewAgenda, "View and sort") }
            }
            if (screen == "home") IconButton(onClick = { screen = "me" }) { Icon(Icons.Filled.ManageAccounts, "Me") }
        }
        if (searching) OutlinedTextField(
            value = query, onValueChange = { query = it }, singleLine = true,
            placeholder = { Text("Search") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        if (!granted) {
            Column(Modifier.padding(24.dp)) {
                Text("Allow access to your videos and music to build the library.")
                Button(onClick = { ask.launch(wanted) }) { Text("Allow access") }
            }
        }

        Box(Modifier.weight(1f)) {
            when (screen) {
                "home" -> Column {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("Music", Icons.Filled.MusicNote) { screen = "music" }
                        Chip("Privacy", Icons.Filled.Lock) { dialog = "pin" }
                        Chip("Stream", Icons.Filled.Language) { dialog = "stream" }
                        Chip("Video playlist", Icons.Filled.PlaylistPlay) { screen = "music"; musicTab = 1 }
                    }
                    if (filesMode || query.isNotBlank()) {
                        MediaList(sortMedia(videos.filter { it.name.contains(query, true) }, sortBy, desc, store), grid, store, { l, m -> open(l, m) }) { menu = it }
                    } else {
                        val folders = videos.groupBy { it.folderPath }.entries.toList()
                        val ordered = if (sortBy == 0) folders.sortedBy { it.value.first().folder.lowercase() }
                        else folders.sortedBy { e -> e.value.maxOf { it.modified } }
                        LazyColumn {
                            items(if (desc) ordered.reversed() else ordered, key = { it.key }) { e ->
                                val fresh = e.value.count { isNew(it, store) }
                                GroupRow(e.value.first().folder, "${e.value.size} videos", fresh) {
                                    show("folder", e.key, e.value.first().folder)
                                }
                            }
                        }
                    }
                }
                "music" -> Column {
                    val tabs = listOf("Tracks", "Playlists", "Albums", "Artists", "Folders")
                    ScrollableTabRow(selectedTabIndex = musicTab, edgePadding = 0.dp) {
                        tabs.forEachIndexed { i, t -> Tab(selected = musicTab == i, onClick = { musicTab = i }, text = { Text(t) }) }
                    }
                    when (musicTab) {
                        0 -> {
                            val shown = sortMedia(music.filter { it.name.contains(query, true) }, sortBy, desc, store)
                            OutlinedButton(
                                onClick = { if (shown.isNotEmpty()) shown.shuffled().let { open(it, it.first()) } },
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            ) { Icon(Icons.Filled.Shuffle, null); Spacer(Modifier.width(8.dp)); Text("Shuffle all") }
                            MediaList(shown, grid, store, { l, m -> open(l, m) }) { menu = it }
                        }
                        1 -> LazyColumn {
                            items(lists.keys.filter { it.contains(query, true) }.sorted()) { name ->
                                GroupRow(name, "${lists[name]?.size ?: 0} items", 0) { show("playlist", name, name) }
                            }
                            if (lists.isEmpty()) item { Text("Open the menu beside a video or song to add it to a playlist.", Modifier.padding(16.dp)) }
                        }
                        else -> {
                            val kind = if (musicTab == 2) "album" else if (musicTab == 3) "artist" else "folder"
                            val groups = music.groupBy { if (musicTab == 2) it.album else if (musicTab == 3) it.artist else it.folderPath }
                            LazyColumn {
                                items(groups.keys.filter { it.contains(query, true) }.sorted()) { key ->
                                    val title = if (musicTab == 4) groups.getValue(key).first().folder else key
                                    GroupRow(title, "${groups.getValue(key).size} songs", 0) { show(kind, key, title) }
                                }
                            }
                        }
                    }
                }
                "list" -> {
                    val items = when (listKind) {
                        "folder" -> visible.filter { it.folderPath == listKey && it.isVideo == (back == "home") }
                        "album" -> music.filter { it.album == listKey }
                        "artist" -> music.filter { it.artist == listKey }
                        "playlist" -> visible.filter { it.key in lists[listKey].orEmpty() }
                        else -> all.filter { it.key in hidden }
                    }
                    Column {
                        if (listKind == "playlist") TextButton(onClick = { store.deletePlaylist(listKey); changed++; goBack() }) { Text("Delete playlist") }
                        MediaList(sortMedia(items.filter { it.name.contains(query, true) }, sortBy, desc, store), grid, store, { l, m -> open(l, m) }) { menu = it }
                    }
                }
                "me" -> Column(Modifier.verticalScroll(rememberScrollState())) {
                    MeRow("Private folder", Icons.Filled.Lock) { dialog = "pin" }
                    MeRow("Playlists", Icons.Filled.PlaylistPlay) { screen = "music"; musicTab = 1 }
                    MeRow("Network stream", Icons.Filled.Language) { dialog = "stream" }
                    MeRow("Media summary and help", Icons.Filled.Info) { dialog = "help" }
                    MeRow("Change theme (light or dark)", Icons.Filled.Palette, onTheme)
                }
            }
            if (screen == "home" && videos.isNotEmpty()) {
                FloatingActionButton(
                    onClick = {
                        val last = videos.maxByOrNull { store.playedAt(it.key) } ?: videos.first()
                        open(videos.filter { it.folderPath == last.folderPath }, last)
                    },
                    shape = CircleShape, containerColor = Blue, contentColor = Color.White,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
                ) { Icon(Icons.Filled.PlayArrow, "Play last video") }
            }
        }
        if (c != null) MiniPlayer(c)
    }

    if (showSort) AlertDialog(
        onDismissRequest = { showSort = false },
        confirmButton = { TextButton(onClick = { showSort = false }) { Text("Done") } },
        title = { Text("View and sort") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("View mode", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!filesMode, { filesMode = false }, { Text("Folders") })
                    FilterChip(filesMode, { filesMode = true }, { Text("Files") })
                }
                Text("Layout", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!grid, { grid = false }, { Text("List") })
                    FilterChip(grid, { grid = true }, { Text("Grid") })
                }
                Text("Sort", fontWeight = FontWeight.Bold)
                sorts.indices.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { i -> FilterChip(sortBy == i, { sortBy = i }, { Text(sorts[i]) }) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!desc, { desc = false }, { Text("Ascending") })
                    FilterChip(desc, { desc = true }, { Text("Descending") })
                }
            }
        },
    )

    menu?.let { m ->
        var name by remember(m) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { menu = null },
            confirmButton = { TextButton(onClick = { menu = null }) { Text("Close") } },
            title = { Text(m.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("${timeText(m.duration)}, ${sizeText(m.size)}\n${m.path}")
                    TextButton(onClick = {
                        val send = Intent(Intent.ACTION_SEND)
                            .setType(if (m.isVideo) "video/*" else "audio/*")
                            .putExtra(Intent.EXTRA_STREAM, m.uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        ctx.startActivity(Intent.createChooser(send, "Share"))
                        menu = null
                    }) { Text("Share") }
                    TextButton(onClick = {
                        if (store.hasPin()) { store.toggleHidden(m.key); changed++; menu = null }
                        else { menu = null; dialog = "pin" }
                    }) { Text(if (m.key in hidden) "Remove from private folder" else "Move to private folder") }
                    lists.keys.forEach { l ->
                        TextButton(onClick = { store.addToPlaylist(l, m.key); changed++; menu = null }) { Text("Add to $l") }
                    }
                    OutlinedTextField(name, { name = it }, label = { Text("New playlist name") }, singleLine = true)
                    TextButton(onClick = {
                        if (name.isNotBlank()) { store.addToPlaylist(name.trim(), m.key); changed++; menu = null }
                    }) { Text("Create and add") }
                }
            },
        )
    }

    if (dialog.isNotEmpty()) {
        var input by remember(dialog) { mutableStateOf("") }
        var error by remember(dialog) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { dialog = "" },
            title = {
                Text(when (dialog) { "pin" -> if (store.hasPin()) "Enter PIN" else "Create a PIN"; "stream" -> "Network stream"; else -> "Media summary" })
            },
            text = {
                Column {
                    if (dialog == "help") {
                        Text("${videos.size} videos, ${music.size} songs, ${sizeText(visible.sumOf { it.size })}\n\nSwipe sideways to seek, left side for brightness, right side for volume. Double tap to skip 10 seconds.\n\nThe private folder hides items in this app only. It does not encrypt them.")
                    } else {
                        OutlinedTextField(
                            input, { input = it }, singleLine = true,
                            label = { Text(if (dialog == "pin") "PIN (4 or more characters)" else "Video link (http or https)") },
                            visualTransformation = if (dialog == "pin") PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                        )
                        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    when (dialog) {
                        "pin" -> {
                            if (input.length < 4) error = "Use at least 4 characters."
                            else if (store.hasPin() && !store.checkPin(input)) error = "Wrong PIN. Try again."
                            else {
                                if (!store.hasPin()) store.setPin(input)
                                dialog = ""; show("private", "", "Private folder")
                            }
                        }
                        "stream" -> {
                            val player = c
                            if (!input.startsWith("https://") && !input.startsWith("http://")) error = "Start the link with https:// or http://"
                            else if (player != null) {
                                val uri = Uri.parse(input.trim())
                                player.setMediaItem(itemOf(uri, uri.lastPathSegment ?: "Stream", true))
                                player.prepare()
                                player.play()
                                dialog = ""
                                ctx.startActivity(Intent(ctx, PlayerActivity::class.java))
                            }
                        }
                        else -> dialog = ""
                    }
                }) { Text(if (dialog == "stream") "Play" else "OK") }
            },
        )
    }
}

private fun isNew(m: Media, store: Store) =
    System.currentTimeMillis() / 1000 - m.modified < 7 * 86400 && store.playedAt(m.key) == 0L

@Composable
private fun Chip(label: String, icon: ImageVector, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceVariant) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun GroupRow(title: String, sub: String, badge: Int, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
        BadgedBox(badge = { if (badge > 0) Badge { Text("$badge") } }) {
            Icon(Icons.Filled.Folder, null, Modifier.size(64.dp), tint = Color(0xFFB8C0CC))
        }
        Column(Modifier.padding(start = 16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun MeRow(label: String, icon: ImageVector, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(20.dp, 16.dp)) {
        Icon(icon, null, tint = Blue)
        Text(label, Modifier.padding(start = 20.dp))
    }
}

@Composable
private fun Thumb(m: Media, modifier: Modifier) {
    val ctx = LocalContext.current
    val image by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, m.key) {
        value = withContext(Dispatchers.IO) {
            if (Build.VERSION.SDK_INT >= 29) runCatching {
                ctx.contentResolver.loadThumbnail(m.uri, Size(320, 200), null).asImageBitmap()
            }.getOrNull() else null
        }
    }
    Box(modifier.clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        val bitmap = image
        if (bitmap != null) Image(bitmap, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(if (m.isVideo) Icons.Filled.PlayArrow else Icons.Filled.MusicNote, null, tint = Color(0xFF9B6BF2))
    }
}

@Composable
private fun MediaList(list: List<Media>, grid: Boolean, store: Store, onPlay: (List<Media>, Media) -> Unit, onMenu: (Media) -> Unit) {
    if (list.isEmpty()) {
        Text("Nothing here yet.", Modifier.padding(16.dp))
    } else if (grid) {
        LazyVerticalGrid(GridCells.Fixed(2), contentPadding = PaddingValues(8.dp)) {
            items(list, key = { it.key }) { m ->
                Column(Modifier.clickable { onPlay(list, m) }.padding(6.dp)) {
                    Thumb(m, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                    Row {
                        Text(m.name, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        IconButton(onClick = { onMenu(m) }) { Icon(Icons.Filled.MoreVert, "More") }
                    }
                }
            }
        }
    } else {
        LazyColumn {
            items(list, key = { it.key }) { m ->
                Row(Modifier.fillMaxWidth().clickable { onPlay(list, m) }.padding(start = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Thumb(m, if (m.isVideo) Modifier.size(104.dp, 64.dp) else Modifier.size(56.dp))
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(m.name, maxLines = 2, overflow = TextOverflow.Ellipsis, color = if (isNew(m, store)) Blue else MaterialTheme.colorScheme.onSurface)
                        Text(
                            if (m.isVideo) "${timeText(m.duration)}  ${sizeText(m.size)}" else m.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                        )
                    }
                    IconButton(onClick = { onMenu(m) }) { Icon(Icons.Filled.MoreVert, "More") }
                }
            }
        }
    }
}

@Composable
private fun MiniPlayer(c: MediaController) {
    val ctx = LocalContext.current
    var title by remember { mutableStateOf<String?>(null) }
    var playing by remember { mutableStateOf(false) }
    var video by remember { mutableStateOf(false) }
    LaunchedEffect(c) {
        while (true) {
            title = if (c.currentMediaItem == null) null else c.mediaMetadata.title?.toString() ?: "Media"
            video = c.mediaMetadata.mediaType == androidx.media3.common.MediaMetadata.MEDIA_TYPE_VIDEO
            playing = c.isPlaying
            delay(500)
        }
    }
    val t = title ?: return
    Surface(
        onClick = { if (video) ctx.startActivity(Intent(ctx, PlayerActivity::class.java)) },
        shape = RoundedCornerShape(50), color = Color(0xFF333333), contentColor = Color.White,
        modifier = Modifier.fillMaxWidth().padding(8.dp),
    ) {
        Row(Modifier.padding(start = 20.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(t, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            IconButton(onClick = { if (c.isPlaying) c.pause() else c.play() }) {
                Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Play or pause")
            }
            IconButton(onClick = { c.seekToNextMediaItem() }) { Icon(Icons.Filled.SkipNext, "Next") }
        }
    }
}
