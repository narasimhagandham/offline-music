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
import okhttp3.OkHttpClient
import org.json.JSONArray

/**
 * JioSaavn has no public API. This talks to an unofficial, community-hosted gateway
 * (configurable through `JIOSAAVN_API_BASE`) that may change or disappear without notice.
 */
class JioSaavnSource(private val client: OkHttpClient) : MusicSource {
    override val type = MusicSourceType.JioSaavn

    override suspend fun search(query: String): List<MusicTrack> {
        val results = client.getJson(
            "${BuildConfig.JIOSAAVN_API_BASE.trimEnd('/')}/search/songs",
            mapOf("query" to query, "limit" to "15"),
        ).optJSONObject("data")?.optJSONArray("results") ?: return emptyList()

        return (0 until results.length()).mapNotNull { i ->
            val song = results.getJSONObject(i)
            val audio = song.optJSONArray("downloadUrl").bestUrl() ?: return@mapNotNull null
            MusicTrack(
                id = song.getString("id"),
                title = song.getString("name").unescapeHtml(),
                artist = song.optJSONObject("artists")?.optJSONArray("primary")?.let { artists ->
                    (0 until artists.length()).joinToString { artists.getJSONObject(it).optString("name") }
                }.orEmpty().unescapeHtml(),
                thumbnailUrl = song.optJSONArray("image").bestUrl(),
                source = type,
                streamUrl = audio,
                downloadUrl = audio,
            )
        }
    }
}

/** The gateway lists qualities in ascending order; the last entry is the best one. */
private fun JSONArray?.bestUrl(): String? =
    if (this == null || length() == 0) null else getJSONObject(length() - 1).optString("url").ifEmpty { null }

private fun String.unescapeHtml() = replace("&quot;", "\"").replace("&amp;", "&").replace("&#039;", "'")
