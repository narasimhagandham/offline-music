package com.example.offlinemusic.ui

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class LyricLine(val timeMs: Long, val text: String)

data class LyricsData(
    val synced: List<LyricLine> = emptyList(),
    val plain: String? = null,
    val source: String = ""
) {
    val isEmpty: Boolean get() = synced.isEmpty() && plain.isNullOrBlank()
}

object LrcParser {
    private val lineRegex = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")

    fun parse(lrc: String): List<LyricLine> {
        if (lrc.isBlank()) return emptyList()
        val result = mutableListOf<LyricLine>()
        lrc.lineSequence().forEach { rawLine ->
            val matches = lineRegex.findAll(rawLine).toList()
            if (matches.isEmpty()) return@forEach
            val lastEnd = matches.last().range.last + 1
            val text = rawLine.substring(lastEnd).trim()
            if (text.isEmpty()) return@forEach
            matches.forEach { m ->
                val min = m.groupValues[1].toLongOrNull() ?: 0L
                val sec = m.groupValues[2].toLongOrNull() ?: 0L
                val fracRaw = m.groupValues[3]
                val ms = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                result += LyricLine(min * 60_000L + sec * 1_000L + ms, text)
            }
        }
        return result.sortedBy { it.timeMs }
    }

    fun activeLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var idx = -1
        for (i in lines.indices) {
            if (lines[i].timeMs <= positionMs) idx = i else break
        }
        return idx
    }

    fun cleanTrackQuery(rawTitle: String): String = rawTitle
        .replace(Regex("""\s*[\(\[](official|lyric|lyrics|audio|video|hd|4k|full song|music video)[^\)\]]*[\)\]]""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s*\|.*$"""), "")
        .trim()
}

class LyricsRepository(
    private val context: Context,
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
) {
    private val cache = ConcurrentHashMap<Long, LyricsData>()
    private val cacheDir = File(context.cacheDir, "lyrics").apply { mkdirs() }

    fun getLyrics(song: Song): LyricsData? {
        cache[song.id]?.let { return it }
        readDiskCache(song.id)?.let {
            cache[song.id] = it
            return it
        }
        if (song.remote == null) {
            readSidecarLrc(song)?.let {
                cache[song.id] = it
                return it
            }
        }
        val remote = fetchFromLrcLib(song)
        if (remote != null && !remote.isEmpty) {
            cache[song.id] = remote
            writeDiskCache(song.id, remote)
        }
        return remote
    }

    @Suppress("DEPRECATION")
    private fun readSidecarLrc(song: Song): LyricsData? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return runCatching {
                val resolver = context.contentResolver
                var displayName = ""
                var relPath = ""
                resolver.query(
                    song.uri,
                    arrayOf(MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.RELATIVE_PATH),
                    null,
                    null,
                    null
                )?.use { c ->
                    if (c.moveToFirst()) {
                        displayName = c.getString(0).orEmpty()
                        relPath = c.getString(1).orEmpty()
                    }
                }
                if (displayName.isBlank()) return null
                val lrcName = displayName.substringBeforeLast('.') + ".lrc"
                val filesUri = MediaStore.Files.getContentUri("external")
                val lrcId = resolver.query(
                    filesUri,
                    arrayOf(MediaStore.Files.FileColumns._ID),
                    "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
                    arrayOf(lrcName, relPath),
                    null
                )?.use { c -> if (c.moveToFirst()) c.getLong(0) else null } ?: return null
                val content = resolver.openInputStream(ContentUris.withAppendedId(filesUri, lrcId))
                    ?.bufferedReader()?.use { it.readText() } ?: return null
                val parsed = LrcParser.parse(content)
                if (parsed.isNotEmpty()) LyricsData(synced = parsed, source = "Local .lrc") else LyricsData(plain = content, source = "Local .lrc")
            }.getOrNull()
        }
        return runCatching {
            val path = context.contentResolver.query(
                song.uri,
                arrayOf(MediaStore.Audio.Media.DATA),
                null,
                null,
                null
            )?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            } ?: return null
            val lrcFile = File(path.substringBeforeLast('.') + ".lrc")
            if (!lrcFile.exists() || !lrcFile.canRead()) return null
            val content = lrcFile.readText()
            val parsed = LrcParser.parse(content)
            if (parsed.isNotEmpty()) LyricsData(synced = parsed, source = "Local .lrc") else LyricsData(plain = content, source = "Local .lrc")
        }.getOrNull()
    }

    private fun fetchFromLrcLib(song: Song): LyricsData? {
        val cleanTitle = LrcParser.cleanTrackQuery(song.title).ifBlank { song.title }
        val cleanArtist = song.artist.takeUnless { it.equals("Unknown Artist", true) }.orEmpty()
        val durationSec = (song.duration / 1000L).coerceAtLeast(0L)

        val directUrl = Uri.Builder()
            .scheme("https")
            .authority("lrclib.net")
            .appendPath("api")
            .appendPath("get")
            .appendQueryParameter("track_name", cleanTitle)
            .apply {
                if (cleanArtist.isNotBlank()) appendQueryParameter("artist_name", cleanArtist)
                if (durationSec > 0) appendQueryParameter("duration", durationSec.toString())
            }
            .build()
            .toString()

        parseLrcLibObject(getJsonObject(directUrl))?.let { return it }

        val searchQuery = listOf(cleanTitle, cleanArtist).filter { it.isNotBlank() }.joinToString(" ")
        val searchUrl = Uri.Builder()
            .scheme("https")
            .authority("lrclib.net")
            .appendPath("api")
            .appendPath("search")
            .appendQueryParameter("q", searchQuery)
            .build()
            .toString()
        val arr = getJsonArray(searchUrl) ?: return null
        for (i in 0 until arr.length()) {
            parseLrcLibObject(arr.optJSONObject(i))?.let { return it }
        }
        return null
    }

    private fun parseLrcLibObject(obj: JSONObject?): LyricsData? {
        if (obj == null) return null
        val syncedRaw = obj.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
        val plainRaw = obj.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
        val synced = syncedRaw?.let { LrcParser.parse(it) }.orEmpty()
        if (synced.isEmpty() && plainRaw.isNullOrBlank()) return null
        return LyricsData(synced = synced, plain = plainRaw, source = "LRCLIB")
    }

    private fun getJsonObject(url: String): JSONObject? = runCatching {
        http.newCall(Request.Builder().url(url).header("User-Agent", "BeatsMusicPlayer/1.0").build()).execute().use { r ->
            if (!r.isSuccessful) return null
            JSONObject(r.body?.string().orEmpty())
        }
    }.getOrNull()

    private fun getJsonArray(url: String): JSONArray? = runCatching {
        http.newCall(Request.Builder().url(url).header("User-Agent", "BeatsMusicPlayer/1.0").build()).execute().use { r ->
            if (!r.isSuccessful) return null
            JSONArray(r.body?.string().orEmpty())
        }
    }.getOrNull()

    private fun readDiskCache(songId: Long): LyricsData? = runCatching {
        val f = File(cacheDir, "$songId.json")
        if (!f.exists()) return null
        val o = JSONObject(f.readText())
        val syncedArr = o.optJSONArray("synced") ?: JSONArray()
        val synced = (0 until syncedArr.length()).mapNotNull { i ->
            val item = syncedArr.optJSONObject(i) ?: return@mapNotNull null
            LyricLine(item.optLong("t"), item.optString("s"))
        }
        val plain = o.optString("plain").takeIf { it.isNotBlank() }
        val src = o.optString("source")
        LyricsData(synced, plain, src).takeUnless { it.isEmpty }
    }.getOrNull()

    private fun writeDiskCache(songId: Long, data: LyricsData) {
        runCatching {
            val arr = JSONArray()
            data.synced.forEach { arr.put(JSONObject().put("t", it.timeMs).put("s", it.text)) }
            val o = JSONObject()
                .put("synced", arr)
                .put("plain", data.plain.orEmpty())
                .put("source", data.source)
            File(cacheDir, "$songId.json").writeText(o.toString())
        }
    }
}
