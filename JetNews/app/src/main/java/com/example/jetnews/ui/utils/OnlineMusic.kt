package com.example.jetnews.ui

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.util.concurrent.TimeUnit

enum class OnlineSource(val label: String) {
    YouTube("YouTube"),
    YouTubeMusic("YouTube Music"),
    JioSaavn("JioSaavn")
}

enum class OnlineKind { SONG, VIDEO, ALBUM, PLAYLIST, CHANNEL }

data class OnlineItem(
    val source: OnlineSource,
    val kind: OnlineKind,
    val key: String,
    val title: String,
    val subtitle: String,
    val thumbnail: String?,
    val durationSec: Long = 0L,
    val published: Long = 0L,
    val publishedText: String = "",
    val count: Long = 0L,
    val streamUrl: String? = null
) {
    val isTrack get() = kind == OnlineKind.SONG || kind == OnlineKind.VIDEO
}

fun OnlineItem.toSong(): Song = Song(
    id = onlineSongId(source, key),
    title = title,
    artist = subtitle,
    album = source.label,
    duration = durationSec * 1000L,
    uri = Uri.EMPTY,
    artUri = thumbnail?.let { Uri.parse(it) } ?: Uri.EMPTY,
    published = published,
    publishedText = publishedText,
    remote = source.name,
    remoteKey = key,
    remoteUrl = streamUrl
)

// Online tracks get stable negative ids so they never clash with MediaStore ids
fun onlineSongId(source: OnlineSource, key: String): Long =
    -((("${source.name}:$key").hashCode().toLong() and 0x7fffffffL) + 1L)

const val DOWNLOAD_ART_KEY = "download_art"
private const val SAAVN_API = "https://www.jiosaavn.com/api.php"
private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"

private val http: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
}

private class OkHttpDownloader : Downloader() {
    override fun execute(request: Request): Response {
        val method = request.httpMethod()
        val data = request.dataToSend()
        val builder = okhttp3.Request.Builder().url(request.url())
        builder.header("User-Agent", UA)
        request.headers().forEach { (name, values) ->
            builder.removeHeader(name)
            values.forEach { builder.addHeader(name, it) }
        }
        val body = when {
            data != null -> data.toRequestBody()
            method == "POST" -> ByteArray(0).toRequestBody()
            else -> null
        }
        builder.method(method, body)
        http.newCall(builder.build()).execute().use { r ->
            if (r.code == 429) throw ReCaptchaException("Rate limited", request.url())
            return Response(r.code, r.message, r.headers.toMultimap(), r.body?.string(), r.request.url.toString())
        }
    }
}

private object NewPipeInit {
    private var done = false

    @Synchronized
    fun ensure() {
        if (!done) {
            NewPipe.init(OkHttpDownloader())
            done = true
        }
    }
}

class OnlineMusicRepository(private val context: Context) {

    /** Blocking; call from a background dispatcher. */
    fun search(source: OnlineSource, query: String): List<OnlineItem> = when (source) {
        OnlineSource.YouTube -> searchYoutube(
            source, query,
            listOf(
                YoutubeSearchQueryHandlerFactory.VIDEOS to OnlineKind.VIDEO,
                YoutubeSearchQueryHandlerFactory.CHANNELS to OnlineKind.CHANNEL,
                YoutubeSearchQueryHandlerFactory.PLAYLISTS to OnlineKind.PLAYLIST
            )
        )
        OnlineSource.YouTubeMusic -> searchYoutube(
            source, query,
            listOf(
                YoutubeSearchQueryHandlerFactory.MUSIC_SONGS to OnlineKind.SONG,
                YoutubeSearchQueryHandlerFactory.MUSIC_ALBUMS to OnlineKind.ALBUM,
                YoutubeSearchQueryHandlerFactory.MUSIC_PLAYLISTS to OnlineKind.PLAYLIST
            )
        )
        OnlineSource.JioSaavn -> searchSaavn(query)
    }

    /** Latest songs from YouTube Music and JioSaavn, interleaved. Blocking. */
    fun latestSongs(language: String?): List<OnlineItem> {
        val q = if (language.isNullOrBlank()) "latest songs" else "latest $language songs"
        val saavn = try {
            val arr = saavnCall("search.getResults", "n=20&p=1&q=${Uri.encode(q)}").optJSONArray("results")
            if (arr == null) emptyList() else (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.toSaavnTrack() }
        } catch (e: Exception) {
            emptyList()
        }
        val music = try {
            searchYoutube(
                OnlineSource.YouTubeMusic, q,
                listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS to OnlineKind.SONG), limit = 20
            )
        } catch (e: Exception) {
            emptyList()
        }
        if (saavn.isEmpty() && music.isEmpty()) error("No results")
        return (0 until maxOf(saavn.size, music.size)).flatMap { listOfNotNull(music.getOrNull(it), saavn.getOrNull(it)) }
    }

    /** Top 20 tracks for a language: JioSaavn first, YouTube Music as fallback. Blocking. */
    fun topSongs(language: String): List<OnlineItem> {
        val saavn = try {
            val arr = saavnCall("search.getResults", "n=20&p=1&q=${Uri.encode("top $language songs")}")
                .optJSONArray("results")
            if (arr == null) emptyList() else (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.toSaavnTrack() }
        } catch (e: Exception) {
            emptyList()
        }
        if (saavn.isNotEmpty()) return saavn.take(20)
        return searchYoutube(
            OnlineSource.YouTubeMusic, "top $language songs",
            listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS to OnlineKind.SONG), limit = 20
        )
    }

    /** New songs released this week for a language. Blocking. */
    fun weeklySongs(language: String): List<OnlineItem> = searchYoutube(
        OnlineSource.YouTube, "new $language songs this week",
        listOf(YoutubeSearchQueryHandlerFactory.VIDEOS to OnlineKind.VIDEO), limit = 20
    )

    /** Latest videos of a followed channel. Blocking. */
    fun channelVideos(channel: FollowedChannel): List<OnlineItem> = browse(
        OnlineItem(OnlineSource.YouTube, OnlineKind.CHANNEL, channel.url, channel.name, "", channel.thumbnail)
    )

    /** Tracks inside a channel, album or playlist. Blocking. */
    fun browse(item: OnlineItem): List<OnlineItem> {
        if (item.source == OnlineSource.JioSaavn) return saavnAlbumTracks(item.key)
        NewPipeInit.ensure()
        val service = ServiceList.YouTube
        val trackKind = if (item.source == OnlineSource.YouTubeMusic) OnlineKind.SONG else OnlineKind.VIDEO
        val streams: List<StreamInfoItem> = if (item.kind == OnlineKind.CHANNEL) {
            val info = ChannelInfo.getInfo(service, item.key)
            val tab = info.tabs.firstOrNull { ChannelTabs.VIDEOS in it.contentFilters } ?: info.tabs.firstOrNull()
                ?: return emptyList()
            ChannelTabInfo.getInfo(service, tab).relatedItems.filterIsInstance<StreamInfoItem>()
        } else {
            PlaylistInfo.getInfo(service, item.key).relatedItems.filterIsInstance<StreamInfoItem>()
        }
        return streams.map { it.toOnline(item.source, trackKind) }
    }

    /** Direct audio URL for playback. Blocking. YouTube URLs expire, so resolve right before playing. */
    fun resolve(song: Song): String? {
        song.remoteUrl?.let { return it }
        NewPipeInit.ensure()
        val info = StreamInfo.getInfo(ServiceList.YouTube, song.remoteKey)
        val usable = info.audioStreams.filter { it.isUrl }
        val best = usable
            .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
            .sortedWith(compareByDescending<AudioStream> { it.format?.suffix == "m4a" }.thenByDescending { it.averageBitrate })
            .firstOrNull() ?: usable.maxByOrNull { it.averageBitrate }
        return best?.content
    }

    /** Downloaded files carry no embedded art, so remember the thumbnail URL per MediaStore id. */
    private fun saveDownloadArt(mediaId: Long, art: String) {
        val prefs = context.getSharedPreferences("music_prefs", Context.MODE_PRIVATE)
        val map = try {
            org.json.JSONObject(prefs.getString(DOWNLOAD_ART_KEY, "{}"))
        } catch (e: Exception) {
            org.json.JSONObject()
        }
        prefs.edit().putString(DOWNLOAD_ART_KEY, map.put(mediaId.toString(), art).toString()).apply()
    }

    /** Saves the track to Music/OfflineMusic. Blocking. */
    fun download(song: Song): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val url = resolve(song) ?: return false
        val name = song.title.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(80)
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, "$name.m4a")
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
            put(MediaStore.Audio.Media.TITLE, song.title)
            put(MediaStore.Audio.Media.ARTIST, song.artist)
            put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/OfflineMusic")
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val target = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        return try {
            http.newCall(okhttp3.Request.Builder().url(url).header("User-Agent", UA).build()).execute().use { r ->
                val body = r.body ?: error("empty body")
                resolver.openOutputStream(target)!!.use { out -> body.byteStream().copyTo(out) }
            }
            resolver.update(target, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            song.artUri.takeIf { it != Uri.EMPTY }?.let { saveDownloadArt(ContentUris.parseId(target), it.toString()) }
            true
        } catch (e: Exception) {
            resolver.delete(target, null, null)
            false
        }
    }

    private fun searchYoutube(
        source: OnlineSource,
        query: String,
        filters: List<Pair<String, OnlineKind>>,
        limit: Int = 15
    ): List<OnlineItem> {
        NewPipeInit.ensure()
        val service = ServiceList.YouTube
        val out = mutableListOf<OnlineItem>()
        var firstError: Exception? = null
        for ((filter, kind) in filters) {
            try {
                val handler = service.searchQHFactory.fromQuery(query, listOf(filter), "")
                val items = SearchInfo.getInfo(service, handler).relatedItems.take(limit)
                items.forEach { item ->
                    when (item) {
                        is StreamInfoItem -> out += item.toOnline(source, kind)
                        is PlaylistInfoItem -> out += OnlineItem(
                            source, if (kind == OnlineKind.ALBUM) OnlineKind.ALBUM else OnlineKind.PLAYLIST,
                            item.url, item.name, item.uploaderName.orEmpty(),
                            item.thumbnails.firstOrNull()?.url, count = item.streamCount
                        )
                        is ChannelInfoItem -> out += OnlineItem(
                            source, OnlineKind.CHANNEL, item.url, item.name,
                            if (item.subscriberCount >= 0) "${item.subscriberCount} subscribers" else "Channel",
                            item.thumbnails.firstOrNull()?.url
                        )
                        else -> Unit
                    }
                }
            } catch (e: Exception) {
                if (firstError == null) firstError = e
            }
        }
        if (out.isEmpty() && firstError != null) throw firstError
        return out
    }

    private fun StreamInfoItem.toOnline(source: OnlineSource, kind: OnlineKind) = OnlineItem(
        source = source,
        kind = kind,
        key = url,
        title = name,
        subtitle = uploaderName.orEmpty(),
        thumbnail = thumbnails.firstOrNull()?.url,
        durationSec = duration.coerceAtLeast(0L),
        published = uploadDate?.offsetDateTime()?.toInstant()?.toEpochMilli() ?: 0L,
        publishedText = textualUploadDate.orEmpty()
    )

    private fun searchSaavn(query: String): List<OnlineItem> {
        val q = Uri.encode(query)
        val out = mutableListOf<OnlineItem>()
        val songs = saavnCall("search.getResults", "n=20&p=1&q=$q").optJSONArray("results")
        if (songs != null) {
            for (i in 0 until songs.length()) songs.optJSONObject(i)?.toSaavnTrack()?.let { out += it }
        }
        try {
            val albums = saavnCall("search.getAlbumResults", "n=10&p=1&q=$q").optJSONArray("results")
            if (albums != null) {
                for (i in 0 until albums.length()) {
                    val a = albums.optJSONObject(i) ?: continue
                    val id = a.optString("id")
                    if (id.isBlank()) continue
                    out += OnlineItem(
                        OnlineSource.JioSaavn, OnlineKind.ALBUM, id, a.optString("title").unescape(),
                        a.optString("subtitle").unescape().ifBlank { a.optString("year") }, a.saavnImage()
                    )
                }
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun saavnAlbumTracks(id: String): List<OnlineItem> {
        val json = saavnCall("content.getAlbumDetails", "albumid=${Uri.encode(id)}")
        val songs = json.optJSONArray("list") ?: json.optJSONArray("songs") ?: return emptyList()
        return (0 until songs.length()).mapNotNull { songs.optJSONObject(it)?.toSaavnTrack() }
    }

    // Calls JioSaavn's own web endpoint directly, so no third-party gateway is needed
    private fun saavnCall(call: String, params: String): JSONObject =
        getJson("$SAAVN_API?__call=$call&_format=json&_marker=0&api_version=4&ctx=web6dot0&$params")

    private fun getJson(url: String): JSONObject {
        http.newCall(okhttp3.Request.Builder().url(url).header("User-Agent", UA).build()).execute().use { r ->
            if (!r.isSuccessful) error("HTTP ${r.code}")
            return JSONObject(r.body?.string().orEmpty())
        }
    }

    private fun JSONObject.saavnImage(): String? =
        optString("image").takeIf { it.isNotBlank() }?.replace("150x150", "500x500")?.replace("50x50", "500x500")

    private fun decryptSaavnUrl(encrypted: String): String? = try {
        val cipher = javax.crypto.Cipher.getInstance("DES/ECB/PKCS5Padding")
        cipher.init(
            javax.crypto.Cipher.DECRYPT_MODE,
            javax.crypto.spec.SecretKeySpec("38346591".toByteArray(), "DES")
        )
        String(cipher.doFinal(android.util.Base64.decode(encrypted, android.util.Base64.DEFAULT)))
            .replace("http://", "https://")
            .replace("_96.mp4", "_160.mp4")
    } catch (e: Exception) {
        null
    }

    private fun JSONObject.toSaavnTrack(): OnlineItem? {
        val id = optString("id")
        if (id.isBlank()) return null
        val more = optJSONObject("more_info") ?: return null
        val url = decryptSaavnUrl(more.optString("encrypted_media_url")) ?: return null
        val artists = more.optJSONObject("artistMap")?.optJSONArray("primary_artists")?.let { a ->
            (0 until a.length()).joinToString(", ") { a.getJSONObject(it).optString("name") }
        }.orEmpty()
        return OnlineItem(
            OnlineSource.JioSaavn, OnlineKind.SONG, id,
            optString("title").unescape(),
            artists.ifBlank { optString("subtitle") }.unescape(),
            saavnImage(),
            durationSec = more.optString("duration").toLongOrNull() ?: 0L,
            publishedText = more.optString("release_date").takeIf { it != "null" }.orEmpty(),
            streamUrl = url
        )
    }

    private fun String.unescape() =
        replace("&quot;", "\"").replace("&amp;", "&").replace("&#039;", "'").replace("&lt;", "<").replace("&gt;", ">")
}
