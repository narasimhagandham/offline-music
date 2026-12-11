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

import com.example.jetcaster.core.data.BuildConfig
import java.time.OffsetDateTime
import okhttp3.OkHttpClient
import org.json.JSONObject

private const val API = "https://www.googleapis.com/youtube/v3"

// YouTube video category 10 = Music
private const val MUSIC_CATEGORY = "10"

/**
 * Uses the official YouTube Data API v3. Requires `YOUTUBE_API_KEY` (see README).
 * Playback happens through YouTube's embedded player; no audio is extracted.
 */
class YouTubeApi(private val client: OkHttpClient) {

    private fun requireKey(): String {
        check(BuildConfig.YOUTUBE_API_KEY.isNotBlank()) {
            "Missing YOUTUBE_API_KEY. Add it to local.properties or gradle.properties."
        }
        return BuildConfig.YOUTUBE_API_KEY
    }

    suspend fun searchVideos(query: String, musicOnly: Boolean): List<JSONObject> {
        val params = mutableMapOf(
            "part" to "snippet",
            "type" to "video",
            "q" to query,
            "maxResults" to "15",
            "key" to requireKey(),
        )
        if (musicOnly) params["videoCategoryId"] = MUSIC_CATEGORY
        return client.getJson("$API/search", params).items()
    }

    suspend fun searchChannels(query: String): List<YouTubeChannel> = client.getJson(
        "$API/search",
        mapOf("part" to "snippet", "type" to "channel", "q" to query, "maxResults" to "5", "key" to requireKey()),
    ).items().map {
        val snippet = it.getJSONObject("snippet")
        YouTubeChannel(
            id = snippet.getString("channelId"),
            title = snippet.getString("channelTitle"),
            thumbnailUrl = snippet.thumbnail(),
        )
    }

    /** Latest uploads, newest first. A channel's uploads playlist id is its id with "UC" -> "UU". */
    suspend fun channelUploads(channelId: String): List<MusicTrack> {
        val uploads = "UU" + channelId.removePrefix("UC")
        return client.getJson(
            "$API/playlistItems",
            mapOf("part" to "snippet,contentDetails", "playlistId" to uploads, "maxResults" to "50", "key" to requireKey()),
        ).items().mapNotNull {
            val snippet = it.getJSONObject("snippet")
            val details = it.getJSONObject("contentDetails")
            val videoId = details.optString("videoId")
            if (videoId.isEmpty() || snippet.getString("title") == "Private video") return@mapNotNull null
            snippet.toTrack(videoId, MusicSourceType.YouTube, details.optString("videoPublishedAt"))
        }
    }
}

/** Scrapes without a key; falls back to the official Data API when scraping fails and a key is configured. */
internal suspend fun <T> withApiFallback(scrape: suspend () -> T, api: suspend () -> T): T = try {
    scrape()
} catch (e: kotlinx.coroutines.CancellationException) {
    throw e
} catch (e: Exception) {
    if (BuildConfig.YOUTUBE_API_KEY.isBlank()) throw e else api()
}

class YouTubeSource(private val scraper: NewPipeScraper, private val api: YouTubeApi) : MusicSource {
    override val type = MusicSourceType.YouTube
    override suspend fun search(query: String) = withApiFallback(
        scrape = { scraper.searchTracks(query, type) },
        api = { api.searchVideos(query, musicOnly = false).toTracks(type) },
    )
}

class YouTubeMusicSource(private val scraper: NewPipeScraper, private val api: YouTubeApi) : MusicSource {
    override val type = MusicSourceType.YouTubeMusic
    override suspend fun search(query: String) = withApiFallback(
        scrape = { scraper.searchTracks(query, type) },
        api = { api.searchVideos(query, musicOnly = true).toTracks(type) },
    )
}

private fun List<JSONObject>.toTracks(source: MusicSourceType) = mapNotNull {
    val videoId = it.getJSONObject("id").optString("videoId")
    if (videoId.isEmpty()) {
        null
    } else {
        val snippet = it.getJSONObject("snippet")
        snippet.toTrack(videoId, source, snippet.optString("publishedAt"))
    }
}

private fun JSONObject.items(): List<JSONObject> {
    val arr = optJSONArray("items") ?: return emptyList()
    return (0 until arr.length()).map { arr.getJSONObject(it) }
}

private fun JSONObject.thumbnail(): String? {
    val thumbs = optJSONObject("thumbnails") ?: return null
    return (thumbs.optJSONObject("high") ?: thumbs.optJSONObject("medium") ?: thumbs.optJSONObject("default"))
        ?.optString("url")
}

private fun JSONObject.toTrack(id: String, source: MusicSourceType, dateField: String) = MusicTrack(
    id = id,
    title = getString("title"),
    artist = optString("channelTitle"),
    thumbnailUrl = thumbnail(),
    source = source,
    published = runCatching { OffsetDateTime.parse(dateField) }.getOrNull(),
)
