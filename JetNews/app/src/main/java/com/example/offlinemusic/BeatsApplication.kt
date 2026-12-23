package com.example.offlinemusic

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.Size
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.key.Keyer
import coil.request.Options
import com.example.offlinemusic.ui.BeatsDownloadManager
import com.example.offlinemusic.ui.LocalSongArt
import com.example.offlinemusic.ui.LyricsRepository
import com.example.offlinemusic.ui.MusicRepository
import com.example.offlinemusic.ui.MusicStore
import com.example.offlinemusic.ui.OnlineMusicRepository
import com.example.offlinemusic.ui.SettingsStore
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

class BeatsApplication : Application(), ImageLoaderFactory {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val msg = "Thread: ${thread.name}\n\n$sw"
                val appCrash = File(getExternalFilesDir(null) ?: filesDir, "last_crash.txt")
                appCrash.writeText(msg)
            }
            previous?.uncaughtException(thread, throwable)
        }
    }
    val settingsStore: SettingsStore by lazy { SettingsStore(this) }
    val musicStore: MusicStore by lazy { MusicStore(this) }
    val musicRepository: MusicRepository by lazy { MusicRepository(this) }
    val onlineRepository: OnlineMusicRepository by lazy { OnlineMusicRepository(this) }
    val lyricsRepository: LyricsRepository by lazy { LyricsRepository(this, onlineRepository.httpClient) }
    val downloadManager: BeatsDownloadManager by lazy {
        BeatsDownloadManager(onlineRepository, settingsStore, musicStore)
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .components {
            add(LocalSongArtKeyer())
            add(LocalSongArtFetcher.Factory())
        }
        .crossfade(true)
        .build()
}

private class LocalSongArtKeyer : Keyer<LocalSongArt> {
    override fun key(data: LocalSongArt, options: Options): String =
        "local_art:${data.songUri}:${data.fallbackArtUri}"
}

private class LocalSongArtFetcher(
    private val data: LocalSongArt,
    private val options: Options
) : Fetcher {
    override suspend fun fetch(): FetchResult? {
        val ctx = options.context
        val bitmap: Bitmap? = loadEmbeddedBitmap(ctx)
            ?: loadPlatformThumbnail(ctx)
            ?: loadFallbackUri(ctx)
        return bitmap?.let {
            DrawableResult(
                drawable = BitmapDrawable(ctx.resources, it),
                isSampled = false,
                dataSource = DataSource.DISK
            )
        }
    }

    private fun loadEmbeddedBitmap(ctx: android.content.Context): Bitmap? = runCatching {
        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(ctx, data.songUri)
            mmr.embeddedPicture?.let { bytes -> BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
        } finally {
            mmr.release()
        }
    }.getOrNull()

    private fun loadPlatformThumbnail(ctx: android.content.Context): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return runCatching {
            ctx.contentResolver.loadThumbnail(data.songUri, Size(800, 800), null)
        }.getOrNull()
    }

    private fun loadFallbackUri(ctx: android.content.Context): Bitmap? = runCatching {
        ctx.contentResolver.openInputStream(data.fallbackArtUri)?.use { BitmapFactory.decodeStream(it) }
    }.getOrNull()

    class Factory : Fetcher.Factory<LocalSongArt> {
        override fun create(data: LocalSongArt, options: Options, imageLoader: ImageLoader): Fetcher =
            LocalSongArtFetcher(data, options)
    }
}
