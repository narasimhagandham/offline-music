package com.example.jetnews.ui

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeStreamLinkHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem

private const val JIOSAAVN_API = "https://saavn.dev/api"
private const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; rv:128.0) Gecko/20100101 Firefox/128.0"

enum class OnlineSource(val label: String) {
    YouTube("YouTube"),
    YouTubeMusic("YouTube Music"),
    JioSaavn("JioSaavn"),
}

/** [streamUrl] is null for YouTube results until [OnlineMusicRepository.resolve] is called. */
data class OnlineTrack(
    val id: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String?,
    val source: OnlineSource,
    val streamUrl: String? = null,
)

data class OnlineResult(val source: OnlineSource, val tracks: List<OnlineTrack>, val error: String? = null)

class OnlineMusicRepository(private val context: Context) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val initialized = AtomicBoolean(false)

    private fun ensureInit() {
        if (initialized.compareAndSet(false, true)) NewPipe.init(OkHttpDownloader(client))
    }

    /** Searches every source in parallel; a failing source doesn't affect the others. */
    suspend fun search(query: String): List<OnlineResult> = coroutineScope {
        OnlineSource.entries.map { source ->
            async(Dispatchers.IO) {
                try {
                    val tracks = if (source == OnlineSource.JioSaavn) searchJioSaavn(query) else searchYouTube(query, source)
                    OnlineResult(source, tracks)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    OnlineResult(source, emptyList(), e.message ?: e.javaClass.simpleName)
                }
            }
        }.awaitAll()
    }

    private fun searchYouTube(query: String, source: OnlineSource): List<OnlineTrack> {
        ensureInit()
        val service = ServiceList.YouTube
        val filter = if (source == OnlineSource.YouTubeMusic) {
            YoutubeSearchQueryHandlerFactory.MUSIC_SONGS
        } else {
            YoutubeSearchQueryHandlerFactory.VIDEOS
        }
        val handler = service.searchQHFactory.fromQuery(query, listOf(filter), "")
        return SearchInfo.getInfo(service, handler).relatedItems
            .filterIsInstance<StreamInfoItem>()
            .mapNotNull { item ->
                val id = runCatching { YoutubeStreamLinkHandlerFactory.getInstance().getId(item.url) }.getOrNull()
                    ?: return@mapNotNull null
                OnlineTrack(id, item.name, item.uploaderName.orEmpty(), item.thumbnails.bestUrl(), source)
            }
    }

    private fun searchJioSaavn(query: String): List<OnlineTrack> {
        val url = "$JIOSAAVN_API/search/songs".toHttpUrl().newBuilder()
            .addQueryParameter("query", query)
            .addQueryParameter("limit", "20")
            .build()
        val json = client.newCall(okhttp3.Request.Builder().url(url).build()).execute().use {
            if (!it.isSuccessful) throw IOException("JioSaavn: HTTP ${it.code}")
            JSONObject(it.body.string())
        }
        val results = json.optJSONObject("data")?.optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).mapNotNull { i ->
            val song = results.getJSONObject(i)
            val audio = song.optJSONArray("downloadUrl").bestUrl() ?: return@mapNotNull null
            OnlineTrack(
                id = song.getString("id"),
                title = song.getString("name").unescapeHtml(),
                artist = song.optJSONObject("artists")?.optJSONArray("primary")?.let { artists ->
                    (0 until artists.length()).joinToString { artists.getJSONObject(it).optString("name") }
                }.orEmpty().unescapeHtml(),
                thumbnailUrl = song.optJSONArray("image").bestUrl(),
                source = OnlineSource.JioSaavn,
                streamUrl = audio,
            )
        }
    }

    /** Returns [track] with a direct audio URL. YouTube URLs expire, so call this right before playing or saving. */
    suspend fun resolve(track: OnlineTrack): OnlineTrack {
        if (track.streamUrl != null) return track
        return withContext(Dispatchers.IO) {
            ensureInit()
            val info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=${track.id}")
            val streams = info.audioStreams.filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
            val audio = streams.filter { it.format?.suffix == "m4a" }.ifEmpty { streams }
                .maxByOrNull(AudioStream::getAverageBitrate)
                ?: throw IOException("No playable audio stream found")
            track.copy(streamUrl = audio.content)
        }
    }

    /** Saves the track to Music/OfflineMusic and returns the file name. */
    suspend fun download(track: OnlineTrack): String = withContext(Dispatchers.IO) {
        val url = requireNotNull(resolve(track).streamUrl)
        client.newCall(okhttp3.Request.Builder().url(url).header("User-Agent", USER_AGENT).build()).execute().use {
            if (!it.isSuccessful) throw IOException("Download failed: HTTP ${it.code}")
            val mime = it.header("Content-Type")?.substringBefore(';')?.trim().orEmpty()
            val mp3 = mime == "audio/mpeg" || url.substringBefore('?').endsWith(".mp3")
            val ext = if (mp3) "mp3" else "m4a"
            val name = "${track.title} - ${track.artist}".replace(Regex("[\\\\/:*?\"<>|]"), "_").take(100) + ".$ext"
            save(name, if (mp3) "audio/mpeg" else "audio/mp4", it.body.byteStream())
            name
        }
    }

    private fun save(name: String, mime: String, input: InputStream) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, name)
                put(MediaStore.Audio.Media.MIME_TYPE, mime)
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/OfflineMusic")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("Could not create file")
            try {
                resolver.openOutputStream(uri)!!.use { input.copyTo(it) }
                resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
        } else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "OfflineMusic").apply { mkdirs() }
            File(dir, name).outputStream().use { input.copyTo(it) }
        }
    }
}

/** NewPipeExtractor downloader backed by OkHttp. */
private class OkHttpDownloader(private val client: OkHttpClient) : Downloader() {
    override fun execute(request: Request): Response {
        val method = request.httpMethod()
        val body = request.dataToSend()?.toRequestBody() ?: if (method == "POST") ByteArray(0).toRequestBody() else null
        val builder = okhttp3.Request.Builder()
            .url(request.url())
            .method(method, body)
            .header("User-Agent", USER_AGENT)
        request.headers().forEach { (name, values) ->
            builder.removeHeader(name)
            values.forEach { builder.addHeader(name, it) }
        }
        client.newCall(builder.build()).execute().use { response ->
            if (response.code == 429) throw ReCaptchaException("Rate limited by YouTube", request.url())
            return Response(
                response.code,
                response.message,
                response.headers.toMultimap(),
                response.body.string(),
                response.request.url.toString(),
            )
        }
    }
}

private fun List<Image>.bestUrl(): String? = maxByOrNull { it.height }?.url

private fun JSONArray?.bestUrl(): String? =
    if (this == null || length() == 0) null else getJSONObject(length() - 1).optString("url").ifEmpty { null }

private fun String.unescapeHtml() = replace("&quot;", "\"").replace("&amp;", "&").replace("&#039;", "'")
