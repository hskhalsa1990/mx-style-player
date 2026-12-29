package com.mxstyle.player

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

data class Media(
    val uri: Uri,
    val name: String,
    val isVideo: Boolean,
    val duration: Long,
    val size: Long,
    val modified: Long,
    val path: String,
    val artist: String,
    val album: String,
    val height: Int,
) {
    val folderPath: String get() = path.substringBeforeLast('/', "")
    val folder: String get() = folderPath.substringAfterLast('/').ifBlank { "Storage" }
    val key: String get() = uri.toString()
}

fun scanMedia(ctx: Context): List<Media> = query(ctx, true) + query(ctx, false)

private fun query(ctx: Context, video: Boolean): List<Media> {
    val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    val columns = mutableListOf("_id", "_display_name", "duration", "_size", "date_modified", "_data")
    if (video) columns.add("height") else columns.addAll(listOf("artist", "album"))
    val out = mutableListOf<Media>()
    runCatching {
        ctx.contentResolver.query(base, columns.toTypedArray(), null, null, null)?.use { c ->
            fun text(col: String): String {
                val i = c.getColumnIndex(col)
                return if (i < 0) "" else c.getString(i) ?: ""
            }
            fun num(col: String): Long {
                val i = c.getColumnIndex(col)
                return if (i < 0) 0L else c.getLong(i)
            }
            while (c.moveToNext()) {
                out.add(
                    Media(
                        uri = ContentUris.withAppendedId(base, num("_id")),
                        name = text("_display_name"),
                        isVideo = video,
                        duration = num("duration"),
                        size = num("_size"),
                        modified = num("date_modified"),
                        path = text("_data"),
                        artist = text("artist").ifBlank { "Unknown" },
                        album = text("album").ifBlank { "Unknown" },
                        height = num("height").toInt(),
                    )
                )
            }
        }
    }
    return out
}

/** Small settings store: resume positions, private list, playlists and theme. */
class Store(ctx: Context) {
    private val p = ctx.getSharedPreferences("player", Context.MODE_PRIVATE)

    var dark: Boolean
        get() = p.getBoolean("dark", false)
        set(v) = p.edit().putBoolean("dark", v).apply()

    fun position(key: String): Long = p.getLong("pos:$key", 0L)
    fun playedAt(key: String): Long = p.getLong("at:$key", 0L)
    fun savePosition(key: String, pos: Long) {
        p.edit().putLong("pos:$key", pos).putLong("at:$key", System.currentTimeMillis()).apply()
    }

    fun hidden(): Set<String> = p.getStringSet("private", emptySet()).orEmpty().toSet()
    fun toggleHidden(key: String) {
        val now = hidden()
        p.edit().putStringSet("private", if (key in now) now - key else now + key).apply()
    }

    fun hasPin(): Boolean = p.contains("pin")
    fun setPin(pin: String) = p.edit().putString("pin", hash(pin)).apply()
    fun checkPin(pin: String): Boolean = p.getString("pin", null) == hash(pin)
    private fun hash(s: String) = MessageDigest.getInstance("SHA-256")
        .digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    fun playlists(): Map<String, List<String>> {
        val json = JSONObject(p.getString("lists", "{}") ?: "{}")
        return json.keys().asSequence().associateWith { name ->
            val a = json.getJSONArray(name)
            List(a.length()) { a.getString(it) }
        }
    }

    fun addToPlaylist(name: String, key: String) {
        val json = JSONObject(p.getString("lists", "{}") ?: "{}")
        val a = json.optJSONArray(name) ?: JSONArray()
        if ((0 until a.length()).none { a.getString(it) == key }) a.put(key)
        json.put(name, a)
        p.edit().putString("lists", json.toString()).apply()
    }

    fun deletePlaylist(name: String) {
        val json = JSONObject(p.getString("lists", "{}") ?: "{}")
        json.remove(name)
        p.edit().putString("lists", json.toString()).apply()
    }
}

fun timeText(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60)
    else "%02d:%02d".format(s / 60, s % 60)
}

fun sizeText(bytes: Long): String =
    if (bytes >= 1L shl 30) "%.1f GB".format(bytes / (1L shl 30).toDouble())
    else "%.1f MB".format(bytes / (1L shl 20).toDouble())
