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

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.jetcaster.core.data.Dispatcher
import com.example.jetcaster.core.data.JetcasterDispatchers
import com.example.jetcaster.core.data.network.await
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

data class SourceResult(val source: MusicSourceType, val tracks: List<MusicTrack>, val error: String? = null)

@Singleton
class MusicRepository @Inject constructor(
    client: OkHttpClient,
    private val downloader: MusicDownloader,
) {
    private val youTubeApi = YouTubeApi(client)
    private val scraper = NewPipeScraper(client)
    private val sources: List<MusicSource> = listOf(
        YouTubeSource(scraper, youTubeApi),
        YouTubeMusicSource(scraper, youTubeApi),
        JioSaavnSource(client),
    )

    /** Searches every source in parallel; a failing source doesn't affect the others. */
    suspend fun search(query: String): List<SourceResult> = coroutineScope {
        sources.map { source ->
            async {
                runCatching { source.search(query) }.fold(
                    onSuccess = { SourceResult(source.type, it) },
                    onFailure = { SourceResult(source.type, emptyList(), it.message ?: it.javaClass.simpleName) },
                )
            }
        }.awaitAll()
    }

    suspend fun searchChannels(query: String): List<YouTubeChannel> = withApiFallback(
        scrape = { scraper.searchChannels(query) },
        api = { youTubeApi.searchChannels(query) },
    )

    suspend fun channelUploads(channelId: String): List<MusicTrack> = withApiFallback(
        scrape = { scraper.channelUploads(channelId) },
        api = { youTubeApi.channelUploads(channelId) },
    )

    /** Resolves a direct audio URL for YouTube tracks so they can be played natively and downloaded. */
    suspend fun prepare(track: MusicTrack): MusicTrack =
        if (track.isYouTube && track.streamUrl == null) scraper.resolveAudio(track) else track

    suspend fun download(track: MusicTrack): String = downloader.download(track)
}

/**
 * Saves a track that exposes a direct file URL into the device's Music collection.
 * Tracks from YouTube have no download URL and are never downloaded.
 */
@Singleton
class MusicDownloader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val client: OkHttpClient,
    @Dispatcher(JetcasterDispatchers.IO) private val io: CoroutineDispatcher,
) {
    /** @return the display name of the saved file. */
    suspend fun download(track: MusicTrack): String {
        val url = requireNotNull(track.downloadUrl) { "This track cannot be downloaded." }
        val response = client.newCall(Request.Builder().url(url).build()).await()
        return response.use {
            if (!it.isSuccessful) throw IOException("Download failed: HTTP ${it.code}")
            val mime = it.header("Content-Type")?.substringBefore(';')?.trim().orEmpty()
            // Files are saved as delivered; no transcoding is done.
            val ext = if (mime == "audio/mpeg" || url.substringBefore('?').endsWith(".mp3")) "mp3" else "m4a"
            val outMime = if (ext == "mp3") "audio/mpeg" else "audio/mp4"
            val name = "${track.title} - ${track.artist}".replace(Regex("[\\\\/:*?\"<>|]"), "_").take(100) + ".$ext"
            withContext(io) {
                it.body.byteStream().use { input -> save(name, outMime, input) }
            }
            name
        }
    }

    private fun save(name: String, mime: String, input: java.io.InputStream) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, name)
                put(MediaStore.Audio.Media.MIME_TYPE, mime)
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/Jetcaster")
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
            // App-specific external storage needs no permission on older Android versions.
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "Jetcaster").apply { mkdirs() }
            File(dir, name).outputStream().use { input.copyTo(it) }
        }
    }
}
