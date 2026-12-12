package com.example.jetnews.ui

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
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
import com.example.jetnews.BeatsApplication
import com.example.jetnews.glance.BeatsGlanceWidget
import com.example.jetnews.glance.WidgetStateStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

// --- BACKGROUND NOTIFICATION & LOCKSCREEN SERVICE ---
class MusicPlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val app = application as BeatsApplication
        val onlineRepo = app.onlineRepository
        val settingsStore = app.settingsStore

        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(ONLINE_USER_AGENT)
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

        AudioFx.attach(applicationContext, player.audioSessionId)
        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                AudioFx.attach(applicationContext, audioSessionId)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                syncWidget(player)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                syncWidget(player)
            }

            override fun onPlayerError(error: PlaybackException) {
                val uri = player.currentMediaItem?.localConfiguration?.uri ?: return
                if (uri.scheme == RESOLVE_SCHEME && uri.host == RESOLVE_HOST) {
                    onlineRepo.evictStreamCache(
                        uri.getQueryParameter("source"),
                        uri.getQueryParameter("key")
                    )
                }
            }
        })

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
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
            val items = saved.ids.mapNotNull { id -> (localById[id] ?: onlineById[id])?.toMediaItem() }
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
        WidgetStateStore.save(
            context = applicationContext,
            title = title,
            artist = artist,
            isPlaying = player.isPlaying,
            hasTrack = item != null
        )
        serviceScope.launch {
            runCatching { BeatsGlanceWidget().updateAll(applicationContext) }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    // Keep playing when the app is swiped away, but shut the service down if nothing is playing
    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = mediaSession?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        serviceScope.cancel()
        AudioFx.release()
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }

    companion object {
        const val ACTION_TOGGLE = "com.example.jetnews.ACTION_WIDGET_TOGGLE"
        const val ACTION_NEXT = "com.example.jetnews.ACTION_WIDGET_NEXT"
        const val ACTION_PREV = "com.example.jetnews.ACTION_WIDGET_PREV"

        fun triggerWidgetSync(context: Context, title: String, artist: String, isPlaying: Boolean, hasTrack: Boolean) {
            WidgetStateStore.save(context, title, artist, isPlaying, hasTrack)
        }
    }
}
