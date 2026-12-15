package com.example.offlinemusic.ui

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import org.json.JSONArray
import org.json.JSONObject

const val RESOLVE_SCHEME = "beats"
const val RESOLVE_HOST = "resolve"

private const val EXTRA_REMOTE = "beats_remote"
private const val EXTRA_REMOTE_KEY = "beats_remote_key"
private const val EXTRA_REMOTE_URL = "beats_remote_url"
private const val EXTRA_DURATION = "beats_duration"
private const val EXTRA_PUBLISHED = "beats_published"
private const val EXTRA_PUBLISHED_TEXT = "beats_published_text"
private const val EXTRA_FOLDER = "beats_folder"
private const val EXTRA_FROM_FOLLOWING = "beats_from_following"

/** Wrapper model so Coil loads high-resolution embedded art for local audio tracks. */
data class LocalSongArt(val songUri: Uri, val fallbackArtUri: Uri)

// --- DATA MODELS ---
data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val duration: Long,
    val uri: Uri,
    val artUri: Uri,
    val folder: String = "",
    val dateAdded: Long = 0L,
    val isFavorite: Boolean = false,
    val published: Long = 0L,
    val publishedText: String = "",
    val remote: String? = null,
    val remoteKey: String = "",
    val remoteUrl: String? = null
)

fun Song.artworkModel(): Any = when {
    artUri.scheme == "http" || artUri.scheme == "https" || artUri.scheme == "file" -> artUri
    remote == null && uri != Uri.EMPTY -> LocalSongArt(uri, artUri)
    else -> artUri
}

data class DownloadedRecord(
    val songId: Long,
    val mediaId: Long,
    val fileName: String,
    val uriString: String
)

data class Playlist(val id: String, val name: String, val songIds: List<Long>)

data class QueueItem(
    val mediaId: String,
    val title: String,
    val artist: String,
    val art: Uri?,
    val duration: Long = 0L
)

data class SavedQueue(
    val ids: List<Long>,
    val index: Int,
    val position: Long,
    val onlineSongs: List<Song> = emptyList(),
    val fromFollowing: Boolean = false
)

enum class SortOrder(val label: String) {
    TITLE("Title"),
    ARTIST("Artist"),
    DURATION("Longest first"),
    RECENT("Recently added")
}

enum class SongFilter(val label: String) {
    ALL("All"),
    RECENT("Recently played"),
    MOST("Most played")
}

class SongActions(
    val onFavorite: (Song) -> Unit,
    val onPlayNext: (Song) -> Unit,
    val onAddToQueue: (Song) -> Unit,
    val onAddToPlaylist: (Song) -> Unit,
    val onShare: (Song) -> Unit = {},
    val onGoToAlbum: ((String) -> Unit)? = null,
    val onDeleteLocal: ((Song) -> Unit)? = null,
    val onPlayNowAll: (List<Song>) -> Unit = {},
    val onPlayNextAll: (List<Song>) -> Unit = {},
    val onAddAllToQueue: (List<Song>) -> Unit = {}
)

fun buildResolveUri(source: String, key: String, remoteUrl: String? = null, lang: String? = null): Uri =
    Uri.Builder()
        .scheme(RESOLVE_SCHEME)
        .authority(RESOLVE_HOST)
        .appendQueryParameter("source", source)
        .appendQueryParameter("key", key)
        .apply {
            if (!remoteUrl.isNullOrBlank()) appendQueryParameter("url", remoteUrl)
            if (!lang.isNullOrBlank()) appendQueryParameter("lang", lang)
        }
        .build()

fun Song.toMediaItem(langOverride: String? = null, fromFollowing: Boolean = false): MediaItem {
    val playbackUri = when {
        uri != Uri.EMPTY -> uri
        remote != null -> buildResolveUri(remote, remoteKey, remoteUrl, langOverride)
        else -> Uri.EMPTY
    }
    val extras = Bundle().apply {
        remote?.let { putString(EXTRA_REMOTE, it) }
        if (remoteKey.isNotBlank()) putString(EXTRA_REMOTE_KEY, remoteKey)
        remoteUrl?.let { putString(EXTRA_REMOTE_URL, it) }
        putLong(EXTRA_DURATION, duration)
        putLong(EXTRA_PUBLISHED, published)
        if (publishedText.isNotBlank()) putString(EXTRA_PUBLISHED_TEXT, publishedText)
        if (folder.isNotBlank()) putString(EXTRA_FOLDER, folder)
        putBoolean(EXTRA_FROM_FOLLOWING, fromFollowing)
    }
    return MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(playbackUri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setArtworkUri(artUri.takeIf { it != Uri.EMPTY })
                .setExtras(extras)
                .build()
        )
        .build()
}

fun MediaItem.toSongFallback(isFavorite: Boolean = false): Song? {
    val id = mediaId.toLongOrNull() ?: return null
    val meta = mediaMetadata
    val extras = meta.extras
    return Song(
        id = id,
        title = meta.title?.toString()?.ifBlank { "Unknown" } ?: "Unknown",
        artist = meta.artist?.toString().orEmpty(),
        album = meta.albumTitle?.toString().orEmpty(),
        duration = extras?.getLong(EXTRA_DURATION) ?: 0L,
        uri = localConfiguration?.uri ?: Uri.EMPTY,
        artUri = meta.artworkUri ?: Uri.EMPTY,
        folder = extras?.getString(EXTRA_FOLDER).orEmpty(),
        isFavorite = isFavorite,
        published = extras?.getLong(EXTRA_PUBLISHED) ?: 0L,
        publishedText = extras?.getString(EXTRA_PUBLISHED_TEXT).orEmpty(),
        remote = extras?.getString(EXTRA_REMOTE),
        remoteKey = extras?.getString(EXTRA_REMOTE_KEY).orEmpty(),
        remoteUrl = extras?.getString(EXTRA_REMOTE_URL)
    )
}

fun MediaItem.isFromFollowing(): Boolean =
    mediaMetadata.extras?.getBoolean(EXTRA_FROM_FOLLOWING) == true

// --- LOCAL MEDIASTORE SCANNER WITH ALBUM ART ---
class MusicRepository(private val context: Context) {
    fun getLocalSongs(): List<Song> {
        val list = mutableListOf<Song>()
        val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val artBase = Uri.parse("content://media/external/audio/albumart")
        val folderColumn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.RELATIVE_PATH
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Audio.Media.DATA
        }
        val proj = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATE_ADDED,
            folderColumn
        )
        val downloadArt = try {
            JSONObject(
                context.getSharedPreferences("music_prefs", Context.MODE_PRIVATE).getString(DOWNLOAD_ART_KEY, "{}")
            )
        } catch (e: Exception) {
            JSONObject()
        }
        context.contentResolver.query(
            uri, proj, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null,
            "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
        )?.use { c ->
            val idC = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleC = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistC = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumC = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdC = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val durC = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val addedC = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val folderC = c.getColumnIndexOrThrow(folderColumn)
            while (c.moveToNext()) {
                val id = c.getLong(idC)
                val albumId = c.getLong(albumIdC)
                val rawFolder = c.getString(folderC).orEmpty()
                val folder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    rawFolder.trimEnd('/')
                } else {
                    rawFolder.substringBeforeLast('/', "")
                }
                list.add(
                    Song(
                        id = id,
                        title = c.getString(titleC) ?: "Unknown",
                        artist = c.getString(artistC)?.takeUnless { it == "<unknown>" } ?: "Unknown Artist",
                        album = c.getString(albumC) ?: "Unknown Album",
                        duration = c.getLong(durC),
                        uri = ContentUris.withAppendedId(uri, id),
                        artUri = downloadArt.optString(id.toString()).takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
                            ?: ContentUris.withAppendedId(artBase, albumId),
                        folder = folder.ifEmpty { "Unknown folder" },
                        dateAdded = c.getLong(addedC)
                    )
                )
            }
        }
        return list
    }
}

// --- PERSISTENCE: favorites, playlists, play history, downloads, last queue, playback modes ---
class MusicStore(context: Context) {
    private val prefs = context.getSharedPreferences("music_prefs", Context.MODE_PRIVATE)

    fun loadFavorites(): Set<Long> =
        (prefs.getStringSet("favorites", emptySet()) ?: emptySet()).mapNotNull { it.toLongOrNull() }.toSet()

    fun saveFavorites(ids: Set<Long>) {
        prefs.edit().putStringSet("favorites", ids.map { it.toString() }.toSet()).apply()
    }

    fun loadOnlineFavorites(key: String = "online_favorites"): List<Song> {
        val arr = try {
            JSONArray(prefs.getString(key, "[]"))
        } catch (e: Exception) {
            return emptyList()
        }
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val remote = o.optString("remote")
            val songKey = o.optString("key")
            val source = OnlineSource.entries.firstOrNull { it.name == remote } ?: return@mapNotNull null
            if (songKey.isBlank()) return@mapNotNull null
            val art = o.optString("art")
            Song(
                id = onlineSongId(source, songKey),
                title = o.optString("title"),
                artist = o.optString("artist"),
                album = source.label,
                duration = o.optLong("duration"),
                uri = Uri.EMPTY,
                artUri = if (art.isBlank()) Uri.EMPTY else Uri.parse(art),
                published = o.optLong("published"),
                publishedText = o.optString("publishedText"),
                remote = remote,
                remoteKey = songKey,
                remoteUrl = o.optString("url").takeIf { it.isNotBlank() },
                isFavorite = key == "online_favorites"
            )
        }
    }

    fun saveOnlineFavorites(songs: List<Song>, prefKey: String = "online_favorites") {
        val arr = JSONArray()
        songs.forEach {
            arr.put(
                JSONObject()
                    .put("remote", it.remote)
                    .put("key", it.remoteKey)
                    .put("title", it.title)
                    .put("artist", it.artist)
                    .put("duration", it.duration)
                    .put("art", it.artUri.toString())
                    .put("published", it.published)
                    .put("publishedText", it.publishedText)
                    .put("url", it.remoteUrl.orEmpty())
            )
        }
        prefs.edit().putString(prefKey, arr.toString()).apply()
    }

    fun loadOnlineCatalog(): List<Song> = loadOnlineFavorites("online_catalog")

    fun saveOnlineCatalog(songs: List<Song>) {
        saveOnlineFavorites(songs.distinctBy { it.id }.takeLast(500), "online_catalog")
    }

    fun loadDownloadedRecords(): Map<Long, DownloadedRecord> {
        val raw = prefs.getString("downloaded_records", null) ?: return emptyMap()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val songId = o.optLong("songId", 0L)
                if (songId == 0L) return@mapNotNull null
                val rec = DownloadedRecord(
                    songId = songId,
                    mediaId = o.optLong("mediaId", -1L),
                    fileName = o.optString("fileName"),
                    uriString = o.optString("uri")
                )
                songId to rec
            }.toMap()
        }.getOrDefault(emptyMap())
    }

    fun saveDownloadedRecords(records: Map<Long, DownloadedRecord>) {
        val arr = JSONArray()
        records.values.forEach { r ->
            arr.put(
                JSONObject()
                    .put("songId", r.songId)
                    .put("mediaId", r.mediaId)
                    .put("fileName", r.fileName)
                    .put("uri", r.uriString)
            )
        }
        prefs.edit().putString("downloaded_records", arr.toString()).apply()
    }

    fun loadPlaylists(): List<Playlist> {
        val raw = prefs.getString("playlists", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val ids = o.getJSONArray("songs")
                Playlist(o.getString("id"), o.getString("name"), (0 until ids.length()).map { ids.getLong(it) })
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun savePlaylists(list: List<Playlist>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(JSONObject().put("id", p.id).put("name", p.name).put("songs", JSONArray(p.songIds)))
        }
        prefs.edit().putString("playlists", arr.toString()).apply()
    }

    fun loadPlayCounts(): Map<Long, Int> {
        val raw = prefs.getString("play_counts", null) ?: return emptyMap()
        return try {
            val o = JSONObject(raw)
            o.keys().asSequence().mapNotNull { k -> k.toLongOrNull()?.let { it to o.getInt(k) } }.toMap()
        } catch (e: Exception) {
            emptyMap()
        }
    }

    fun savePlayCounts(counts: Map<Long, Int>) {
        val o = JSONObject()
        counts.forEach { (k, v) -> o.put(k.toString(), v) }
        prefs.edit().putString("play_counts", o.toString()).apply()
    }

    fun loadRecents(): List<Long> =
        prefs.getString("recents", "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }

    fun saveRecents(ids: List<Long>) {
        prefs.edit().putString("recents", ids.joinToString(",")).apply()
    }

    fun saveQueue(
        ids: List<Long>,
        index: Int,
        position: Long,
        onlineSongs: List<Song> = emptyList(),
        fromFollowing: Boolean = false
    ) {
        prefs.edit()
            .putString("queue_ids", ids.joinToString(","))
            .putInt("queue_index", index)
            .putLong("queue_position", position)
            .putBoolean("queue_from_following", fromFollowing)
            .apply()
        saveOnlineFavorites(onlineSongs.distinctBy { it.id }, "queue_online_songs")
    }

    fun clearQueue() {
        prefs.edit()
            .remove("queue_ids")
            .remove("queue_index")
            .remove("queue_position")
            .remove("queue_from_following")
            .remove("queue_online_songs")
            .apply()
    }

    fun loadQueue(): SavedQueue? {
        val ids = prefs.getString("queue_ids", "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }
        if (ids.isEmpty()) return null
        val online = loadOnlineFavorites("queue_online_songs")
        return SavedQueue(
            ids,
            prefs.getInt("queue_index", 0),
            prefs.getLong("queue_position", 0L),
            online,
            prefs.getBoolean("queue_from_following", false)
        )
    }

    fun saveShuffle(enabled: Boolean) {
        prefs.edit().putBoolean("shuffle_enabled", enabled).apply()
    }

    fun loadShuffle(): Boolean = prefs.getBoolean("shuffle_enabled", false)

    fun saveRepeatMode(mode: Int) {
        prefs.edit().putInt("repeat_mode", mode).apply()
    }

    fun loadRepeatMode(): Int = prefs.getInt("repeat_mode", Player.REPEAT_MODE_OFF)

    fun loadRecentSearches(): List<String> {
        val raw = prefs.getString("recent_searches", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
        }.getOrDefault(emptyList())
    }

    fun saveRecentSearches(queries: List<String>) {
        prefs.edit().putString("recent_searches", JSONArray(queries.take(10)).toString()).apply()
    }

    fun isAutoRestoreChecked(): Boolean = prefs.getBoolean("auto_restore_checked", false)

    fun setAutoRestoreChecked(checked: Boolean) {
        prefs.edit().putBoolean("auto_restore_checked", checked).apply()
    }

    fun loadLastAutoBackupAt(): Long = prefs.getLong("last_auto_backup_at", 0L)

    fun saveLastAutoBackupAt(timestampMs: Long) {
        prefs.edit().putLong("last_auto_backup_at", timestampMs).apply()
    }
}
