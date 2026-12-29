package com.mxstyle.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors

@Composable
fun rememberController(): MediaController? {
    val ctx = LocalContext.current
    var controller by remember { mutableStateOf<MediaController?>(null) }
    DisposableEffect(Unit) {
        val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
        val future = MediaController.Builder(ctx, token).buildAsync()
        future.addListener(
            { runCatching { controller = future.get() } },
            MoreExecutors.directExecutor(),
        )
        onDispose { MediaController.releaseFuture(future) }
    }
    return controller
}

fun itemOf(uri: Uri, title: String, video: Boolean, subtitle: Uri? = null, vtt: Boolean = false): MediaItem {
    val extras = Bundle()
    if (subtitle != null) {
        extras.putString("subtitle", subtitle.toString())
        extras.putBoolean("vtt", vtt)
    }
    return MediaItem.Builder()
        .setMediaId(uri.toString())
        .setUri(uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setMediaType(
                    if (video) MediaMetadata.MEDIA_TYPE_VIDEO else MediaMetadata.MEDIA_TYPE_MUSIC
                )
                .build()
        )
        .setRequestMetadata(
            MediaItem.RequestMetadata.Builder().setMediaUri(uri).setExtras(extras).build()
        )
        .build()
}

fun MediaController.playList(list: List<Media>, start: Int, resumeAt: Long = 0L) {
    setMediaItems(list.map { itemOf(it.uri, it.name, it.isVideo) }, start, resumeAt)
    prepare()
    play()
}
