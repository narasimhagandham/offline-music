package com.example.offlinemusic.ui

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import androidx.annotation.OptIn
import androidx.glance.appwidget.updateAll
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.offlinemusic.BeatsApplication
import com.example.offlinemusic.glance.BeatsGlanceWidget
import com.example.offlinemusic.glance.WidgetStateStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

// --- BACKGROUND NOTIFICATION & LOCKSCREEN SERVICE ---
class MusicPlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var prefsListener: SharedPreferences.OnSharedPreferenceChangeListener? = null
    private var retriedMediaId: String? = null
    private var lastArtMediaId: String? = null
    private var lastSpeedMediaId: String? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val app = application as BeatsApplication
        val onlineRepo = app.onlineRepository
        val settingsStore = app.settingsStore

        // Let ExoPlayer use its default User-Agent so mobile/web googlevideo.com streams play without 403 mismatches
        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
        val upstreamFactory = DefaultDataSource.Factory(this, httpFactory)
        val resolvingFactory = ResolvingDataSource.Factory(upstreamFactory) { dataSpec ->
            val uri = dataSpec.uri
            if (uri.scheme == RESOLVE_SCHEME && uri.host == RESOLVE_HOST) {
                val source = uri.getQueryParameter("source")
                val key = uri.getQueryParameter("key")
                val remoteUrl = uri.getQueryParameter("url")
                val savedSettings = settingsStore.load()
                val lang = uri.getQueryParameter("lang") ?: savedSettings.preferredAudioLanguage
                val resolved = onlineRepo.resolveStream(source, key, remoteUrl, savedSettings.audioQuality, lang)?.url
                    ?: throw IOException("Couldn't resolve audio stream for $key")
                dataSpec.withUri(Uri.parse(resolved))
            } else {
                dataSpec
            }
        }

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(resolvingFactory))
            // Audio focus handling pauses music for calls/other media instead of playing over them
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            // Keeps the CPU awake only while playing so the screen can stay off
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player.skipSilenceEnabled = settingsStore.load().skipSilence

        val prefs = getSharedPreferences("app_settings", Context.MODE_PRIVATE)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "skip_silence") {
                player.skipSilenceEnabled = settingsStore.load().skipSilence
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        prefsListener = listener

        AudioFx.attach(applicationContext, player.audioSessionId)
        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                AudioFx.attach(applicationContext, audioSessionId)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                syncWidget(player)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                retriedMediaId = null
                val nextId = mediaItem?.mediaId
                if (nextId != lastSpeedMediaId) {
                    lastSpeedMediaId = nextId
                    if (player.playbackParameters.speed != 1f) {
                        player.setPlaybackSpeed(1f)
                    }
                }
                syncWidget(player)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    retriedMediaId = null
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val item = player.currentMediaItem ?: return
                val uri = item.localConfiguration?.uri ?: return
                if (uri.scheme == RESOLVE_SCHEME && uri.host == RESOLVE_HOST) {
                    onlineRepo.evictStreamCache(
                        uri.getQueryParameter("source"),
                        uri.getQueryParameter("key")
                    )
                    if (retriedMediaId != item.mediaId) {
                        retriedMediaId = item.mediaId
                        player.prepare()
                        player.play()
                    }
                }
            }
        })

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_PLAYER, true)
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(pendingIntent)
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val player = mediaSession?.player
        when (intent?.action) {
            ACTION_TOGGLE -> if (player != null) {
                if (player.mediaItemCount > 0) {
                    if (player.isPlaying) player.pause() else player.play()
                } else {
                    resumeSavedQueueAndPlay(player)
                }
            }
            ACTION_NEXT -> if (player != null && player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
            }
            ACTION_PREV -> if (player != null) {
                if (player.currentPosition > 3000 || !player.hasPreviousMediaItem()) {
                    player.seekTo(0L)
                } else {
                    player.seekToPreviousMediaItem()
                }
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    private fun resumeSavedQueueAndPlay(player: Player) {
        val app = application as BeatsApplication
        serviceScope.launch {
            val saved = withContext(Dispatchers.IO) { app.musicStore.loadQueue() }
            if (saved == null) {
                val launch = Intent(this@MusicPlaybackService, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(launch)
                return@launch
            }
            val localById = withContext(Dispatchers.IO) {
                runCatching { app.musicRepository.getLocalSongs() }.getOrDefault(emptyList()).associateBy { it.id }
            }
            val onlineById = saved.onlineSongs.associateBy { it.id }
            val items = saved.ids.mapNotNull { id ->
                (localById[id] ?: onlineById[id])?.toMediaItem(fromFollowing = saved.fromFollowing)
            }
            if (items.isNotEmpty()) {
                val idx = saved.index.coerceIn(0, items.lastIndex)
                player.setMediaItems(items, idx, saved.position.coerceAtLeast(0L))
                player.prepare()
                player.play()
            }
        }
    }

    private fun syncWidget(player: Player) {
        val item = player.currentMediaItem
        val title = item?.mediaMetadata?.title?.toString().orEmpty()
        val artist = item?.mediaMetadata?.artist?.toString().orEmpty()
        val song = item?.toSongFallback()
        val artModel = song?.artworkModel()
        val mediaId = item?.mediaId
        val playing = player.isPlaying
        WidgetStateStore.save(
            context = applicationContext,
            title = title,
            artist = artist,
            isPlaying = playing,
            hasTrack = item != null
        )
        serviceScope.launch {
            if (item == null) {
                lastArtMediaId = null
                withContext(Dispatchers.IO) { File(cacheDir, WIDGET_ART_FILE).delete() }
            } else if (mediaId != lastArtMediaId && artModel != null) {
                lastArtMediaId = mediaId
                withContext(Dispatchers.IO) { writeWidgetArt(artModel) }
            }
            runCatching { BeatsGlanceWidget().updateAll(applicationContext) }
        }
    }

    private suspend fun writeWidgetArt(model: Any) {
        val artFile = File(cacheDir, WIDGET_ART_FILE)
        val req = ImageRequest.Builder(applicationContext)
            .data(model)
            .size(160)
            .allowHardware(false)
            .build()
        val res = runCatching { applicationContext.imageLoader.execute(req) }.getOrNull()
        val bmp = (res as? SuccessResult)?.drawable?.let { it as? BitmapDrawable }?.bitmap
        if (bmp != null) {
            runCatching {
                artFile.outputStream().use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 85, out) }
            }
        } else {
            artFile.delete()
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    // Keep playing when the app is swiped away, but shut down and clear the notification if paused/stopped
    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = mediaSession?.player
        if (p == null ||
            !p.playWhenReady ||
            p.playbackState == Player.STATE_ENDED ||
            p.playbackState == Player.STATE_IDLE ||
            p.mediaItemCount == 0
        ) {
            p?.stop()
            clearNotificationAndStop()
        }
    }

    private fun clearNotificationAndStop() {
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        runCatching {
            (getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)?.cancelAll()
        }
        pauseAllPlayersAndStopSelf()
    }

    override fun onDestroy() {
        prefsListener?.let {
            getSharedPreferences("app_settings", Context.MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(it)
        }
        prefsListener = null
        serviceScope.cancel()
        AudioFx.release()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        runCatching {
            (getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)?.cancelAll()
        }
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }

    companion object {
        const val WIDGET_ART_FILE = "widget_art.jpg"
        const val EXTRA_OPEN_PLAYER = "com.example.offlinemusic.OPEN_PLAYER"
        const val ACTION_TOGGLE = "com.example.offlinemusic.ACTION_WIDGET_TOGGLE"
        const val ACTION_NEXT = "com.example.offlinemusic.ACTION_WIDGET_NEXT"
        const val ACTION_PREV = "com.example.offlinemusic.ACTION_WIDGET_PREV"
    }
}
