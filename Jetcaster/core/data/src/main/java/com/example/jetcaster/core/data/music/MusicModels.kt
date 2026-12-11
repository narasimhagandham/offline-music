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

import java.time.OffsetDateTime

enum class MusicSourceType(val label: String) {
    YouTube("YouTube"),
    YouTubeMusic("YouTube Music"),
    JioSaavn("JioSaavn"),
}

/**
 * A playable item returned by a [MusicSource].
 *
 * - [streamUrl] is a direct audio URL (null for YouTube, which is played through the official
 *   embedded player using [id] as the video id).
 * - [downloadUrl] is non-null only when the source exposes a direct file that can be saved.
 */
data class MusicTrack(
    val id: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String?,
    val source: MusicSourceType,
    val published: OffsetDateTime? = null,
    val streamUrl: String? = null,
    val downloadUrl: String? = null,
) {
    val isYouTube: Boolean get() = source != MusicSourceType.JioSaavn
    val canDownload: Boolean get() = downloadUrl != null
}

data class YouTubeChannel(val id: String, val title: String, val thumbnailUrl: String?)

interface MusicSource {
    val type: MusicSourceType
    suspend fun search(query: String): List<MusicTrack>
}
