package com.example.offlinemusic.ui

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.schabi.newpipe.extractor.Image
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
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.File
import java.util.concurrent.ConcurrentHashMap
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

data class AudioTrackOption(
    val code: String,
    val label: String,
    val isOriginal: Boolean = false
)

data class ResolvedStream(
    val url: String,
    val extension: String = "m4a",
    val mimeType: String = "audio/mp4"
)

sealed interface DownloadOutcome {
    data class Saved(val message: String, val record: DownloadedRecord) : DownloadOutcome
    data class AlreadyExists(val message: String, val record: DownloadedRecord) : DownloadOutcome
    data class Failed(val reason: String) : DownloadOutcome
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

fun unescapeHtml(input: String): String =
    input.replace("&quot;", "\"")
        .replace("&amp;", "&")
        .replace("&#039;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")

fun applySaavnQuality(url: String, quality: AudioQuality): String =
    url.replace(Regex("_(96|160|320)\\.mp4"), quality.saavnSuffix)

fun upgradeThumbUrl(url: String): String = url
    .replace(Regex("""=w\d+-h\d+[^&\s]*"""), "=w544-h544-l90-rj")
    .replace(Regex("""=s\d+(-[a-zA-Z0-9-]+)?$"""), "=s544")

fun normalizeTrackDedupKey(title: String): String =
    title.lowercase()
        .replace(Regex("""\([^)]*\)|\[[^\]]*]"""), "")
        .replace(Regex("""\bfeat\.?.*$|\bft\.?.*$"""), "")
        .replace(Regex("[^a-z0-9]"), "")
        .ifBlank { title.lowercase().trim() }

const val DOWNLOAD_ART_KEY = "download_art"
const val ONLINE_USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"
private const val SAAVN_API = "https://www.jiosaavn.com/api.php"
private const val STREAM_CACHE_TTL_MS = 30 * 60 * 1000L
private const val CHARTS_CACHE_TTL_MS = 10 * 60 * 1000L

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
        builder.header("User-Agent", ONLINE_USER_AGENT)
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
    private data class CachedAudioStreams(val streams: List<AudioStream>, val cachedAtMs: Long)
    private data class CachedCharts(val items: List<OnlineItem>, val cachedAtMs: Long)

    val httpClient: OkHttpClient get() = http

    private val audioStreamsCache = ConcurrentHashMap<String, CachedAudioStreams>()
    private val chartsCache = ConcurrentHashMap<String, CachedCharts>()

    fun evictStreamCache(source: String?, key: String?) {
        if (key != null) {
            audioStreamsCache.remove(key)
        }
    }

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

    /** Latest songs from JioSaavn new albums/singles, falling back to YouTube Music when regional results are scarce. Blocking. */
    fun latestSongs(language: String?): List<OnlineItem> {
        val langParam = language?.lowercase()?.takeIf { it.isNotBlank() }
        val saavnNewReleases = runCatching {
            val params = buildString {
                append("type=new_albums&p=1&n=20")
                if (langParam != null) append("&language=${Uri.encode(langParam)}&entity_language=${Uri.encode(langParam)}")
            }
            val arr = saavnCallArrayOrData("content.getAlbums", params, language = langParam)
            val tracks = mutableListOf<OnlineItem>()
            val albumIds = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val itemLang = obj.optString("language")
                if (langParam != null && !itemLang.equals(langParam, ignoreCase = true)) {
                    continue
                }
                val type = obj.optString("type")
                if (type.equals("song", ignoreCase = true)) {
                    obj.toSaavnTrack(langParam, strictLang = langParam != null)?.let { tracks += it }
                } else {
                    val id = obj.optString("id").takeIf { it.isNotBlank() }
                    if (id != null && albumIds.size < 6) albumIds += id
                }
            }
            albumIds.forEach { id ->
                tracks += runCatching { saavnAlbumTracks(id, expectedLang = langParam).take(4) }.getOrDefault(emptyList())
            }
            tracks.distinctBy { "${it.source}:${it.key}" }
        }.getOrDefault(emptyList())
        val saavn = saavnNewReleases.ifEmpty {
            val q = if (language.isNullOrBlank()) "new release songs" else "new release $language album songs"
            runCatching {
                val arr = saavnCall("search.getResults", "n=25&p=1&q=${Uri.encode(q)}", language = langParam).optJSONArray("results")
                if (arr == null) emptyList() else (0 until arr.length()).mapNotNull {
                    arr.optJSONObject(it)?.toSaavnTrack(langParam, strictLang = langParam != null)
                }
            }.getOrDefault(emptyList())
        }
        val needYtFallback = langParam == null || saavn.size < 10
        val music = if (needYtFallback) {
            val ytQuery = if (language.isNullOrBlank()) "new release songs 2026" else "new $language album release songs"
            runCatching {
                searchYoutube(
                    OnlineSource.YouTubeMusic, ytQuery,
                    listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS to OnlineKind.SONG), limit = 20
                )
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        val combined = if (music.isEmpty()) {
            saavn.distinctBy { "${it.source}:${it.key}" }
        } else {
            (0 until maxOf(saavn.size, music.size))
                .flatMap { listOfNotNull(saavn.getOrNull(it), music.getOrNull(it)) }
                .distinctBy { "${it.source}:${it.key}" }
        }
        if (combined.isEmpty()) error("No results")
        return combined.take(25)
    }

    /** Top 20 tracks for a language from JioSaavn charts/Top-50 playlists, falling back to YouTube Music if needed. Blocking. */
    fun topSongs(language: String?): List<OnlineItem> {
        val langParam = language?.lowercase()?.takeIf { it.isNotBlank() }
        val charts = getSaavnChartsCached(langParam)
        val saavnChartTracks = runCatching {
            val matchedChart = if (!language.isNullOrBlank()) {
                charts.firstOrNull {
                    it.title.contains(language, ignoreCase = true) && it.title.contains("Top 50", ignoreCase = true)
                } ?: charts.firstOrNull { it.title.contains(language, ignoreCase = true) }
            } else {
                charts.firstOrNull {
                    it.title.contains("Top 50", ignoreCase = true) ||
                        it.title.contains("Superhits", ignoreCase = true)
                } ?: charts.firstOrNull()
            }
            val playlistId = matchedChart?.key ?: run {
                val q = if (language.isNullOrBlank()) "India Superhits Top 50" else "$language Top 50"
                val arr = saavnCall("search.getPlaylistResults", "n=5&p=1&q=${Uri.encode(q)}", language = langParam).optJSONArray("results")
                arr?.optJSONObject(0)?.let { it.optString("id").ifBlank { it.optString("listid") } }?.takeIf { it.isNotBlank() }
            }
            if (playlistId != null) saavnPlaylistTracks(playlistId, expectedLang = langParam).take(25) else emptyList()
        }.getOrDefault(emptyList())

        val saavn = saavnChartTracks.ifEmpty {
            val q = if (language.isNullOrBlank()) "top trending songs" else "superhit $language songs"
            runCatching {
                val arr = saavnCall("search.getResults", "n=25&p=1&q=${Uri.encode(q)}", language = langParam).optJSONArray("results")
                if (arr == null) emptyList() else (0 until arr.length()).mapNotNull {
                    arr.optJSONObject(it)?.toSaavnTrack(langParam, strictLang = langParam != null)
                }
            }.getOrDefault(emptyList())
        }

        val needYtFallback = langParam == null || saavn.size < 10
        val music = if (needYtFallback) {
            val musicPlaylistTracks = runCatching {
                val q = if (language.isNullOrBlank()) "Top 20 global music hits" else "$language top hits playlist"
                val playlists = searchYoutube(
                    OnlineSource.YouTubeMusic, q,
                    listOf(YoutubeSearchQueryHandlerFactory.MUSIC_PLAYLISTS to OnlineKind.PLAYLIST), limit = 3
                )
                val firstPlaylist = playlists.firstOrNull()
                if (firstPlaylist != null) browse(firstPlaylist).take(15) else emptyList()
            }.getOrDefault(emptyList())

            musicPlaylistTracks.ifEmpty {
                val q = if (language.isNullOrBlank()) "top trending songs" else "top $language songs"
                runCatching {
                    searchYoutube(
                        OnlineSource.YouTubeMusic, q,
                        listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS to OnlineKind.SONG), limit = 20
                    )
                }.getOrDefault(emptyList())
            }
        } else {
            emptyList()
        }

        val combined = if (music.isEmpty()) {
            saavn.distinctBy { "${it.source}:${it.key}" }
        } else {
            (0 until maxOf(saavn.size, music.size))
                .flatMap { listOfNotNull(saavn.getOrNull(it), music.getOrNull(it)) }
                .distinctBy { "${it.source}:${it.key}" }
        }
        if (combined.isEmpty()) error("No results")
        return combined.take(25)
    }

    /** Trending songs this week from JioSaavn trending endpoint, falling back to YouTube Music if needed. Blocking. */
    fun weeklySongs(language: String?): List<OnlineItem> {
        val langParam = language?.lowercase()?.takeIf { it.isNotBlank() }
        val saavnTrending = runCatching {
            val params = buildString {
                if (langParam != null) {
                    append("entity_type=song&entity_language=${Uri.encode(langParam)}")
                } else {
                    append("type=songs")
                }
            }
            val arr = saavnCallArrayOrData("content.getTrending", params, language = langParam)
            (0 until arr.length()).mapNotNull {
                arr.optJSONObject(it)?.toSaavnTrack(langParam, strictLang = langParam != null)
            }
        }.getOrDefault(emptyList())

        val saavn = saavnTrending.ifEmpty {
            val q = if (language.isNullOrBlank()) "trending weekly hits" else "weekly top $language"
            runCatching {
                val pArr = saavnCall("search.getPlaylistResults", "n=5&p=1&q=${Uri.encode(q)}", language = langParam).optJSONArray("results")
                val pid = pArr?.optJSONObject(0)?.let { it.optString("id").ifBlank { it.optString("listid") } }
                if (!pid.isNullOrBlank()) saavnPlaylistTracks(pid, expectedLang = langParam).take(25) else emptyList()
            }.getOrDefault(emptyList())
        }

        val needYtFallback = langParam == null || saavn.size < 10
        val music = if (needYtFallback) {
            val ytQuery = if (language.isNullOrBlank()) "viral trending songs this week" else "trending $language viral songs"
            runCatching {
                searchYoutube(
                    OnlineSource.YouTubeMusic, ytQuery,
                    listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS to OnlineKind.SONG), limit = 25
                )
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        val combined = if (music.isEmpty()) {
            saavn.distinctBy { "${it.source}:${it.key}" }
        } else {
            (0 until maxOf(saavn.size, music.size))
                .flatMap { listOfNotNull(saavn.getOrNull(it), music.getOrNull(it)) }
                .distinctBy { "${it.source}:${it.key}" }
        }
        if (combined.isEmpty()) error("No results")
        return combined.take(25)
    }

    private fun getSaavnChartsCached(language: String? = null): List<OnlineItem> {
        val cacheKey = language.orEmpty()
        val now = System.currentTimeMillis()
        chartsCache[cacheKey]?.let { cached ->
            if (cached.items.isNotEmpty() && now - cached.cachedAtMs < CHARTS_CACHE_TTL_MS) return cached.items
        }
        val fetched = runCatching {
            val arr = saavnCallArrayOrData("content.getCharts", "", language = language)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id").ifBlank { o.optString("listid") }
                if (id.isBlank()) return@mapNotNull null
                val title = unescapeHtml(o.optString("title").ifBlank { o.optString("listname") })
                if (title.isBlank()) return@mapNotNull null
                if (!language.isNullOrBlank()) {
                    val itemLang = o.optString("language")
                    val langMatch = itemLang.equals(language, ignoreCase = true) ||
                        title.contains(language, ignoreCase = true)
                    if (!langMatch) return@mapNotNull null
                }
                OnlineItem(
                    source = OnlineSource.JioSaavn,
                    kind = OnlineKind.PLAYLIST,
                    key = id,
                    title = title,
                    subtitle = unescapeHtml(o.optString("subtitle")).ifBlank { "JioSaavn Chart" },
                    thumbnail = o.saavnImage(),
                    count = o.optLong("count", 0L)
                )
            }
        }.getOrDefault(emptyList())
        if (fetched.isNotEmpty()) {
            chartsCache[cacheKey] = CachedCharts(fetched, now)
        }
        return fetched
    }

    /** Charts & featured playlists from JioSaavn (filtered by language), falling back to YouTube Music if scarce. Blocking. */
    fun discoverPlaylistsAndCharts(language: String?): List<OnlineItem> {
        val langParam = language?.lowercase()?.takeIf { it.isNotBlank() }
        val saavnCharts = getSaavnChartsCached(langParam)
        val langQuery = if (language.isNullOrBlank()) "top hits playlists" else "$language top playlists"
        val saavnPlaylists = try {
            val arr = saavnCall("search.getPlaylistResults", "n=12&p=1&q=${Uri.encode(langQuery)}", language = langParam)
                .optJSONArray("results")
            if (arr == null) emptyList() else (0 until arr.length()).mapNotNull { i ->
                val p = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = p.optString("id").ifBlank { p.optString("listid") }
                if (id.isBlank()) return@mapNotNull null
                val title = unescapeHtml(p.optString("title"))
                if (langParam != null) {
                    val pLang = p.optString("language")
                    val langMatch = pLang.equals(langParam, ignoreCase = true) ||
                        title.contains(langParam, ignoreCase = true)
                    if (!langMatch) return@mapNotNull null
                }
                OnlineItem(
                    source = OnlineSource.JioSaavn,
                    kind = OnlineKind.PLAYLIST,
                    key = id,
                    title = title,
                    subtitle = unescapeHtml(p.optString("subtitle")).ifBlank { "JioSaavn" },
                    thumbnail = p.saavnImage()
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
        val needYtFallback = langParam == null || (saavnCharts.size + saavnPlaylists.size) < 6
        val ytMusicPlaylists = if (needYtFallback) {
            try {
                searchYoutube(
                    OnlineSource.YouTubeMusic,
                    if (language.isNullOrBlank()) "top music hits" else "$language top hits",
                    listOf(YoutubeSearchQueryHandlerFactory.MUSIC_PLAYLISTS to OnlineKind.PLAYLIST),
                    limit = 10
                )
            } catch (_: Exception) {
                emptyList()
            }
        } else {
            emptyList()
        }
        return (saavnCharts + saavnPlaylists + ytMusicPlaylists)
            .distinctBy { "${it.source}:${it.key}" }
            .take(24)
    }

    /** Latest videos of a followed channel. Blocking. */
    fun channelVideos(channel: FollowedChannel): List<OnlineItem> = browse(
        OnlineItem(OnlineSource.YouTube, OnlineKind.CHANNEL, channel.url, channel.name, "", channel.thumbnail)
    )

    /** Tracks inside a channel, album or playlist. Blocking. */
    fun browse(item: OnlineItem): List<OnlineItem> {
        if (item.source == OnlineSource.JioSaavn) {
            return if (item.kind == OnlineKind.PLAYLIST) saavnPlaylistTracks(item.key) else saavnAlbumTracks(item.key)
        }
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

    private fun getCachedOrFetchAudioStreams(key: String): List<AudioStream> {
        val now = System.currentTimeMillis()
        audioStreamsCache[key]?.let { cached ->
            if (now - cached.cachedAtMs < STREAM_CACHE_TTL_MS) return cached.streams
        }
        NewPipeInit.ensure()
        val streams = StreamInfo.getInfo(ServiceList.YouTube, key).audioStreams.filter { it.isUrl }
        audioStreamsCache[key] = CachedAudioStreams(streams, now)
        return streams
    }

    /** Returns available audio track languages for a YouTube / YouTube Music track. */
    fun getAudioTracks(sourceName: String?, key: String?): List<AudioTrackOption> {
        if (sourceName != OnlineSource.YouTube.name && sourceName != OnlineSource.YouTubeMusic.name) return emptyList()
        val safeKey = key?.takeIf { it.isNotBlank() } ?: return emptyList()
        val streams = runCatching { getCachedOrFetchAudioStreams(safeKey) }.getOrDefault(emptyList())
        val map = linkedMapOf<String, AudioTrackOption>()
        streams
            .filter { it.audioTrackType != AudioTrackType.DESCRIPTIVE }
            .forEach { s ->
                val loc = s.audioLocale ?: return@forEach
                val code = loc.language.lowercase()
                if (code.isBlank()) return@forEach
                val isOrig = s.audioTrackType == AudioTrackType.ORIGINAL
                val rawLabel = s.audioTrackName?.takeIf { it.isNotBlank() }
                    ?: audioLanguageLabel(code) + if (isOrig) " (Original)" else ""
                val prev = map[code]
                if (prev == null || (isOrig && !prev.isOriginal)) {
                    map[code] = AudioTrackOption(code, rawLabel, isOrig)
                }
            }
        return map.values.sortedWith(
            compareByDescending<AudioTrackOption> { it.code == "en" }
                .thenByDescending { it.isOriginal }
                .thenBy { it.label }
        )
    }

    /** Direct audio stream for playback or downloading across all sources, honoring [quality] and [preferredLang]. */
    fun resolveStream(
        sourceName: String?,
        key: String?,
        remoteUrl: String? = null,
        quality: AudioQuality = AudioQuality.MEDIUM,
        preferredLang: String = "en"
    ): ResolvedStream? = resolveStreamCandidates(sourceName, key, remoteUrl, quality, preferredLang).firstOrNull()

    private fun resolveStreamCandidates(
        sourceName: String?,
        key: String?,
        remoteUrl: String? = null,
        quality: AudioQuality = AudioQuality.MEDIUM,
        preferredLang: String = "en"
    ): List<ResolvedStream> {
        if (sourceName == OnlineSource.JioSaavn.name) {
            val url = remoteUrl?.takeIf { it.isNotBlank() }?.let { applySaavnQuality(it, quality) }
                ?: key?.takeIf { it.isNotBlank() }?.let { fetchSaavnTrackUrl(it, quality) }
            return listOfNotNull(url?.let { ResolvedStream(it, "m4a", "audio/mp4") })
        }
        val safeKey = key?.takeIf { it.isNotBlank() } ?: return emptyList()
        val usable = getCachedOrFetchAudioStreams(safeKey)
            .filter { it.deliveryMethod != DeliveryMethod.HLS && !it.content.contains(".m3u8", ignoreCase = true) }
        if (usable.isEmpty()) return emptyList()

        val nonDescriptive = usable.filter { it.audioTrackType != AudioTrackType.DESCRIPTIVE }.ifEmpty { usable }
        val langMatched = selectLanguagePool(nonDescriptive, preferredLang)

        val progressive = langMatched.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
        val dash = langMatched.filter { it.deliveryMethod != DeliveryMethod.PROGRESSIVE_HTTP }
        val orderedPool = sortByQuality(progressive, quality) + sortByQuality(dash, quality)
        val fallbackPool = sortByQuality(langMatched.filterNot { it in orderedPool }, quality)

        return (orderedPool + fallbackPool).distinctBy { it.content }.map { best ->
            val ext = best.format?.suffix?.lowercase()?.takeIf { it in setOf("m4a", "webm", "ogg", "mp3") } ?: "m4a"
            val mime = when (ext) {
                "webm" -> "audio/webm"
                "ogg" -> "audio/ogg"
                "mp3" -> "audio/mpeg"
                else -> "audio/mp4"
            }
            ResolvedStream(best.content, ext, mime)
        }
    }

    private fun sortByQuality(pool: List<AudioStream>, quality: AudioQuality): List<AudioStream> = when (quality) {
        AudioQuality.LOW -> pool.sortedWith(
            compareBy<AudioStream> { it.averageBitrate }.thenByDescending { it.format?.suffix == "m4a" }
        )
        AudioQuality.MEDIUM -> {
            val capped = pool.filter { it.averageBitrate in 1..165 }
            val rest = pool.filterNot { it in capped }
            capped.sortedWith(
                compareByDescending<AudioStream> { it.format?.suffix == "m4a" }.thenByDescending { it.averageBitrate }
            ) + rest.sortedWith(
                compareBy<AudioStream> { it.averageBitrate }.thenByDescending { it.format?.suffix == "m4a" }
            )
        }
        AudioQuality.HIGH -> pool.sortedWith(
            compareByDescending<AudioStream> { it.format?.suffix == "m4a" }.thenByDescending { it.averageBitrate }
        )
    }

    private fun selectLanguagePool(streams: List<AudioStream>, preferredLang: String): List<AudioStream> {
        val hasLocaleMetadata = streams.any { it.audioLocale != null }
        if (!hasLocaleMetadata) return streams

        if (preferredLang.equals("original", ignoreCase = true)) {
            val orig = streams.filter { it.audioTrackType == AudioTrackType.ORIGINAL }
            if (orig.isNotEmpty()) return orig
        } else {
            val exact = streams.filter { it.audioLocale?.language.equals(preferredLang, ignoreCase = true) }
            if (exact.isNotEmpty()) {
                val exactOrig = exact.filter { it.audioTrackType == AudioTrackType.ORIGINAL }
                return exactOrig.ifEmpty { exact }
            }
            // Fallback to English first if user asked for another unavailable language
            if (!preferredLang.equals("en", ignoreCase = true)) {
                val english = streams.filter { it.audioLocale?.language.equals("en", ignoreCase = true) }
                if (english.isNotEmpty()) return english
            }
        }
        val origFallback = streams.filter { it.audioTrackType == AudioTrackType.ORIGINAL }
        return origFallback.ifEmpty { streams }
    }

    private fun fetchSaavnTrackUrl(id: String, quality: AudioQuality): String? {
        val json = saavnCall("song.getDetails", "pids=${Uri.encode(id)}")
        val arr = json.optJSONArray("songs") ?: return null
        val encrypted = arr.optJSONObject(0)?.optJSONObject("more_info")?.optString("encrypted_media_url").orEmpty()
        return if (encrypted.isBlank()) null else decryptSaavnUrl(encrypted, quality)
    }

    /** Downloaded files carry no embedded art, so download and store the cover locally per MediaStore id. */
    private fun saveDownloadArt(mediaId: Long, art: String) {
        val prefs = context.getSharedPreferences("music_prefs", Context.MODE_PRIVATE)
        val map = try {
            JSONObject(prefs.getString(DOWNLOAD_ART_KEY, "{}"))
        } catch (e: Exception) {
            JSONObject()
        }
        prefs.edit().putString(DOWNLOAD_ART_KEY, map.put(mediaId.toString(), art).toString()).apply()
    }

    private fun downloadAndSaveArt(mediaId: Long, artUri: Uri) {
        if (artUri == Uri.EMPTY) return
        val artDir = File(context.filesDir, "downloaded_art").apply { mkdirs() }
        val artFile = File(artDir, "$mediaId.jpg")
        val savedUri = runCatching {
            http.newCall(okhttp3.Request.Builder().url(artUri.toString()).header("User-Agent", ONLINE_USER_AGENT).build())
                .execute()
                .use { r ->
                    if (!r.isSuccessful) error("HTTP ${r.code}")
                    val body = r.body ?: error("Empty image")
                    artFile.outputStream().use { out -> body.byteStream().copyTo(out) }
                }
            Uri.fromFile(artFile).toString()
        }.getOrElse {
            artFile.delete()
            artUri.toString()
        }
        saveDownloadArt(mediaId, savedUri)
    }

    fun cleanupDownloadArt(mediaId: Long) {
        if (mediaId <= 0L) return
        runCatching { File(File(context.filesDir, "downloaded_art"), "$mediaId.jpg").delete() }
        val prefs = context.getSharedPreferences("music_prefs", Context.MODE_PRIVATE)
        runCatching {
            val map = JSONObject(prefs.getString(DOWNLOAD_ART_KEY, "{}"))
            if (map.has(mediaId.toString())) {
                map.remove(mediaId.toString())
                prefs.edit().putString(DOWNLOAD_ART_KEY, map.toString()).apply()
            }
        }
    }

    private fun sanitizedFileBase(title: String): String =
        title.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().trimEnd('.', ' ').take(80).ifEmpty { "track" }

    /** Verifies whether a tracked download still exists on the device (and wasn't deleted externally). */
    fun isRecordPresentOnDevice(record: DownloadedRecord): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val uri = runCatching { Uri.parse(record.uriString) }.getOrNull()
            if (uri != null && record.uriString.startsWith("content://")) {
                val existsByUri = runCatching {
                    context.contentResolver.query(uri, arrayOf(MediaStore.Audio.Media._ID), null, null, null)
                        ?.use { it.moveToFirst() } ?: false
                }.getOrDefault(false)
                if (existsByUri) return true
            }
            if (record.fileName.isNotBlank()) {
                return queryMusicFileByName(record.fileName) != null
            }
            return false
        } else {
            val file = File(record.uriString)
            if (file.exists() && file.length() > 0L) return true
            val musicFile = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), record.fileName)
            return musicFile.exists() && musicFile.length() > 0L
        }
    }

    private fun queryMusicFileByName(fileName: String): DownloadedRecord? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Audio.Media._ID),
                "${MediaStore.Audio.Media.DISPLAY_NAME} = ? AND ${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?",
                arrayOf(fileName, "${Environment.DIRECTORY_MUSIC}%"),
                null
            )?.use { c ->
                if (c.moveToFirst()) {
                    val id = c.getLong(0)
                    val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                    DownloadedRecord(0L, id, fileName, uri.toString())
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    /** Saves the track directly into Music/ with progress updates, retrying fallback streams if needed. Blocking. */
    fun downloadWithProgress(
        song: Song,
        quality: AudioQuality = AudioQuality.MEDIUM,
        preferredLang: String = "en",
        isCancelled: () -> Boolean = { false },
        onProgress: (Float) -> Unit
    ): DownloadOutcome {
        val baseName = sanitizedFileBase(song.title)
        var lastError = "Couldn't resolve audio stream"
        for (attempt in 0..1) {
            if (isCancelled()) return DownloadOutcome.Failed("Cancelled")
            if (attempt == 1 && (song.remote == OnlineSource.YouTube.name || song.remote == OnlineSource.YouTubeMusic.name)) {
                evictStreamCache(song.remote, song.remoteKey)
            }
            val candidates = resolveStreamCandidates(song.remote, song.remoteKey, song.remoteUrl, quality, preferredLang)
                .sortedByDescending { it.extension == "m4a" }
            if (candidates.isEmpty()) continue
            for (stream in candidates) {
                if (isCancelled()) return DownloadOutcome.Failed("Cancelled")
                val fileName = "$baseName.${stream.extension}"
                val outcome = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    downloadMediaStoreQ(song, stream, baseName, fileName, isCancelled, onProgress)
                } else {
                    downloadLegacy(song, stream, fileName, isCancelled, onProgress)
                }
                if (outcome is DownloadOutcome.Saved || outcome is DownloadOutcome.AlreadyExists) {
                    return outcome
                }
                if (isCancelled()) return DownloadOutcome.Failed("Cancelled")
                if (outcome is DownloadOutcome.Failed) {
                    lastError = outcome.reason
                }
            }
        }
        return DownloadOutcome.Failed(lastError)
    }

    private fun downloadMediaStoreQ(
        song: Song,
        stream: ResolvedStream,
        baseName: String,
        fileName: String,
        isCancelled: () -> Boolean,
        onProgress: (Float) -> Unit
    ): DownloadOutcome {
        val resolver = context.contentResolver
        queryMusicFileByName(fileName)?.let { existing ->
            val rec = existing.copy(songId = song.id)
            return DownloadOutcome.AlreadyExists("\"${song.title}\" is already in Music", rec)
        }

        fun insertEntry(name: String, collectionUri: Uri): Uri? {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, name)
                put(MediaStore.Audio.Media.MIME_TYPE, stream.mimeType)
                put(MediaStore.Audio.Media.TITLE, song.title)
                put(MediaStore.Audio.Media.ARTIST, song.artist)
                put(MediaStore.Audio.Media.ALBUM, song.album)
                put(MediaStore.Audio.Media.IS_MUSIC, 1)
                put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            return runCatching { resolver.insert(collectionUri, values) }.getOrNull()
        }

        val uniqueName = "${baseName}_${System.currentTimeMillis() % 10000}.${stream.extension}"
        var finalName = fileName
        val target = insertEntry(fileName, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI)
            ?: insertEntry(uniqueName, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI)?.also { finalName = uniqueName }
            ?: insertEntry(fileName, MediaStore.Files.getContentUri("external"))?.also { finalName = fileName }
            ?: return DownloadOutcome.Failed("Couldn't create MediaStore entry for $fileName")

        return try {
            streamToOutput(stream.url, onProgress) { input, contentLength ->
                resolver.openOutputStream(target)?.use { out ->
                    copyWithProgress(input, out, contentLength, isCancelled, onProgress)
                } ?: error("Cannot open output stream")
            }
            if (isCancelled()) error("Cancelled")
            resolver.update(
                target,
                ContentValues().apply {
                    put(MediaStore.Audio.Media.IS_PENDING, 0)
                    put(MediaStore.Audio.Media.IS_MUSIC, 1)
                },
                null,
                null
            )
            val mediaId = ContentUris.parseId(target)
            downloadAndSaveArt(mediaId, song.artUri)
            val record = DownloadedRecord(song.id, mediaId, finalName, target.toString())
            DownloadOutcome.Saved("Saved to Music/$finalName", record)
        } catch (e: Exception) {
            runCatching { resolver.delete(target, null, null) }
            DownloadOutcome.Failed(e.message ?: "Download failed")
        }
    }

    @Suppress("DEPRECATION")
    private fun downloadLegacy(
        song: Song,
        stream: ResolvedStream,
        fileName: String,
        isCancelled: () -> Boolean,
        onProgress: (Float) -> Unit
    ): DownloadOutcome {
        val musicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
        val fallbackDir = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir
        val dir = if (musicDir.exists() || musicDir.mkdirs()) musicDir else fallbackDir.apply { mkdirs() }
        val outFile = File(dir, fileName)
        if (outFile.exists() && outFile.length() > 0L) {
            val rec = DownloadedRecord(song.id, -1L, fileName, outFile.absolutePath)
            return DownloadOutcome.AlreadyExists("\"${song.title}\" is already in Music", rec)
        }
        return try {
            streamToOutput(stream.url, onProgress) { input, contentLength ->
                outFile.outputStream().use { out ->
                    copyWithProgress(input, out, contentLength, isCancelled, onProgress)
                }
            }
            if (isCancelled()) error("Cancelled")
            MediaScannerConnection.scanFile(context, arrayOf(outFile.absolutePath), arrayOf(stream.mimeType)) { _, scannedUri ->
                val scannedId = scannedUri?.let { runCatching { ContentUris.parseId(it) }.getOrNull() }
                if (scannedId != null) {
                    downloadAndSaveArt(scannedId, song.artUri)
                }
            }
            val rec = DownloadedRecord(song.id, -1L, fileName, outFile.absolutePath)
            DownloadOutcome.Saved("Saved to Music/$fileName", rec)
        } catch (e: Exception) {
            outFile.delete()
            DownloadOutcome.Failed(e.message ?: "Download failed")
        }
    }

    private fun streamToOutput(
        url: String,
        onProgress: (Float) -> Unit,
        writer: (java.io.InputStream, Long) -> Unit
    ) {
        onProgress(0f)
        val attempts = listOf(
            okhttp3.Request.Builder().url(url).header("Range", "bytes=0-").build(),
            okhttp3.Request.Builder().url(url).header("User-Agent", ONLINE_USER_AGENT).header("Range", "bytes=0-").build(),
            okhttp3.Request.Builder().url(url).header("User-Agent", ONLINE_USER_AGENT).build()
        )
        var lastErr = "Download failed"
        for (req in attempts) {
            try {
                http.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) {
                        lastErr = "HTTP ${r.code}"
                        return@use
                    }
                    val contentType = r.header("Content-Type").orEmpty().lowercase()
                    if (contentType.startsWith("text/") || contentType.contains("mpegurl")) {
                        lastErr = "Unsupported stream ($contentType)"
                        return@use
                    }
                    val body = r.body ?: error("Empty response")
                    writer(body.byteStream(), body.contentLength())
                    return
                }
            } catch (e: Exception) {
                lastErr = e.message ?: "Download failed"
            }
        }
        error(lastErr)
    }

    private fun copyWithProgress(
        input: java.io.InputStream,
        out: java.io.OutputStream,
        contentLength: Long,
        isCancelled: () -> Boolean,
        onProgress: (Float) -> Unit
    ) {
        val buf = ByteArray(16 * 1024)
        var total = 0L
        var lastReport = 0f
        while (true) {
            if (isCancelled() || Thread.currentThread().isInterrupted) error("Cancelled")
            val read = input.read(buf)
            if (read <= 0) break
            out.write(buf, 0, read)
            total += read
            if (contentLength > 0) {
                val p = (total.toFloat() / contentLength).coerceIn(0f, 1f)
                if (p - lastReport >= 0.03f || p >= 1f) {
                    lastReport = p
                    onProgress(p)
                }
            }
        }
        onProgress(1f)
    }

    private fun List<Image>.bestThumbnailUrl(): String? =
        maxByOrNull { it.width * it.height }?.url?.let(::upgradeThumbUrl)
            ?: lastOrNull()?.url?.let(::upgradeThumbUrl)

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
                            item.thumbnails.bestThumbnailUrl(), count = item.streamCount
                        )
                        is ChannelInfoItem -> out += OnlineItem(
                            source, OnlineKind.CHANNEL, item.url, item.name,
                            if (item.subscriberCount >= 0) "${item.subscriberCount} subscribers" else "Channel",
                            item.thumbnails.bestThumbnailUrl()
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
        thumbnail = thumbnails.bestThumbnailUrl(),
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
                        OnlineSource.JioSaavn, OnlineKind.ALBUM, id, unescapeHtml(a.optString("title")),
                        unescapeHtml(a.optString("subtitle")).ifBlank { a.optString("year") }, a.saavnImage()
                    )
                }
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun saavnAlbumTracks(id: String, expectedLang: String? = null): List<OnlineItem> {
        val json = saavnCall("content.getAlbumDetails", "albumid=${Uri.encode(id)}", language = expectedLang)
        val songs = json.optJSONArray("list") ?: json.optJSONArray("songs") ?: return emptyList()
        return (0 until songs.length()).mapNotNull {
            songs.optJSONObject(it)?.toSaavnTrack(expectedLang, strictLang = !expectedLang.isNullOrBlank())
        }
    }

    private fun saavnPlaylistTracks(id: String, expectedLang: String? = null): List<OnlineItem> {
        val json = saavnCall("playlist.getDetails", "listid=${Uri.encode(id)}&n=40&p=1", language = expectedLang)
        val songs = json.optJSONArray("list") ?: json.optJSONArray("songs") ?: return emptyList()
        return (0 until songs.length()).mapNotNull {
            songs.optJSONObject(it)?.toSaavnTrack(expectedLang, strictLang = !expectedLang.isNullOrBlank())
        }
    }

    // Calls JioSaavn's own web endpoint directly, sending Cookie: L=<lang> so regional charts/trending filter correctly
    private fun saavnCall(call: String, params: String, language: String? = null): JSONObject =
        getJson("$SAAVN_API?__call=$call&_format=json&_marker=0&api_version=4&ctx=web6dot0&$params", language)

    private fun saavnCallArrayOrData(call: String, params: String, language: String? = null): JSONArray {
        val extra = if (params.isBlank()) "" else "&$params"
        val raw = getJsonText("$SAAVN_API?__call=$call&_format=json&_marker=0&api_version=4&ctx=web6dot0$extra", language).trimStart()
        return if (raw.startsWith("[")) {
            JSONArray(raw)
        } else {
            val obj = JSONObject(raw)
            obj.optJSONArray("data")
                ?: obj.optJSONArray("charts")
                ?: obj.optJSONArray("results")
                ?: obj.optJSONArray("list")
                ?: JSONArray()
        }
    }

    private fun getJsonText(url: String, language: String? = null): String {
        val reqBuilder = okhttp3.Request.Builder()
            .url(url)
            .header("User-Agent", ONLINE_USER_AGENT)
        val lang = language?.lowercase()?.takeIf { it.isNotBlank() }
        if (lang != null) {
            reqBuilder.header("Cookie", "L=$lang")
        }
        http.newCall(reqBuilder.build()).execute().use { r ->
            if (!r.isSuccessful) error("HTTP ${r.code}")
            return r.body?.string().orEmpty()
        }
    }

    private fun getJson(url: String, language: String? = null): JSONObject = JSONObject(getJsonText(url, language))

    private fun JSONObject.saavnImage(): String? =
        optString("image").takeIf { it.isNotBlank() }
            ?.replace("150x150", "500x500")
            ?.replace("100x100", "500x500")
            ?.replace("50x50", "500x500")

    private fun decryptSaavnUrl(encrypted: String, quality: AudioQuality = AudioQuality.MEDIUM): String? = try {
        val cipher = javax.crypto.Cipher.getInstance("DES/ECB/PKCS5Padding")
        cipher.init(
            javax.crypto.Cipher.DECRYPT_MODE,
            javax.crypto.spec.SecretKeySpec("38346591".toByteArray(), "DES")
        )
        val raw = String(cipher.doFinal(android.util.Base64.decode(encrypted, android.util.Base64.DEFAULT)))
            .replace("http://", "https://")
        applySaavnQuality(raw, quality)
    } catch (e: Exception) {
        null
    }

    private fun JSONObject.toSaavnTrack(expectedLang: String? = null, strictLang: Boolean = false): OnlineItem? {
        val id = optString("id")
        if (id.isBlank()) return null
        val itemLang = optString("language")
        if (!expectedLang.isNullOrBlank()) {
            if (strictLang && !itemLang.equals(expectedLang, ignoreCase = true)) return null
            if (!strictLang && itemLang.isNotBlank() && !itemLang.equals(expectedLang, ignoreCase = true)) return null
        }
        val more = optJSONObject("more_info") ?: return null
        val url = decryptSaavnUrl(more.optString("encrypted_media_url")) ?: return null
        val artists = more.optJSONObject("artistMap")?.optJSONArray("primary_artists")?.let { a ->
            (0 until a.length()).joinToString(", ") { a.getJSONObject(it).optString("name") }
        }.orEmpty()
        return OnlineItem(
            OnlineSource.JioSaavn, OnlineKind.SONG, id,
            unescapeHtml(optString("title")),
            unescapeHtml(artists.ifBlank { optString("subtitle") }),
            saavnImage(),
            durationSec = more.optString("duration").toLongOrNull() ?: 0L,
            publishedText = more.optString("release_date").takeIf { it != "null" }.orEmpty(),
            streamUrl = url
        )
    }
}
