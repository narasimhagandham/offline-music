/*
 * Copyright 2024 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.example.jetcaster.core.data.music

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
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
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeChannelLinkHandlerFactory
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeStreamLinkHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem

private const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; rv:128.0) Gecko/20100101 Firefox/128.0"

/** NewPipeExtractor downloader backed by the app's OkHttp client. */
private class OkHttpDownloader(private val client: OkHttpClient) : Downloader() {
    override fun execute(request: Request): Response {
        val body = request.dataToSend()?.toRequestBody()
        val builder = okhttp3.Request.Builder()
            .url(request.url())
            .method(request.httpMethod(), body ?: if (request.httpMethod() == "POST") ByteArray(0).toRequestBody() else null)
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

/** YouTube / YouTube Music search, channel and stream lookup without an API key. */
class NewPipeScraper(private val client: OkHttpClient) {
    private val initialized = AtomicBoolean(false)
    private val service get() = ServiceList.YouTube

    private fun ensureInit() {
        if (initialized.compareAndSet(false, true)) NewPipe.init(OkHttpDownloader(client))
    }

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) {
        ensureInit()
        block()
    }

    private fun searchItems(query: String, filter: String) = SearchInfo.getInfo(
        service,
        service.searchQHFactory.fromQuery(query, listOf(filter), ""),
    ).relatedItems

    suspend fun searchTracks(query: String, source: MusicSourceType): List<MusicTrack> = io {
        val filter = if (source == MusicSourceType.YouTubeMusic) {
            YoutubeSearchQueryHandlerFactory.MUSIC_SONGS
        } else {
            YoutubeSearchQueryHandlerFactory.VIDEOS
        }
        searchItems(query, filter).filterIsInstance<StreamInfoItem>().mapNotNull { it.toTrack(source) }
    }

    suspend fun searchChannels(query: String): List<YouTubeChannel> = io {
        searchItems(query, YoutubeSearchQueryHandlerFactory.CHANNELS)
            .filterIsInstance<ChannelInfoItem>()
            .take(5)
            .map {
                YouTubeChannel(
                    id = YoutubeChannelLinkHandlerFactory.getInstance().getId(it.url),
                    title = it.name,
                    thumbnailUrl = it.thumbnails.bestUrl(),
                )
            }
    }

    suspend fun channelUploads(channelId: String): List<MusicTrack> = io {
        val info = ChannelInfo.getInfo(service, "https://www.youtube.com/channel/$channelId")
        val videosTab = info.tabs.firstOrNull { ChannelTabs.VIDEOS in it.contentFilters } ?: return@io emptyList()
        ChannelTabInfo.getInfo(service, videosTab).relatedItems
            .filterIsInstance<StreamInfoItem>()
            .mapNotNull { it.toTrack(MusicSourceType.YouTube) }
    }

    /** Resolves a direct audio URL for [track]; URLs expire, so call this right before playing or saving. */
    suspend fun resolveAudio(track: MusicTrack): MusicTrack = io {
        val info = StreamInfo.getInfo(service, "https://www.youtube.com/watch?v=${track.id}")
        val audio = info.audioStreams
            .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
            .let { streams ->
                streams.filter { it.format?.suffix == "m4a" }.ifEmpty { streams }
            }
            .maxByOrNull(AudioStream::getAverageBitrate)
            ?: error("No playable audio stream found")
        track.copy(streamUrl = audio.content, downloadUrl = audio.content)
    }

    private fun StreamInfoItem.toTrack(source: MusicSourceType): MusicTrack? {
        val id = runCatching { YoutubeStreamLinkHandlerFactory.getInstance().getId(url) }.getOrNull() ?: return null
        return MusicTrack(
            id = id,
            title = name,
            artist = uploaderName.orEmpty(),
            thumbnailUrl = thumbnails.bestUrl(),
            source = source,
            published = runCatching { uploadDate?.offsetDateTime() }.getOrNull(),
        )
    }
}

private fun List<Image>.bestUrl(): String? = maxByOrNull { it.height }?.url
