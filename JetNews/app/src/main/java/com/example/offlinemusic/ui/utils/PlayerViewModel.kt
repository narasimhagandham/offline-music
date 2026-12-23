package com.example.offlinemusic.ui

import android.app.Application
import android.content.ComponentName
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.offlinemusic.BeatsApplication
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

enum class AppScreen { MAIN, SETTINGS, EQUALIZER, QUEUE, DOWNLOADS }

enum class FavoriteFilter(val label: String) { ALL("All"), OFFLINE("Offline"), ONLINE("Online") }

enum class AppTab(val label: String) {
    DISCOVER("Discover"),
    FOLLOWING("Following"),
    SONGS("Songs"),
    ALBUMS("Albums"),
    FAVORITES("Favorites"),
    PLAYLISTS("Playlists")
}

sealed interface LyricsUiState {
    data object Idle : LyricsUiState
    data object Loading : LyricsUiState
    data class Loaded(val data: LyricsData) : LyricsUiState
    data object NotFound : LyricsUiState
}

class PlayerViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as BeatsApplication
    private val settingsStore = app.settingsStore
    private val store = app.musicStore
    private val repo = app.musicRepository
    val online = app.onlineRepository
    private val lyricsRepo = app.lyricsRepository
    private val downloadManager = app.downloadManager
    private val autoBackupManager = AutoBackupManager(app)

    val downloads: StateFlow<Map<Long, DownloadState>> = downloadManager.states
    val downloadEntries: StateFlow<Map<Long, DownloadEntry>> = downloadManager.entries

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    var settings by mutableStateOf(settingsStore.load())
        private set

    var allSongs by mutableStateOf<List<Song>>(emptyList())
        private set
    var loadingLocal by mutableStateOf(false)
        private set
    var hasAudioPermission by mutableStateOf(false)
        private set

    var favorites by mutableStateOf(store.loadFavorites())
        private set
    var playlists by mutableStateOf(store.loadPlaylists())
        private set
    var onlineFavs by mutableStateOf(store.loadOnlineFavorites())
        private set
    var onlineHistory by mutableStateOf(store.loadOnlineFavorites("online_history"))
        private set
    var onlineCatalog by mutableStateOf(store.loadOnlineCatalog())
        private set
    var playCounts by mutableStateOf(store.loadPlayCounts())
        private set
    var recents by mutableStateOf(store.loadRecents())
        private set
    var recentSearches by mutableStateOf(store.loadRecentSearches())
        private set

    var screen by mutableStateOf(AppScreen.MAIN)
    var equalizerReturnScreen by mutableStateOf(AppScreen.MAIN)
    var equalizerReturnToPlayer by mutableStateOf(false)
    var queueReturnToPlayer by mutableStateOf(false)
    var tab by mutableStateOf(AppTab.DISCOVER)
    var query by mutableStateOf("")
    var searchOpen by mutableStateOf(false)
    var onlineResults by mutableStateOf<Map<OnlineSource, List<OnlineItem>>>(emptyMap())
        private set
    var onlineLoading by mutableStateOf(false)
        private set
    var onlineErrors by mutableStateOf<List<String>>(emptyList())
        private set
    var onlineSongs by mutableStateOf<Map<Long, Song>>(emptyMap())
        private set
    var browse by mutableStateOf<OnlineItem?>(null)
    var browseTracks by mutableStateOf<List<Song>>(emptyList())
        private set
    var browseLoading by mutableStateOf(false)
        private set

    var sort by mutableStateOf(settings.defaultSort)
    var songFilter by mutableStateOf(SongFilter.ALL)
    var favoriteFilter by mutableStateOf(FavoriteFilter.ALL)

    // Discover horizontal shelves cache keyed by language (or "" for all)
    var discoverShelvesCache by mutableStateOf<Map<String, DiscoverShelvesData>>(emptyMap())
        private set
    var discoverLoadingLang by mutableStateOf<String?>(null)
        private set
    var discoverErrorLang by mutableStateOf<String?>(null)
        private set

    // Following cache per channel URL
    var followingCache by mutableStateOf<Map<String, List<Song>>>(emptyMap())
        private set
    var followingLoadingUrls by mutableStateOf<Set<String>>(emptySet())
        private set
    var followingErrorUrls by mutableStateOf<Set<String>>(emptySet())
        private set

    var availableAudioTracks by mutableStateOf<List<AudioTrackOption>>(emptyList())
        private set
    var activeAudioLang by mutableStateOf(settings.preferredAudioLanguage)
        private set
    var playingFromFollowing by mutableStateOf(false)
        private set

    // Navigation shortcut for "Go to Album"
    var pendingAlbumSelection by mutableStateOf<String?>(null)

    var showFullPlayer by mutableStateOf(false)
    var showNewPlaylist by mutableStateOf(false)
    var songToAdd by mutableStateOf<Song?>(null)

    var controller by mutableStateOf<MediaController?>(null)
        private set
    var currentId by mutableStateOf<Long?>(null)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var position by mutableLongStateOf(0L)
        private set
    var shuffle by mutableStateOf(store.loadShuffle())
        private set
    var repeatMode by mutableIntStateOf(store.loadRepeatMode())
        private set
    var speed by mutableFloatStateOf(1f)
        private set
    var queueVersion by mutableIntStateOf(0)
        private set

    var lyricsStates by mutableStateOf<Map<Long, LyricsUiState>>(emptyMap())
        private set

    var lastAutoBackupAt by mutableLongStateOf(store.loadLastAutoBackupAt())
        private set
    var autoBackupLocation by mutableStateOf(autoBackupManager.folderDisplayText())
        private set

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var searchJob: Job? = null
    private var autoBackupJob: Job? = null
    private var lastBackupHash: Int? = null
    private var autoRestoreCompleted = store.isAutoRestoreChecked()
    private var autoRestoreRunning = false
    private var pendingExternalSong: Song? = null
    private var queueRestored = false
    private var localLoadAttempted = false

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(playing: Boolean) {
            isPlaying = playing
            if (!playing) savePlaybackState()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val prevId = currentId
            val id = mediaItem?.mediaId?.toLongOrNull()
            if (id != prevId || mediaItem == null) {
                controller?.takeIf { it.playbackParameters.speed != 1f }?.setPlaybackSpeed(1f)
                speed = 1f
            }
            if (mediaItem != null) {
                playingFromFollowing = mediaItem.isFromFollowing()
            }
            currentId = id
            position = 0L
            if (id != null && reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                recordPlay(id, mediaItem)
            }
            availableAudioTracks = emptyList()
            val fallback = mediaItem?.toSongFallback()
            if (fallback != null) loadAudioTracks(fallback)
            savePlaybackState()
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            queueVersion++
            savePlaybackState()
        }

        override fun onShuffleModeEnabledChanged(enabled: Boolean) {
            shuffle = enabled
            store.saveShuffle(enabled)
        }

        override fun onRepeatModeChanged(mode: Int) {
            repeatMode = mode
            store.saveRepeatMode(mode)
        }

        override fun onPlaybackParametersChanged(params: PlaybackParameters) {
            speed = params.speed
        }

        override fun onPlayerError(error: PlaybackException) {
            val title = controller?.currentMediaItem?.mediaMetadata?.title?.toString() ?: "track"
            emit("Couldn't play \"$title\"")
        }
    }

    init {
        AudioFx.onPersisted = { scheduleAutoBackup() }
        attemptInitialAutoRestore(markCheckedIfMissing = false)
        val token = SessionToken(app, ComponentName(app, MusicPlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching { future.get() }.getOrNull()?.let { ctrl ->
                    controller = ctrl
                    ctrl.addListener(playerListener)
                    syncFromController(ctrl)
                    val external = pendingExternalSong
                    if (external != null) {
                        pendingExternalSong = null
                        queueRestored = true
                        play(external, listOf(external))
                        showFullPlayer = true
                    } else {
                        maybeRestoreQueue()
                    }
                }
            },
            ContextCompat.getMainExecutor(app)
        )
    }

    private fun syncFromController(ctrl: MediaController) {
        if (ctrl.mediaItemCount > 0) {
            currentId = ctrl.currentMediaItem?.mediaId?.toLongOrNull()
            isPlaying = ctrl.isPlaying
            position = ctrl.currentPosition.coerceAtLeast(0L)
            shuffle = ctrl.shuffleModeEnabled
            repeatMode = ctrl.repeatMode
            speed = ctrl.playbackParameters.speed
            playingFromFollowing = ctrl.currentMediaItem?.isFromFollowing() ?: (store.loadQueue()?.fromFollowing == true)
            queueVersion++
        } else {
            ctrl.shuffleModeEnabled = shuffle
            ctrl.repeatMode = repeatMode
        }
    }

    fun onPermissionStatus(granted: Boolean) {
        val changed = hasAudioPermission != granted
        hasAudioPermission = granted
        if (granted && (changed || allSongs.isEmpty())) {
            refreshLocalSongs()
        } else if (!granted) {
            localLoadAttempted = true
            maybeRestoreQueue()
        }
        if (!autoRestoreCompleted) {
            attemptInitialAutoRestore(markCheckedIfMissing = true)
        }
    }

    fun refreshLocalSongs() {
        if (!hasAudioPermission || !settings.offlineSongs) {
            allSongs = emptyList()
            loadingLocal = false
            localLoadAttempted = true
            maybeRestoreQueue()
            return
        }
        viewModelScope.launch {
            loadingLocal = true
            allSongs = withContext(Dispatchers.IO) { repo.getLocalSongs() }
            loadingLocal = false
            localLoadAttempted = true
            maybeRestoreQueue()
        }
    }

    fun verifyDownloads() {
        viewModelScope.launch(Dispatchers.IO) {
            downloadManager.verifyExistingDownloads()
        }
    }

    fun updateSettings(newSettings: AppSettings) {
        updateSettingsInternal(newSettings, triggerBackup = true)
    }

    private fun updateSettingsInternal(newSettings: AppSettings, triggerBackup: Boolean) {
        val prevOffline = settings.offlineSongs
        val prevSort = settings.defaultSort
        settings = newSettings
        activeAudioLang = newSettings.preferredAudioLanguage
        settingsStore.save(newSettings)
        if (!newSettings.offlineSongs && (tab == AppTab.SONGS || tab == AppTab.ALBUMS)) {
            tab = AppTab.DISCOVER
        }
        if (prevSort != newSettings.defaultSort) sort = newSettings.defaultSort
        if (prevOffline != newSettings.offlineSongs) refreshLocalSongs()
        if (triggerBackup) {
            if (newSettings.autoBackup) scheduleAutoBackup() else autoBackupJob?.cancel()
        }
    }

    private fun maybeRestoreQueue() {
        if (queueRestored) return
        val ctrl = controller ?: return
        if (!localLoadAttempted) return
        queueRestored = true
        if (ctrl.mediaItemCount > 0 || !settings.resumeOnLaunch) return

        val saved = store.loadQueue() ?: return
        val localById = allSongs.associateBy { it.id }
        val catalogById = (onlineCatalog + onlineFavs + onlineHistory + saved.onlineSongs).associateBy { it.id }
        onlineSongs = onlineSongs + saved.onlineSongs.associateBy { it.id }
        val items = saved.ids.mapNotNull { id ->
            (localById[id] ?: catalogById[id])?.toMediaItem(fromFollowing = saved.fromFollowing)
        }
        if (items.isEmpty()) return

        val idx = saved.index.coerceIn(0, items.lastIndex)
        ctrl.setMediaItems(items, idx, saved.position.coerceAtLeast(0L))
        ctrl.shuffleModeEnabled = shuffle
        ctrl.repeatMode = repeatMode
        ctrl.prepare()
        playingFromFollowing = saved.fromFollowing
        currentId = items[idx].mediaId.toLongOrNull()
        position = saved.position.coerceAtLeast(0L)
        queueVersion++
    }

    fun savePlaybackState() {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return
        val ids = (0 until c.mediaItemCount).mapNotNull { c.getMediaItemAt(it).mediaId.toLongOrNull() }
        val onlineInQueue = (0 until c.mediaItemCount).mapNotNull { i ->
            val item = c.getMediaItemAt(i)
            val id = item.mediaId.toLongOrNull() ?: return@mapNotNull null
            (onlineSongs[id] ?: item.toSongFallback())?.takeIf { it.remote != null }
        }
        store.saveQueue(ids, c.currentMediaItemIndex, c.currentPosition.coerceAtLeast(0L), onlineInQueue, playingFromFollowing)
    }

    fun updateSearchQuery(newQuery: String) {
        query = newQuery
        triggerSearchIfNeeded(debounceMs = 500L)
    }

    fun submitSearchNow() {
        val q = query.trim()
        if (q.length >= 2) {
            recordSearch(q)
            triggerSearchIfNeeded(debounceMs = 0L)
        }
    }

    fun applyRecentSearch(q: String) {
        query = q
        recordSearch(q)
        triggerSearchIfNeeded(debounceMs = 0L)
    }

    fun removeRecentSearch(q: String) {
        recentSearches = recentSearches.filterNot { it.equals(q, ignoreCase = true) }
        store.saveRecentSearches(recentSearches)
    }

    fun clearRecentSearches() {
        recentSearches = emptyList()
        store.saveRecentSearches(emptyList())
    }

    private fun recordSearch(q: String) {
        recentSearches = (listOf(q) + recentSearches.filterNot { it.equals(q, ignoreCase = true) }).take(10)
        store.saveRecentSearches(recentSearches)
    }

    fun setSearchOpenState(open: Boolean) {
        if (!open) {
            query = ""
            browse = null
        }
        searchOpen = open
        triggerSearchIfNeeded(debounceMs = 500L)
    }

    private fun triggerSearchIfNeeded(debounceMs: Long) {
        searchJob?.cancel()
        val q = query.trim()
        if (!searchOpen || q.length < 2) {
            onlineResults = emptyMap()
            onlineErrors = emptyList()
            onlineLoading = false
            return
        }
        searchJob = viewModelScope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            onlineResults = emptyMap()
            onlineErrors = emptyList()
            browse = null
            val sourcesToQuery = OnlineSource.entries.filter { it.name in settings.enabledSearchSources }
            if (sourcesToQuery.isEmpty()) {
                onlineLoading = false
                emit("Enable at least one search server in Settings")
                return@launch
            }
            onlineLoading = true
            coroutineScope {
                sourcesToQuery.map { src ->
                    launch {
                        try {
                            val r = withContext(Dispatchers.IO) { online.search(src, q) }
                            onlineResults = onlineResults + (src to r)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            onlineErrors = onlineErrors + src.label
                        }
                    }
                }.forEach { it.join() }
            }
            onlineLoading = false
        }
    }

    fun openChannelFromFollowing(channel: FollowedChannel) {
        openOnline(
            OnlineItem(
                source = OnlineSource.YouTube,
                kind = OnlineKind.CHANNEL,
                key = channel.url,
                title = channel.name,
                subtitle = "",
                thumbnail = channel.thumbnail
            )
        )
    }

    fun loadDiscoverShelves(language: String?, force: Boolean = false) {
        val cacheKey = language.orEmpty()
        if (!force && cacheKey in discoverShelvesCache) return

        viewModelScope.launch {
            discoverLoadingLang = cacheKey
            discoverErrorLang = null
            try {
                val shelves = withContext(Dispatchers.IO) {
                    coroutineScope {
                        val topDef = async { runCatching { online.topSongs(language) }.getOrDefault(emptyList()) }
                        val weeklyDef = async { runCatching { online.weeklySongs(language) }.getOrDefault(emptyList()) }
                        val latestDef = async { runCatching { online.latestSongs(language) }.getOrDefault(emptyList()) }
                        val chartsDef = async {
                            runCatching { online.discoverPlaylistsAndCharts(language) }.getOrDefault(emptyList())
                        }
                        val rawTop = topDef.await().map { it.toSong() }.distinctBy { it.id }
                        val rawWeekly = weeklyDef.await().map { it.toSong() }.distinctBy { it.id }
                        val rawLatest = latestDef.await().map { it.toSong() }.distinctBy { it.id }

                        val usedTitles = HashSet<String>()
                        fun takeUnique(list: List<Song>, limit: Int): List<Song> {
                            val out = ArrayList<Song>(minOf(list.size, limit))
                            for (song in list) {
                                val k = normalizeTrackDedupKey(song.title)
                                if (usedTitles.add(k)) {
                                    out += song
                                    if (out.size >= limit) break
                                }
                            }
                            return out
                        }

                        val top20 = takeUnique(rawTop, 20)
                        val weekly = takeUnique(rawWeekly, 20)
                        val newReleases = takeUnique(rawLatest, 20)
                        val data = DiscoverShelvesData(
                            top20 = top20,
                            weekly = weekly,
                            newReleases = newReleases,
                            charts = chartsDef.await()
                        )
                        if (data.isEmpty) error("Empty discover result")
                        data
                    }
                }
                discoverShelvesCache = discoverShelvesCache + (cacheKey to shelves)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                discoverErrorLang = cacheKey
            } finally {
                if (discoverLoadingLang == cacheKey) discoverLoadingLang = null
            }
        }
    }

    fun playExternalUri(uri: Uri) {
        viewModelScope.launch {
            val song = withContext(Dispatchers.IO) { buildSongFromExternalUri(uri) }
            screen = AppScreen.MAIN
            showFullPlayer = true
            val ctrl = controller
            if (ctrl != null) {
                queueRestored = true
                play(song, listOf(song))
            } else {
                pendingExternalSong = song
            }
        }
    }

    private fun buildSongFromExternalUri(uri: Uri): Song {
        var displayName = ""
        runCatching {
            app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) displayName = c.getString(idx).orEmpty()
                }
            }
        }
        if (displayName.isBlank()) {
            displayName = uri.lastPathSegment.orEmpty().substringAfterLast('/')
        }
        val fallbackTitle = displayName.substringBeforeLast('.').ifBlank { "Audio file" }

        var title = ""
        var artist = ""
        var album = ""
        var durationMs = 0L
        val mmr = MediaMetadataRetriever()
        runCatching {
            mmr.setDataSource(app, uri)
            title = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty()
            artist = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty()
            album = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty()
            durationMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        }
        runCatching { mmr.release() }

        return Song(
            id = -((uri.toString().hashCode().toLong() and 0x7fffffffL) + 10_000_000L),
            title = title.ifBlank { fallbackTitle },
            artist = artist.ifBlank { "Local file" },
            album = album,
            duration = durationMs.coerceAtLeast(0L),
            uri = uri,
            artUri = Uri.EMPTY
        )
    }

    fun navigateBackFromSubScreen() {
        when (screen) {
            AppScreen.EQUALIZER -> {
                val reopen = equalizerReturnToPlayer
                equalizerReturnToPlayer = false
                screen = equalizerReturnScreen
                if (reopen) showFullPlayer = true
            }
            AppScreen.QUEUE -> {
                val reopen = queueReturnToPlayer
                queueReturnToPlayer = false
                screen = AppScreen.MAIN
                if (reopen) showFullPlayer = true
            }
            AppScreen.SETTINGS, AppScreen.DOWNLOADS -> screen = AppScreen.MAIN
            AppScreen.MAIN -> Unit
        }
    }

    fun loadFollowingChannel(channel: FollowedChannel, force: Boolean = false) {
        val url = channel.url
        if (!force && (url in followingCache || url in followingLoadingUrls)) return
        viewModelScope.launch {
            followingLoadingUrls = followingLoadingUrls + url
            followingErrorUrls = followingErrorUrls - url
            try {
                val items = withContext(Dispatchers.IO) { online.channelVideos(channel).take(15) }
                val songs = items.map { it.toSong() }.distinctBy { it.id }
                followingCache = followingCache + (url to songs)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                followingErrorUrls = followingErrorUrls + url
            } finally {
                followingLoadingUrls = followingLoadingUrls - url
            }
        }
    }

    fun refreshFollowingAll() {
        settings.followedChannels.forEach { ch ->
            loadFollowingChannel(ch, force = true)
        }
    }

    fun loadAudioTracks(song: Song) {
        if (song.remote != OnlineSource.YouTube.name && song.remote != OnlineSource.YouTubeMusic.name) {
            availableAudioTracks = emptyList()
            return
        }
        viewModelScope.launch {
            val tracks = withContext(Dispatchers.IO) { online.getAudioTracks(song.remote, song.remoteKey) }
            if (currentId == song.id) {
                availableAudioTracks = tracks
            }
        }
    }

    fun selectAudioLanguage(langCode: String, currentSong: Song? = null) {
        activeAudioLang = langCode
        updateSettings(settings.copy(preferredAudioLanguage = langCode))
        val ctrl = controller ?: return
        val song = currentSong ?: return
        if (song.remote != OnlineSource.YouTube.name && song.remote != OnlineSource.YouTubeMusic.name) return
        val idx = ctrl.currentMediaItemIndex
        if (idx < 0 || idx >= ctrl.mediaItemCount) return
        val savedPos = ctrl.currentPosition.coerceAtLeast(0L)
        val wasPlaying = ctrl.isPlaying || ctrl.playWhenReady
        ctrl.replaceMediaItem(idx, song.toMediaItem(langOverride = langCode, fromFollowing = playingFromFollowing))
        ctrl.seekTo(idx, savedPos)
        ctrl.prepare()
        if (wasPlaying) ctrl.play()
        emit("Audio language: ${audioLanguageLabel(langCode)}")
    }

    private fun rememberOnlineMetadata(songs: List<Song>) {
        val remoteList = songs.filter { it.remote != null }
        if (remoteList.isEmpty()) return
        onlineSongs = onlineSongs + remoteList.associateBy { it.id }
        val merged = (onlineCatalog + remoteList.map { it.copy(uri = android.net.Uri.EMPTY) }).distinctBy { it.id }
        val trimmed = merged.takeLast(500)
        onlineCatalog = trimmed
        viewModelScope.launch(Dispatchers.IO) {
            store.saveOnlineCatalog(trimmed)
        }
    }

    private fun recordPlay(id: Long, mediaItem: MediaItem? = null) {
        playCounts = playCounts + (id to ((playCounts[id] ?: 0) + 1))
        recents = (listOf(id) + recents.filter { it != id }).take(50)
        store.savePlayCounts(playCounts)
        store.saveRecents(recents)
        val remoteSong = onlineSongs[id] ?: mediaItem?.toSongFallback()?.takeIf { it.remote != null }
        remoteSong?.let { s ->
            val updated = (listOf(s.copy(uri = android.net.Uri.EMPTY)) + onlineHistory.filter { it.id != id }).take(200)
            onlineHistory = updated
            viewModelScope.launch(Dispatchers.IO) {
                store.saveOnlineFavorites(updated, "online_history")
            }
        }
    }

    fun play(song: Song, queue: List<Song>) {
        playInternal(song, queue, fromFollowing = false)
    }

    fun playFromFollowing(song: Song, queue: List<Song>) {
        playInternal(song, queue, fromFollowing = true)
    }

    private fun playInternal(song: Song, queue: List<Song>, fromFollowing: Boolean) {
        val ctrl = controller ?: return
        val list = if (queue.isEmpty()) listOf(song) else queue
        rememberOnlineMetadata(list + song)
        val startIndex = list.indexOfFirst { it.id == song.id }.coerceAtLeast(0)
        val items = list.map { it.toMediaItem(fromFollowing = fromFollowing) }
        playingFromFollowing = fromFollowing
        if (ctrl.playbackParameters.speed != 1f) ctrl.setPlaybackSpeed(1f)
        speed = 1f
        ctrl.setMediaItems(items, startIndex, 0L)
        ctrl.prepare()
        ctrl.play()
        currentId = song.id
        position = 0L
        recordPlay(song.id)
        savePlaybackState()
    }

    fun shuffleAll(list: List<Song>) {
        if (list.isEmpty()) return
        val shuffled = list.shuffled()
        playInternal(shuffled.first(), shuffled, fromFollowing = false)
    }

    fun shuffleFromFollowing(list: List<Song>) {
        if (list.isEmpty()) return
        val shuffled = list.shuffled()
        playInternal(shuffled.first(), shuffled, fromFollowing = true)
    }

    fun openOnline(item: OnlineItem) {
        browse = item
        browseTracks = emptyList()
        browseLoading = true
        viewModelScope.launch {
            try {
                browseTracks = withContext(Dispatchers.IO) { online.browse(item) }
                    .map { it.toSong() }
                    .distinctBy { it.id }
            } catch (_: Exception) {
                emit("Couldn't open \"${item.title}\"")
            }
            browseLoading = false
        }
    }

    fun togglePlay() {
        controller?.let { if (it.isPlaying) it.pause() else it.play() }
    }

    fun skipNext() {
        controller?.takeIf { it.hasNextMediaItem() }?.seekToNextMediaItem()
    }

    fun skipPrev() {
        controller?.let {
            if (it.currentPosition > 3000 || !it.hasPreviousMediaItem()) it.seekTo(0L) else it.seekToPreviousMediaItem()
        }
    }

    fun seekTo(posMs: Long) {
        position = posMs
        controller?.seekTo(posMs)
    }

    fun playNext(song: Song) {
        val ctrl = controller ?: return
        if (ctrl.mediaItemCount == 0) {
            play(song, listOf(song))
            return
        }
        rememberOnlineMetadata(listOf(song))
        ctrl.addMediaItem(ctrl.currentMediaItemIndex + 1, song.toMediaItem())
        emit("Playing next: ${song.title}")
    }

    fun addToQueue(song: Song) {
        val ctrl = controller ?: return
        if (ctrl.mediaItemCount == 0) {
            play(song, listOf(song))
            return
        }
        rememberOnlineMetadata(listOf(song))
        ctrl.addMediaItem(song.toMediaItem())
        emit("Added to queue: ${song.title}")
    }

    fun playNextList(songs: List<Song>) {
        if (songs.isEmpty()) {
            emit("No tracks to add")
            return
        }
        val ctrl = controller ?: return
        if (ctrl.mediaItemCount == 0) {
            play(songs.first(), songs)
            return
        }
        rememberOnlineMetadata(songs)
        ctrl.addMediaItems(ctrl.currentMediaItemIndex + 1, songs.map { it.toMediaItem() })
        savePlaybackState()
        emit("Playing ${songs.size} songs next")
    }

    fun addListToQueue(songs: List<Song>) {
        if (songs.isEmpty()) {
            emit("No tracks to add")
            return
        }
        val ctrl = controller ?: return
        if (ctrl.mediaItemCount == 0) {
            play(songs.first(), songs)
            return
        }
        rememberOnlineMetadata(songs)
        ctrl.addMediaItems(songs.map { it.toMediaItem() })
        savePlaybackState()
        emit("Added ${songs.size} songs to queue")
    }

    fun handleCollectionAction(item: OnlineItem, action: CollectionAction) {
        if (item.kind != OnlineKind.ALBUM && item.kind != OnlineKind.PLAYLIST) return
        emit("Loading \"${item.title}\"…")
        viewModelScope.launch {
            val tracks = runCatching {
                withContext(Dispatchers.IO) { online.browse(item) }
                    .map { it.toSong() }
                    .distinctBy { it.id }
            }.getOrElse {
                emit("Couldn't load \"${item.title}\"")
                return@launch
            }
            when (action) {
                CollectionAction.PLAY_NOW -> if (tracks.isNotEmpty()) play(tracks.first(), tracks) else emit("No tracks found")
                CollectionAction.PLAY_NEXT -> playNextList(tracks)
                CollectionAction.ADD_TO_QUEUE -> addListToQueue(tracks)
            }
        }
    }

    fun exportAllBackupJson(): String {
        val catalogForPlaylists = (onlineCatalog + onlineFavs + onlineHistory + onlineSongs.values).distinctBy { it.id }
        return exportSettingsJson(
            settings = settings,
            fx = AudioFx.settings,
            favoriteIds = favorites,
            onlineFavorites = onlineFavs,
            playlists = playlists,
            onlineCatalog = catalogForPlaylists
        )
    }

    fun importAllBackupJson(raw: String): Boolean = applyBackupJson(raw, fromAutoRestore = false)

    private fun applyBackupJson(raw: String, fromAutoRestore: Boolean): Boolean {
        val backup = importSettingsJson(raw) ?: return false
        updateSettingsInternal(backup.settings, triggerBackup = false)
        backup.fx?.let { fx ->
            AudioFx.update(fx)
            AudioFx.onPersisted = null
            AudioFx.persist()
            AudioFx.onPersisted = { scheduleAutoBackup() }
        }
        backup.favoriteIds?.let { ids ->
            favorites = ids
            store.saveFavorites(ids)
        }
        backup.onlineFavorites?.let { list ->
            onlineFavs = list
            store.saveOnlineFavorites(list)
        }
        backup.playlists?.let { list ->
            playlists = list
            store.savePlaylists(list)
        }
        backup.onlineCatalog?.let { list ->
            val merged = (onlineCatalog + list).distinctBy { it.id }.takeLast(500)
            onlineCatalog = merged
            onlineSongs = onlineSongs + list.associateBy { it.id }
            store.saveOnlineCatalog(merged)
        }
        lastBackupHash = exportAllBackupJson().hashCode()
        if (!fromAutoRestore && backup.settings.autoBackup) {
            scheduleAutoBackup(delayMs = 500L)
        }
        return true
    }

    private fun isUserStateEmpty(): Boolean =
        favorites.isEmpty() && onlineFavs.isEmpty() && playlists.isEmpty() && recents.isEmpty()

    private fun attemptInitialAutoRestore(markCheckedIfMissing: Boolean) {
        if (autoRestoreCompleted || autoRestoreRunning) return
        if (!isUserStateEmpty()) {
            autoRestoreCompleted = true
            store.setAutoRestoreChecked(true)
            return
        }
        autoRestoreRunning = true
        viewModelScope.launch {
            try {
                val found = withContext(Dispatchers.IO) { autoBackupManager.findLatestBackupJson() }
                if (found != null && isUserStateEmpty() && applyBackupJson(found.json, fromAutoRestore = true)) {
                    autoRestoreCompleted = true
                    store.setAutoRestoreChecked(true)
                    autoBackupLocation = autoBackupManager.folderDisplayText()
                    if (hasAudioPermission && settings.offlineSongs) refreshLocalSongs()
                    emit("Restored backup from ${found.label}")
                } else if (markCheckedIfMissing) {
                    autoRestoreCompleted = true
                    store.setAutoRestoreChecked(true)
                }
            } finally {
                autoRestoreRunning = false
            }
        }
    }

    fun scheduleAutoBackup(delayMs: Long = 2_500L) {
        if (!settings.autoBackup) {
            autoBackupJob?.cancel()
            return
        }
        autoBackupJob?.cancel()
        autoBackupJob = viewModelScope.launch {
            delay(delayMs)
            writeAutoBackupNow()
        }
    }

    fun flushAutoBackupIfPending() {
        val job = autoBackupJob ?: return
        if (!job.isActive || !settings.autoBackup) return
        job.cancel()
        viewModelScope.launch(NonCancellable) {
            writeAutoBackupNow()
        }
    }

    private suspend fun writeAutoBackupNow() {
        val json = exportAllBackupJson()
        val hash = json.hashCode()
        if (hash == lastBackupHash) return
        val ok = withContext(Dispatchers.IO) { autoBackupManager.writeAutoBackup(json) }
        if (ok) {
            lastBackupHash = hash
            val now = System.currentTimeMillis()
            lastAutoBackupAt = now
            store.saveLastAutoBackupAt(now)
            autoBackupLocation = autoBackupManager.folderDisplayText()
        }
    }

    fun setAutoBackupFolder(treeUri: Uri): Boolean {
        val ok = autoBackupManager.setBackupFolder(treeUri)
        if (!ok) return false
        autoBackupLocation = autoBackupManager.folderDisplayText()
        viewModelScope.launch {
            if (isUserStateEmpty()) {
                val found = withContext(Dispatchers.IO) { autoBackupManager.findLatestBackupJson() }
                if (found != null && applyBackupJson(found.json, fromAutoRestore = true)) {
                    autoRestoreCompleted = true
                    store.setAutoRestoreChecked(true)
                    emit("Restored backup from ${found.label}")
                    return@launch
                }
            }
            if (settings.autoBackup) {
                lastBackupHash = null
                writeAutoBackupNow()
            }
        }
        return true
    }

    fun toggleFav(song: Song) {
        if (song.remote != null) {
            rememberOnlineMetadata(listOf(song))
            val favIds = onlineFavs.map { it.id }.toSet()
            onlineFavs = if (song.id in favIds) {
                onlineFavs.filterNot { it.id == song.id }
            } else {
                onlineFavs + song.copy(isFavorite = true, uri = android.net.Uri.EMPTY)
            }
            store.saveOnlineFavorites(onlineFavs)
            scheduleAutoBackup()
            return
        }
        favorites = if (song.id in favorites) favorites - song.id else favorites + song.id
        store.saveFavorites(favorites)
        scheduleAutoBackup()
    }

    fun createPlaylist(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        updatePlaylists(playlists + Playlist(UUID.randomUUID().toString(), trimmed, emptyList()))
    }

    fun renamePlaylist(id: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        updatePlaylists(playlists.map { if (it.id == id) it.copy(name = trimmed) else it })
    }

    fun addSongToPlaylist(playlistId: String, song: Song) {
        val pl = playlists.firstOrNull { it.id == playlistId } ?: return
        if (song.id in pl.songIds) {
            emit("Already in ${pl.name}")
            return
        }
        if (song.remote != null) rememberOnlineMetadata(listOf(song))
        updatePlaylists(playlists.map { if (it.id == playlistId) it.copy(songIds = it.songIds + song.id) else it })
        emit("Added to ${pl.name}")
    }

    fun removeSongFromPlaylist(playlistId: String, songId: Long) {
        updatePlaylists(playlists.map { if (it.id == playlistId) it.copy(songIds = it.songIds - songId) else it })
    }

    fun movePlaylistSong(playlistId: String, fromIndex: Int, toIndex: Int) {
        updatePlaylists(
            playlists.map { pl ->
                if (pl.id != playlistId) {
                    pl
                } else if (fromIndex !in pl.songIds.indices || toIndex !in pl.songIds.indices) {
                    pl
                } else {
                    val mutable = pl.songIds.toMutableList()
                    val moved = mutable.removeAt(fromIndex)
                    mutable.add(toIndex, moved)
                    pl.copy(songIds = mutable)
                }
            }
        )
    }

    fun cancelDownload(songId: Long) {
        downloadManager.cancel(songId)
        emit("Download cancelled")
    }

    fun clearFinishedDownloads() {
        downloadManager.clearFinished()
    }

    fun deletePlaylist(id: String) {
        updatePlaylists(playlists.filterNot { it.id == id })
    }

    private fun updatePlaylists(list: List<Playlist>) {
        playlists = list
        store.savePlaylists(list)
        scheduleAutoBackup()
    }

    fun toggleShuffle() {
        controller?.shuffleModeEnabled = !shuffle
    }

    fun cycleRepeatMode() {
        controller?.repeatMode = when (repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun setPlaybackSpeed(newSpeed: Float) {
        val clamped = newSpeed.coerceIn(0.5f, 2.0f)
        controller?.setPlaybackSpeed(clamped)
        speed = clamped
    }

    fun clearQueue() {
        controller?.let {
            if (it.playbackParameters.speed != 1f) it.setPlaybackSpeed(1f)
            it.clearMediaItems()
        }
        playingFromFollowing = false
        currentId = null
        position = 0L
        speed = 1f
        store.clearQueue()
    }

    fun shuffleQueue() {
        val ctrl = controller ?: return
        val count = ctrl.mediaItemCount
        if (count <= 1) return
        val currentIdx = ctrl.currentMediaItemIndex.coerceIn(0, count - 1)
        val currentItem = ctrl.getMediaItemAt(currentIdx)
        val others = (0 until count).filter { it != currentIdx }.map { ctrl.getMediaItemAt(it) }.shuffled()
        val pos = ctrl.currentPosition.coerceAtLeast(0L)
        val wasPlaying = ctrl.isPlaying || ctrl.playWhenReady
        ctrl.setMediaItems(listOf(currentItem) + others, 0, pos)
        ctrl.prepare()
        if (wasPlaying) ctrl.play()
        emit("Queue shuffled")
    }

    fun downloadSong(song: Song) {
        if (song.remote == null) return
        if (downloadManager.isDownloaded(song.id)) {
            emit("\"${song.title}\" is already downloaded")
            return
        }
        emit("Downloading \"${song.title}\"…")
        downloadManager.enqueue(song) { outcome ->
            viewModelScope.launch {
                when (outcome) {
                    is DownloadOutcome.Saved -> {
                        emit(outcome.message)
                        refreshLocalSongs()
                    }
                    is DownloadOutcome.AlreadyExists -> {
                        emit(outcome.message)
                        refreshLocalSongs()
                    }
                    is DownloadOutcome.Failed -> emit(outcome.reason)
                }
            }
        }
    }

    fun loadLyrics(song: Song) {
        val existing = lyricsStates[song.id]
        if (existing is LyricsUiState.Loading || existing is LyricsUiState.Loaded) return
        lyricsStates = lyricsStates + (song.id to LyricsUiState.Loading)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { lyricsRepo.getLyrics(song) }
            val state = if (result != null && !result.isEmpty) {
                LyricsUiState.Loaded(result)
            } else {
                LyricsUiState.NotFound
            }
            lyricsStates = lyricsStates + (song.id to state)
        }
    }

    fun syncPositionOnce() {
        controller?.let { position = it.currentPosition.coerceAtLeast(0L) }
    }

    fun emit(msg: String) {
        _events.tryEmit(msg)
    }

    override fun onCleared() {
        AudioFx.onPersisted = null
        controller?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        super.onCleared()
    }
}
