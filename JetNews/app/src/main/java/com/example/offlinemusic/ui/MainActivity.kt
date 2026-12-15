package com.example.offlinemusic.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val vm: PlayerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)
        setContent {
            val ctx = LocalContext.current
            val settings = vm.settings
            val systemDark = isSystemInDarkTheme()
            val dark = when (settings.theme) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK, ThemeMode.AMOLED -> true
            }
            MaterialTheme(colorScheme = buildColorScheme(ctx, settings, dark)) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    MusicAppScreen(vm)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(MusicPlaybackService.EXTRA_OPEN_PLAYER, false)) {
            intent.removeExtra(MusicPlaybackService.EXTRA_OPEN_PLAYER)
            vm.screen = AppScreen.MAIN
            vm.showFullPlayer = true
        } else if (intent.action == Intent.ACTION_VIEW && intent.data != null) {
            vm.playExternalUri(intent.data!!)
        }
    }
}

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun MusicAppScreen(vm: PlayerViewModel) {
    val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    val permState = rememberPermissionState(perm)

    LaunchedEffect(Unit) {
        if (!permState.status.isGranted) permState.launchPermissionRequest()
    }

    LaunchedEffect(permState.status.isGranted) {
        vm.onPermissionStatus(permState.status.isGranted)
    }

    // Android 13+ hides the playback notification unless this is granted
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val notifState = rememberPermissionState(Manifest.permission.POST_NOTIFICATIONS)
        LaunchedEffect(permState.status.isGranted) {
            if (!notifState.status.isGranted) notifState.launchPermissionRequest()
        }
    }

    MusicContent(
        vm = vm,
        hasAudioPermission = permState.status.isGranted,
        onRequestAudioPermission = { permState.launchPermissionRequest() }
    )
}

@Composable
private fun PermissionPromptCard(onGrant: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Default.MusicNote, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text(
            "Audio Permission Needed for Local Music",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Allow access to your audio files to browse local songs and albums. Online Discover, Following, and Search work without this permission.",
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onGrant) { Text("Grant Permission") }
    }
}

private fun shareSong(ctx: Context, song: Song) {
    val intent = if (song.remote == null) {
        Intent(Intent.ACTION_SEND).apply {
            type = "audio/*"
            putExtra(Intent.EXTRA_STREAM, song.uri)
            putExtra(Intent.EXTRA_SUBJECT, song.title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    } else {
        val link = if (song.remoteKey.startsWith("http")) "\n${song.remoteKey}" else ""
        Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "${song.title} — ${song.artist}$link")
        }
    }
    ctx.startActivity(Intent.createChooser(intent, "Share \"${song.title}\""))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicContent(
    vm: PlayerViewModel,
    hasAudioPermission: Boolean,
    onRequestAudioPermission: () -> Unit
) {
    val ctx = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val downloads by vm.downloads.collectAsState()
    val downloadEntries by vm.downloadEntries.collectAsState()

    var pendingDeleteLegacy by remember { mutableStateOf<Song?>(null) }
    val deleteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            vm.emit("Deleted from device")
            vm.refreshLocalSongs()
            vm.verifyDownloads()
        }
    }

    fun requestDeleteSong(song: Song) {
        if (song.remote != null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val pi = MediaStore.createDeleteRequest(ctx.contentResolver, listOf(song.uri))
            deleteLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
        } else {
            pendingDeleteLegacy = song
        }
    }

    LaunchedEffect(Unit) {
        vm.events.collect { msg -> snackbar.showSnackbar(msg) }
    }

    val settings = vm.settings
    val allSongs = vm.allSongs
    val favorites = vm.favorites
    val onlineFavs = vm.onlineFavs
    val onlineFavIds = remember(onlineFavs) { onlineFavs.map { it.id }.toSet() }
    val onlineHistory = vm.onlineHistory
    val onlineCatalog = vm.onlineCatalog
    val playCounts = vm.playCounts
    val recents = vm.recents
    val playlists = vm.playlists

    val songs = remember(allSongs, favorites, settings.minDurationSec, settings.hiddenFolders) {
        allSongs
            .filter { it.duration >= settings.minDurationSec * 1000L && it.folder !in settings.hiddenFolders }
            .map { it.copy(isFavorite = it.id in favorites) }
    }
    val songsById = remember(songs) { songs.associateBy { it.id } }
    val onlineCatalogById = remember(onlineCatalog, onlineFavs, onlineHistory, vm.onlineSongs, onlineFavIds) {
        (onlineCatalog + onlineHistory + onlineFavs + vm.onlineSongs.values)
            .associateBy { it.id }
            .mapValues { (_, s) -> s.copy(isFavorite = s.id in onlineFavIds) }
    }
    val allSongsById = remember(songsById, onlineCatalogById) { onlineCatalogById + songsById }

    val historyById = remember(onlineHistory) { onlineHistory.associateBy { it.id } }
    val onlineRecents = remember(recents, historyById) { recents.mapNotNull { historyById[it] } }
    val onlineMost = remember(playCounts, onlineHistory) {
        onlineHistory.filter { (playCounts[it.id] ?: 0) > 0 }.sortedByDescending { playCounts[it.id] ?: 0 }
    }
    val folders = remember(allSongs) {
        allSongs.groupingBy { it.folder }.eachCount().toList().sortedBy { it.first.lowercase() }
    }

    val visibleTabs = remember(settings.offlineSongs) {
        buildList {
            add(AppTab.DISCOVER)
            add(AppTab.FOLLOWING)
            if (settings.offlineSongs) {
                add(AppTab.SONGS)
                add(AppTab.ALBUMS)
            }
            add(AppTab.FAVORITES)
            add(AppTab.PLAYLISTS)
        }
    }

    LaunchedEffect(visibleTabs) {
        if (vm.tab !in visibleTabs) vm.tab = AppTab.DISCOVER
    }

    var sortMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    var resumed by remember { mutableStateOf(true) }

    val currentId = vm.currentId
    val isPlaying = vm.isPlaying
    val currentSong = currentId?.let { id ->
        songsById[id]
            ?: onlineCatalogById[id]
            ?: vm.controller?.currentMediaItem?.toSongFallback(isFavorite = id in favorites || id in onlineFavIds)
    }

    // Track whether the app is on screen; also re-verify local downloads on resume
    DisposableEffect(ctx) {
        val owner = ctx as? LifecycleOwner
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumed = true
                vm.verifyDownloads()
                if (hasAudioPermission && settings.offlineSongs) vm.refreshLocalSongs()
            }
            if (event == Lifecycle.Event.ON_PAUSE) resumed = false
            if (event == Lifecycle.Event.ON_STOP) {
                vm.savePlaybackState()
                vm.flushAutoBackupIfPending()
            }
        }
        owner?.lifecycle?.addObserver(observer)
        onDispose { owner?.lifecycle?.removeObserver(observer) }
    }

    // Poll only while audible and on screen; otherwise the CPU is free to sleep
    LaunchedEffect(vm.controller, isPlaying, resumed, vm.showFullPlayer, settings.lowPower) {
        vm.syncPositionOnce()
        val interval = when {
            settings.lowPower -> if (vm.showFullPlayer) 1000L else 2000L
            vm.showFullPlayer -> 250L
            else -> 1000L
        }
        while (isPlaying && resumed) {
            delay(interval)
            vm.syncPositionOnce()
        }
    }

    val actions = remember(vm, settings.offlineSongs) {
        SongActions(
            onFavorite = { vm.toggleFav(it) },
            onPlayNext = { vm.playNext(it) },
            onAddToQueue = { vm.addToQueue(it) },
            onAddToPlaylist = { vm.songToAdd = it },
            onShare = { shareSong(ctx, it) },
            onGoToAlbum = if (settings.offlineSongs) {
                { album ->
                    vm.setSearchOpenState(false)
                    vm.tab = AppTab.ALBUMS
                    vm.pendingAlbumSelection = album
                }
            } else {
                null
            },
            onDeleteLocal = { requestDeleteSong(it) },
            onPlayNowAll = { if (it.isNotEmpty()) vm.play(it.first(), it) },
            onPlayNextAll = { vm.playNextList(it) },
            onAddAllToQueue = { vm.addListToQueue(it) }
        )
    }

    val downloadMenu: (Song) -> (@Composable (dismiss: () -> Unit) -> Unit) = { song ->
        { dismiss ->
            if (song.remote != null) {
                when (val dState = downloads[song.id]) {
                    is DownloadState.Running -> DropdownMenuItem(
                        text = { Text("Downloading ${(dState.progress * 100).toInt()}%") },
                        enabled = false,
                        onClick = { dismiss() }
                    )
                    is DownloadState.Completed -> DropdownMenuItem(
                        text = { Text("Downloaded") },
                        leadingIcon = { Icon(Icons.Default.CheckCircle, null) },
                        enabled = false,
                        onClick = { dismiss() }
                    )
                    else -> DropdownMenuItem(
                        text = { Text("Download") },
                        onClick = {
                            dismiss()
                            vm.downloadSong(song)
                        }
                    )
                }
            }
        }
    }

    val library = remember(songs, vm.query, vm.sort) {
        val q = vm.query.trim()
        val filtered = if (q.isEmpty()) songs else songs.filter {
            it.title.contains(q, true) || it.artist.contains(q, true) || it.album.contains(q, true)
        }
        when (vm.sort) {
            SortOrder.TITLE -> filtered.sortedBy { it.title.lowercase() }
            SortOrder.ARTIST -> filtered.sortedBy { it.artist.lowercase() }
            SortOrder.DURATION -> filtered.sortedByDescending { it.duration }
            SortOrder.RECENT -> filtered.sortedByDescending { it.dateAdded }
        }
    }

    val songsTabList = remember(library, vm.songFilter, recents, playCounts, songsById, vm.query) {
        val q = vm.query.trim()
        fun matches(s: Song) = q.isEmpty() || s.title.contains(q, true) || s.artist.contains(q, true) || s.album.contains(q, true)
        when (vm.songFilter) {
            SongFilter.ALL -> library
            SongFilter.RECENT -> recents.mapNotNull { songsById[it] }.filter(::matches)
            SongFilter.MOST -> songs.filter { (playCounts[it.id] ?: 0) > 0 && matches(it) }
                .sortedByDescending { playCounts[it.id] ?: 0 }
        }
    }

    BackHandler(enabled = vm.screen != AppScreen.MAIN) {
        vm.navigateBackFromSubScreen()
    }
    BackHandler(enabled = vm.screen == AppScreen.MAIN && vm.browse != null) { vm.browse = null }
    BackHandler(enabled = vm.screen == AppScreen.MAIN && vm.searchOpen && vm.browse == null) {
        vm.setSearchOpenState(false)
    }

    when (vm.screen) {
        AppScreen.SETTINGS -> SettingsScreen(
            settings = settings,
            folders = folders,
            autoBackupLocation = vm.autoBackupLocation,
            lastAutoBackupAt = vm.lastAutoBackupAt,
            onChange = { vm.updateSettings(it) },
            onOpenEqualizer = {
                vm.equalizerReturnScreen = AppScreen.SETTINGS
                vm.equalizerReturnToPlayer = false
                vm.screen = AppScreen.EQUALIZER
            },
            onSelectAutoBackupFolder = { vm.setAutoBackupFolder(it) },
            onExportBackup = { vm.exportAllBackupJson() },
            onImportBackup = { vm.importAllBackupJson(it) },
            onBack = { vm.navigateBackFromSubScreen() }
        )

        AppScreen.EQUALIZER -> EqualizerScreen(onBack = { vm.navigateBackFromSubScreen() })

        AppScreen.DOWNLOADS -> DownloadsScreen(
            entries = downloadEntries.values.toList(),
            onCancel = { vm.cancelDownload(it) },
            onRetry = { vm.downloadSong(it) },
            onClearFinished = { vm.clearFinishedDownloads() },
            onBack = { vm.navigateBackFromSubScreen() }
        )

        AppScreen.QUEUE -> {
            val items = remember(vm.queueVersion, vm.controller) {
                vm.controller?.let { c ->
                    (0 until c.mediaItemCount).map { i ->
                        val m = c.getMediaItemAt(i)
                        val dur = m.toSongFallback()?.duration ?: 0L
                        QueueItem(
                            m.mediaId,
                            m.mediaMetadata.title?.toString().orEmpty(),
                            m.mediaMetadata.artist?.toString().orEmpty(),
                            m.mediaMetadata.artworkUri,
                            dur
                        )
                    }
                } ?: emptyList()
            }
            val index = remember(currentId, vm.queueVersion, vm.controller) {
                vm.controller?.currentMediaItemIndex ?: -1
            }
            QueueScreen(
                items = items,
                currentIndex = index,
                onPlayAt = { i ->
                    vm.controller?.let {
                        it.seekTo(i, 0L)
                        it.play()
                    }
                },
                onRemove = { vm.controller?.removeMediaItem(it) },
                onMove = { from, to -> vm.controller?.moveMediaItem(from, to) },
                onShuffle = { vm.shuffleQueue() },
                onClear = { vm.clearQueue() },
                onBack = { vm.navigateBackFromSubScreen() }
            )
        }

        AppScreen.MAIN -> Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(
                    title = {
                        if (vm.searchOpen) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                TextField(
                                    value = vm.query,
                                    onValueChange = { vm.updateSearchQuery(it) },
                                    placeholder = { Text("Search songs or paste Spotify link", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = { vm.submitSearchNow() }),
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = TextFieldDefaults.colors(
                                        focusedContainerColor = Color.Transparent,
                                        unfocusedContainerColor = Color.Transparent,
                                        focusedIndicatorColor = Color.Transparent,
                                        unfocusedIndicatorColor = Color.Transparent
                                    )
                                )
                            }
                        } else {
                            Text("Beats", fontWeight = FontWeight.Bold)
                        }
                    },
                    actions = {
                        IconButton(onClick = { vm.setSearchOpenState(!vm.searchOpen) }) {
                            Icon(if (vm.searchOpen) Icons.Default.Close else Icons.Default.Search, "Search")
                        }
                        Box {
                            IconButton(onClick = { sortMenu = true }) {
                                Icon(Icons.AutoMirrored.Filled.Sort, "Sort")
                            }
                            DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                                SortOrder.entries.forEach { order ->
                                    DropdownMenuItem(
                                        text = { Text(order.label) },
                                        leadingIcon = { if (order == vm.sort) Icon(Icons.Default.Check, null) },
                                        onClick = {
                                            vm.sort = order
                                            sortMenu = false
                                        }
                                    )
                                }
                            }
                        }
                        if (vm.tab == AppTab.PLAYLISTS) {
                            IconButton(onClick = { vm.showNewPlaylist = true }) {
                                Icon(Icons.Default.Add, "New Playlist")
                            }
                        }
                        Box {
                            IconButton(onClick = { moreMenu = true }) { Icon(Icons.Default.MoreVert, "More") }
                            DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                                val activeDl = downloadEntries.values.count { it.state is DownloadState.Running }
                                DropdownMenuItem(
                                    text = { Text(if (activeDl > 0) "Downloads ($activeDl)" else "Downloads") },
                                    leadingIcon = { Icon(Icons.Default.Download, null) },
                                    onClick = { moreMenu = false; vm.screen = AppScreen.DOWNLOADS }
                                )
                                if (hasAudioPermission && settings.offlineSongs) {
                                    DropdownMenuItem(
                                        text = { Text("Rescan library") },
                                        leadingIcon = { Icon(Icons.Default.Refresh, null) },
                                        onClick = {
                                            moreMenu = false
                                            vm.refreshLocalSongs()
                                            vm.verifyDownloads()
                                            vm.emit("Scanning local music…")
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Settings") },
                                    leadingIcon = { Icon(Icons.Default.Settings, null) },
                                    onClick = { moreMenu = false; vm.screen = AppScreen.SETTINGS }
                                )
                            }
                        }
                    }
                )
            },
            bottomBar = {
                Column {
                    AnimatedVisibility(
                        visible = currentSong != null,
                        enter = slideInVertically { it } + fadeIn(),
                        exit = slideOutVertically { it } + fadeOut()
                    ) {
                        currentSong?.let { s ->
                            MiniPlayer(
                                song = s,
                                isPlaying = isPlaying,
                                progress = (vm.position.toFloat() / s.duration.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f),
                                onOpen = { vm.showFullPlayer = true },
                                onToggle = { vm.togglePlay() },
                                onNext = { vm.skipNext() },
                                onPrev = { vm.skipPrev() }
                            )
                        }
                    }
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                        visibleTabs.forEach { t ->
                            val selected = vm.tab == t
                            val icon = when (t) {
                                AppTab.DISCOVER -> if (selected) Icons.Default.Explore else Icons.Outlined.Explore
                                AppTab.FOLLOWING -> if (selected) Icons.Default.Subscriptions else Icons.Outlined.Subscriptions
                                AppTab.SONGS -> if (selected) Icons.Default.MusicNote else Icons.Outlined.MusicNote
                                AppTab.ALBUMS -> if (selected) Icons.Default.Album else Icons.Outlined.Album
                                AppTab.FAVORITES -> if (selected) Icons.Default.Favorite else Icons.Default.FavoriteBorder
                                AppTab.PLAYLISTS -> if (selected) Icons.AutoMirrored.Filled.QueueMusic else Icons.AutoMirrored.Outlined.QueueMusic
                            }
                            NavigationBarItem(
                                selected = selected,
                                onClick = { vm.tab = t },
                                icon = { Icon(icon, t.label) },
                                label = {
                                    Text(
                                        t.label,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            )
                        }
                    }
                }
            }
        ) { pad ->
            Box(Modifier.padding(pad).fillMaxSize()) {
                val opened = vm.browse
                if (opened != null) {
                    Column(Modifier.fillMaxSize()) {
                        Row(Modifier.fillMaxWidth().padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { vm.browse = null }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                            }
                            Text(
                                "${opened.title} • ${opened.source.label}",
                                Modifier.weight(1f),
                                maxLines = 1,
                                style = MaterialTheme.typography.titleMedium
                            )
                            if (opened.kind == OnlineKind.CHANNEL) {
                                val following = settings.followedChannels.any { it.url == opened.key }
                                TextButton(onClick = {
                                    val list = if (following) {
                                        settings.followedChannels.filterNot { it.url == opened.key }
                                    } else {
                                        settings.followedChannels +
                                            FollowedChannel(opened.key, opened.title, opened.thumbnail)
                                    }
                                    vm.updateSettings(settings.copy(followedChannels = list))
                                    vm.emit(if (following) "Unfollowed ${opened.title}" else "Following ${opened.title}")
                                }) { Text(if (following) "Following" else "Follow") }
                            } else if (vm.browseTracks.isNotEmpty()) {
                                var browseMenu by remember { mutableStateOf(false) }
                                Box {
                                    IconButton(onClick = { browseMenu = true }) {
                                        Icon(Icons.Default.MoreVert, "More")
                                    }
                                    DropdownMenu(expanded = browseMenu, onDismissRequest = { browseMenu = false }) {
                                        DropdownMenuItem(
                                            text = { Text("Play now") },
                                            onClick = {
                                                browseMenu = false
                                                if (vm.browseTracks.isNotEmpty()) {
                                                    vm.play(vm.browseTracks.first(), vm.browseTracks)
                                                }
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Play next") },
                                            onClick = {
                                                browseMenu = false
                                                vm.playNextList(vm.browseTracks)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Add to queue") },
                                            onClick = {
                                                browseMenu = false
                                                vm.addListToQueue(vm.browseTracks)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        Box(Modifier.weight(1f)) {
                            val browseSongs = vm.browseTracks.map { it.copy(isFavorite = it.id in onlineFavIds) }
                            SongList(
                                songs = browseSongs,
                                currentId = currentId,
                                isPlaying = isPlaying,
                                actions = actions,
                                downloads = downloads,
                                onPlay = { s ->
                                    if (opened.kind == OnlineKind.CHANNEL) {
                                        if (vm.tab == AppTab.FOLLOWING) vm.playFromFollowing(s, listOf(s)) else vm.play(s, listOf(s))
                                    } else {
                                        vm.play(s, browseSongs)
                                    }
                                },
                                onShuffle = {
                                    if (vm.tab == AppTab.FOLLOWING && opened.kind == OnlineKind.CHANNEL) {
                                        vm.shuffleFromFollowing(browseSongs)
                                    } else {
                                        vm.shuffleAll(browseSongs)
                                    }
                                },
                                emptyText = if (vm.browseLoading) "Loading…" else "Nothing found",
                                extraMenu = downloadMenu
                            )
                        }
                    }
                } else if (vm.searchOpen) {
                    if (vm.query.trim().length < 2) {
                        Column(Modifier.fillMaxSize()) {
                            if (vm.recentSearches.isEmpty()) {
                                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                                    Text(
                                        "Type at least 2 characters to search YouTube, JioSaavn, or your device",
                                        textAlign = TextAlign.Center,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        "Recent searches",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    TextButton(onClick = { vm.clearRecentSearches() }) {
                                        Text("Clear")
                                    }
                                }
                                LazyColumn(Modifier.fillMaxSize()) {
                                    items(vm.recentSearches, key = { it }) { recent ->
                                        ListItem(
                                            modifier = Modifier.clickable { vm.applyRecentSearch(recent) },
                                            leadingContent = { Icon(Icons.Default.History, null) },
                                            headlineContent = { Text(recent, maxLines = 1) },
                                            trailingContent = {
                                                IconButton(onClick = { vm.removeRecentSearch(recent) }) {
                                                    Icon(Icons.Default.Close, "Remove")
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        SearchResults(
                            online = vm.onlineResults,
                            local = library,
                            loading = vm.onlineLoading,
                            errors = vm.onlineErrors,
                            currentId = currentId,
                            isPlaying = isPlaying,
                            favIds = onlineFavIds,
                            downloads = downloads,
                            actions = actions,
                            onPlay = vm::play,
                            onOpen = vm::openOnline,
                            onCollectionAction = vm::handleCollectionAction,
                            extraMenu = downloadMenu
                        )
                    }
                } else {
                    val tabContent: @Composable (AppTab) -> Unit = { t ->
                        when (t) {
                            AppTab.DISCOVER -> DiscoverTab(
                                settings = settings,
                                shelvesCache = vm.discoverShelvesCache,
                                loadingLangKey = vm.discoverLoadingLang,
                                errorLangKey = vm.discoverErrorLang,
                                favIds = onlineFavIds,
                                currentId = currentId,
                                isPlaying = isPlaying,
                                actions = actions,
                                downloads = downloads,
                                onLoad = { lang, force -> vm.loadDiscoverShelves(lang, force) },
                                onPlay = vm::play,
                                recentSongs = onlineRecents,
                                mostPlayedSongs = onlineMost,
                                onShuffle = vm::shuffleAll,
                                onOpenCollection = vm::openOnline,
                                onCollectionAction = vm::handleCollectionAction,
                                onOpenSettings = { vm.screen = AppScreen.SETTINGS },
                                extraMenu = downloadMenu
                            )

                            AppTab.FOLLOWING -> FollowingTab(
                                settings = settings,
                                followingCache = vm.followingCache,
                                loadingUrls = vm.followingLoadingUrls,
                                errorUrls = vm.followingErrorUrls,
                                favIds = onlineFavIds,
                                currentId = currentId,
                                isPlaying = isPlaying,
                                actions = actions,
                                downloads = downloads,
                                onLoadChannel = { ch, force -> vm.loadFollowingChannel(ch, force) },
                                onRefreshAll = { vm.refreshFollowingAll() },
                                onPlay = vm::playFromFollowing,
                                onShuffle = vm::shuffleFromFollowing,
                                onOpenChannel = { ch -> vm.openChannelFromFollowing(ch) },
                                onUnfollow = { ch ->
                                    vm.updateSettings(
                                        settings.copy(followedChannels = settings.followedChannels.filterNot { it.url == ch.url })
                                    )
                                    vm.emit("Unfollowed ${ch.name}")
                                },
                                extraMenu = downloadMenu
                            )

                            AppTab.SONGS -> if (!hasAudioPermission) {
                                PermissionPromptCard(onRequestAudioPermission)
                            } else if (vm.loadingLocal && songs.isEmpty()) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text("Scanning your music…")
                                }
                            } else {
                                SongList(
                                    songs = songsTabList,
                                    currentId = currentId,
                                    isPlaying = isPlaying,
                                    actions = actions,
                                    downloads = downloads,
                                    isRefreshing = vm.loadingLocal,
                                    onRefresh = { vm.refreshLocalSongs() },
                                    onPlay = { vm.play(it, songsTabList) },
                                    onShuffle = { vm.shuffleAll(songsTabList) },
                                    emptyText = when {
                                        vm.query.isNotBlank() -> "No results for \"${vm.query}\""
                                        vm.songFilter != SongFilter.ALL -> "Nothing played yet"
                                        else -> "No songs found"
                                    },
                                    header = {
                                        Row(
                                            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            SongFilter.entries.forEach { f ->
                                                FilterChip(
                                                    selected = vm.songFilter == f,
                                                    onClick = { vm.songFilter = f },
                                                    label = { Text(f.label) }
                                                )
                                            }
                                        }
                                    }
                                )
                            }

                            AppTab.ALBUMS -> if (!hasAudioPermission) {
                                PermissionPromptCard(onRequestAudioPermission)
                            } else {
                                GroupGrid(
                                    songs = library,
                                    keyOf = { it.album },
                                    round = false,
                                    currentId = currentId,
                                    isPlaying = isPlaying,
                                    actions = actions,
                                    onPlay = vm::play,
                                    onShuffle = vm::shuffleAll,
                                    externalSelected = vm.pendingAlbumSelection,
                                    onExternalConsumed = { vm.pendingAlbumSelection = null }
                                )
                            }

                            AppTab.FAVORITES -> {
                                val favs = when (vm.favoriteFilter) {
                                    FavoriteFilter.ALL -> library.filter { it.isFavorite } + onlineFavs
                                    FavoriteFilter.OFFLINE -> library.filter { it.isFavorite }
                                    FavoriteFilter.ONLINE -> onlineFavs
                                }
                                SongList(
                                    songs = favs,
                                    currentId = currentId,
                                    isPlaying = isPlaying,
                                    actions = actions,
                                    downloads = downloads,
                                    onPlay = { vm.play(it, favs) },
                                    onShuffle = { vm.shuffleAll(favs) },
                                    emptyText = "Tap the heart on a song to add favorites",
                                    header = {
                                        Row(
                                            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            FavoriteFilter.entries.forEach { f ->
                                                FilterChip(
                                                    selected = vm.favoriteFilter == f,
                                                    onClick = { vm.favoriteFilter = f },
                                                    label = { Text(f.label) }
                                                )
                                            }
                                        }
                                    },
                                    extraMenu = downloadMenu
                                )
                            }

                            AppTab.PLAYLISTS -> PlaylistList(
                                playlists = playlists,
                                songsById = allSongsById,
                                currentId = currentId,
                                isPlaying = isPlaying,
                                actions = actions,
                                downloads = downloads,
                                onPlay = vm::play,
                                onShuffle = vm::shuffleAll,
                                onCreate = { vm.showNewPlaylist = true },
                                onRename = vm::renamePlaylist,
                                onDelete = vm::deletePlaylist,
                                onRemoveSong = { pid, song -> vm.removeSongFromPlaylist(pid, song.id) },
                                onMoveSong = { pid, from, to -> vm.movePlaylistSong(pid, from, to) },
                                extraMenu = downloadMenu
                            )
                        }
                    }
                    if (settings.lowPower) {
                        tabContent(vm.tab)
                    } else {
                        Crossfade(targetState = vm.tab, label = "Tab") { t -> tabContent(t) }
                    }
                }
            }
        }
    }

    if (vm.showFullPlayer && currentSong != null) {
        NowPlayingSheet(
            song = currentSong,
            settings = settings,
            isPlaying = isPlaying,
            position = vm.position,
            shuffle = vm.shuffle,
            repeatMode = vm.repeatMode,
            speed = vm.speed,
            lyricsState = vm.lyricsStates[currentSong.id] ?: LyricsUiState.Idle,
            downloadState = downloads[currentSong.id],
            availableAudioTracks = vm.availableAudioTracks,
            activeAudioLang = vm.activeAudioLang,
            isFromFollowing = vm.playingFromFollowing,
            onRequestLyrics = { vm.loadLyrics(currentSong) },
            onRequestAudioTracks = { vm.loadAudioTracks(currentSong) },
            onSelectAudioLanguage = { lang -> vm.selectAudioLanguage(lang, currentSong) },
            onDismiss = { vm.showFullPlayer = false },
            onToggle = { vm.togglePlay() },
            onNext = { vm.skipNext() },
            onPrev = { vm.skipPrev() },
            onSeek = { vm.seekTo(it) },
            onFavorite = { vm.toggleFav(currentSong) },
            onShuffle = { vm.toggleShuffle() },
            onRepeat = { vm.cycleRepeatMode() },
            onSelectSpeed = { vm.setPlaybackSpeed(it) },
            onDownload = { vm.downloadSong(currentSong) },
            onEqualizer = {
                vm.showFullPlayer = false
                vm.equalizerReturnScreen = AppScreen.MAIN
                vm.equalizerReturnToPlayer = true
                vm.screen = AppScreen.EQUALIZER
            },
            onShare = { shareSong(ctx, currentSong) },
            onQueue = {
                vm.showFullPlayer = false
                vm.queueReturnToPlayer = true
                vm.screen = AppScreen.QUEUE
            }
        )
    }

    if (vm.showNewPlaylist) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { vm.showNewPlaylist = false },
            title = { Text("New Playlist") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (name.isNotBlank()) {
                        vm.createPlaylist(name)
                        vm.showNewPlaylist = false
                    }
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { vm.showNewPlaylist = false }) { Text("Cancel") } }
        )
    }

    vm.songToAdd?.let { song ->
        AlertDialog(
            onDismissRequest = { vm.songToAdd = null },
            title = { Text("Add to Playlist") },
            text = {
                if (playlists.isEmpty()) {
                    Text("Create a playlist first in the Playlists tab.")
                } else {
                    LazyColumn {
                        items(playlists) { pl ->
                            val count = pl.songIds.count { it in allSongsById }
                            ListItem(
                                modifier = Modifier.clickable {
                                    vm.addSongToPlaylist(pl.id, song)
                                    vm.songToAdd = null
                                },
                                headlineContent = { Text(pl.name) },
                                supportingContent = { Text("$count tracks") }
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { vm.songToAdd = null }) { Text("Close") } }
        )
    }

    pendingDeleteLegacy?.let { song ->
        AlertDialog(
            onDismissRequest = { pendingDeleteLegacy = null },
            title = { Text("Delete song?") },
            text = { Text("Remove \"${song.title}\" from your device?") },
            confirmButton = {
                TextButton(onClick = {
                    val deleted = runCatching { ctx.contentResolver.delete(song.uri, null, null) > 0 }.getOrDefault(false)
                    pendingDeleteLegacy = null
                    if (deleted) {
                        vm.emit("Deleted from device")
                        vm.refreshLocalSongs()
                        vm.verifyDownloads()
                    } else {
                        vm.emit("Couldn't delete file")
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { pendingDeleteLegacy = null }) { Text("Cancel") } }
        )
    }
}
