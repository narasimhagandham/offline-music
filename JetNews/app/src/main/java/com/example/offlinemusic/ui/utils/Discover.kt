package com.example.offlinemusic.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

enum class DiscoverMode(val label: String) {
    ALL("Songs"),
    RECENT("Recently played"),
    MOST("Most played")
}

private enum class DiscoverShelfKind(val title: String) {
    TOP20("Top 20"),
    WEEKLY("This week"),
    LATEST("New releases")
}

data class DiscoverShelvesData(
    val top20: List<Song> = emptyList(),
    val weekly: List<Song> = emptyList(),
    val newReleases: List<Song> = emptyList(),
    val charts: List<OnlineItem> = emptyList()
) {
    val isEmpty: Boolean
        get() = top20.isEmpty() && weekly.isEmpty() && newReleases.isEmpty() && charts.isEmpty()
}

/** Language-based horizontal Discover shelves (Top 20, This Week, New Releases, Charts & Playlists) plus history. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverTab(
    settings: AppSettings,
    shelvesCache: Map<String, DiscoverShelvesData>,
    loadingLangKey: String?,
    errorLangKey: String?,
    favIds: Set<Long>,
    currentId: Long?,
    isPlaying: Boolean,
    actions: SongActions,
    downloads: Map<Long, DownloadState>,
    onLoad: (String?, Boolean) -> Unit,
    onPlay: (Song, List<Song>) -> Unit,
    recentSongs: List<Song>,
    mostPlayedSongs: List<Song>,
    onShuffle: (List<Song>) -> Unit,
    onOpenCollection: (OnlineItem) -> Unit,
    onCollectionAction: (OnlineItem, CollectionAction) -> Unit,
    onOpenSettings: () -> Unit,
    extraMenu: (Song) -> (@Composable (dismiss: () -> Unit) -> Unit)
) {
    val languages = MUSIC_LANGUAGES.filter { it in settings.musicLanguages }
    var modeName by rememberSaveable { mutableStateOf(DiscoverMode.ALL.name) }
    val mode = DiscoverMode.entries.firstOrNull { it.name == modeName } ?: DiscoverMode.ALL
    var language by rememberSaveable { mutableStateOf<String?>(null) }
    val activeLanguage = language?.takeIf { it in languages } ?: languages.firstOrNull()
    val cacheKey = activeLanguage.orEmpty()
    var expandedShelf by remember { mutableStateOf<DiscoverShelfKind?>(null) }

    LaunchedEffect(mode, cacheKey) {
        if (mode == DiscoverMode.ALL) {
            onLoad(activeLanguage, false)
        }
    }

    val shelves = shelvesCache[cacheKey]
    val loading = loadingLangKey == cacheKey
    val failed = errorLangKey == cacheKey && (shelves == null || shelves.isEmpty)

    if (mode == DiscoverMode.ALL && expandedShelf != null && shelves != null) {
        BackHandler { expandedShelf = null }
        val shelfSongs = when (expandedShelf!!) {
            DiscoverShelfKind.TOP20 -> shelves.top20
            DiscoverShelfKind.WEEKLY -> shelves.weekly
            DiscoverShelfKind.LATEST -> shelves.newReleases
        }.map { it.copy(isFavorite = it.id in favIds) }
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { expandedShelf = null }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                }
                Text(
                    "${expandedShelf!!.title}${activeLanguage?.let { " • $it" }.orEmpty()}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            Box(Modifier.weight(1f)) {
                SongList(
                    songs = shelfSongs,
                    currentId = currentId,
                    isPlaying = isPlaying,
                    actions = actions,
                    downloads = downloads,
                    isRefreshing = loading,
                    onRefresh = { onLoad(activeLanguage, true) },
                    onPlay = { onPlay(it, shelfSongs) },
                    onShuffle = { onShuffle(shelfSongs) },
                    emptyText = "Nothing found",
                    extraMenu = extraMenu
                )
            }
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DiscoverMode.entries.forEach { m ->
                FilterChip(
                    selected = mode == m,
                    onClick = {
                        expandedShelf = null
                        modeName = m.name
                    },
                    label = { Text(m.label) }
                )
            }
        }

        if (mode != DiscoverMode.ALL) {
            val shown = (if (mode == DiscoverMode.RECENT) recentSongs else mostPlayedSongs)
                .map { it.copy(isFavorite = it.id in favIds) }
            Box(Modifier.weight(1f)) {
                SongList(
                    songs = shown,
                    currentId = currentId,
                    isPlaying = isPlaying,
                    actions = actions,
                    downloads = downloads,
                    onPlay = { onPlay(it, shown) },
                    onShuffle = { onShuffle(shown) },
                    emptyText = "Nothing played yet",
                    extraMenu = extraMenu
                )
            }
            return@Column
        }

        if (languages.isNotEmpty()) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                languages.forEach { l ->
                    FilterChip(selected = activeLanguage == l, onClick = { language = l }, label = { Text(l) })
                }
            }
        } else {
            Surface(
                onClick = onOpenSettings,
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Row(
                    Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Pick your music languages in Settings for tailored charts",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Choose",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        PullToRefreshBox(
            isRefreshing = loading,
            onRefresh = { onLoad(activeLanguage, true) },
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) {
            when {
                loading && (shelves == null || shelves.isEmpty) -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                failed -> Column(
                    Modifier.fillMaxSize().padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "Couldn't load songs. Check your connection.",
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { onLoad(activeLanguage, true) }) { Text("Retry") }
                }
                shelves == null || shelves.isEmpty -> Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text("Nothing found", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> {
                    val top20 = shelves.top20.map { it.copy(isFavorite = it.id in favIds) }
                    val weekly = shelves.weekly.map { it.copy(isFavorite = it.id in favIds) }
                    val latest = shelves.newReleases.map { it.copy(isFavorite = it.id in favIds) }
                    val charts = shelves.charts

                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        if (top20.isNotEmpty()) {
                            item(key = "shelf_top20") {
                                DiscoverSongShelf(
                                    title = "Top 20",
                                    songs = top20,
                                    numbered = true,
                                    currentId = currentId,
                                    isPlaying = isPlaying,
                                    downloads = downloads,
                                    actions = actions,
                                    onPlay = { onPlay(it, top20) },
                                    onShuffle = { onShuffle(top20) },
                                    onSeeAll = { expandedShelf = DiscoverShelfKind.TOP20 },
                                    extraMenu = extraMenu
                                )
                            }
                        }
                        if (weekly.isNotEmpty()) {
                            item(key = "shelf_weekly") {
                                DiscoverSongShelf(
                                    title = "This week",
                                    songs = weekly,
                                    numbered = false,
                                    currentId = currentId,
                                    isPlaying = isPlaying,
                                    downloads = downloads,
                                    actions = actions,
                                    onPlay = { onPlay(it, weekly) },
                                    onShuffle = { onShuffle(weekly) },
                                    onSeeAll = { expandedShelf = DiscoverShelfKind.WEEKLY },
                                    extraMenu = extraMenu
                                )
                            }
                        }
                        if (latest.isNotEmpty()) {
                            item(key = "shelf_latest") {
                                DiscoverSongShelf(
                                    title = "New releases",
                                    songs = latest,
                                    numbered = false,
                                    currentId = currentId,
                                    isPlaying = isPlaying,
                                    downloads = downloads,
                                    actions = actions,
                                    onPlay = { onPlay(it, latest) },
                                    onShuffle = { onShuffle(latest) },
                                    onSeeAll = { expandedShelf = DiscoverShelfKind.LATEST },
                                    extraMenu = extraMenu
                                )
                            }
                        }
                        if (charts.isNotEmpty()) {
                            item(key = "shelf_charts") {
                                DiscoverChartsShelf(
                                    title = "JioSaavn & YouTube Music playlists",
                                    items = charts,
                                    onOpen = onOpenCollection,
                                    onCollectionAction = onCollectionAction
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoverSongShelf(
    title: String,
    songs: List<Song>,
    numbered: Boolean,
    currentId: Long?,
    isPlaying: Boolean,
    downloads: Map<Long, DownloadState>,
    actions: SongActions,
    onPlay: (Song) -> Unit,
    onShuffle: () -> Unit,
    onSeeAll: () -> Unit,
    extraMenu: (Song) -> (@Composable (dismiss: () -> Unit) -> Unit)
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onShuffle) {
                Icon(Icons.Default.Shuffle, "Shuffle $title")
            }
            TextButton(onClick = onSeeAll) {
                Text("See all")
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            itemsIndexed(songs, key = { _, s -> "${title}_${s.id}" }) { index, song ->
                DiscoverTrackCard(
                    song = song,
                    rank = if (numbered) index + 1 else null,
                    current = song.id == currentId,
                    isPlaying = isPlaying,
                    downloadState = downloads[song.id],
                    actions = actions,
                    onPlay = { onPlay(song) },
                    extraMenu = extraMenu(song)
                )
            }
        }
    }
}

@Composable
private fun DiscoverTrackCard(
    song: Song,
    rank: Int?,
    current: Boolean,
    isPlaying: Boolean,
    downloadState: DownloadState?,
    actions: SongActions,
    onPlay: () -> Unit,
    extraMenu: @Composable (dismiss: () -> Unit) -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Card(
        onClick = onPlay,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (current) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            }
        ),
        modifier = Modifier.width(154.dp)
    ) {
        Column(Modifier.padding(10.dp)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.MusicNote, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                AsyncImage(
                    model = song.artworkModel(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                if (rank != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = CircleShape,
                        modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                    ) {
                        Text(
                            "#$rank",
                            color = MaterialTheme.colorScheme.onPrimary,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                } else if (current && isPlaying) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                    ) {
                        Icon(
                            Icons.Default.Equalizer,
                            "Playing",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(4.dp).size(16.dp)
                        )
                    }
                }
                if (song.duration > 0L) {
                    Surface(
                        color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
                    ) {
                        Text(
                            formatTime(song.duration),
                            color = MaterialTheme.colorScheme.surface,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                song.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (current) FontWeight.Bold else FontWeight.SemiBold
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    song.artist.ifBlank { song.album },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                when (downloadState) {
                    is DownloadState.Running -> CircularProgressIndicator(
                        progress = { downloadState.progress.coerceIn(0.05f, 1f) },
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp
                    )
                    is DownloadState.Completed -> Icon(
                        Icons.Default.CheckCircle,
                        "Downloaded",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    else -> Unit
                }
                IconButton(onClick = { actions.onFavorite(song) }, modifier = Modifier.size(28.dp)) {
                    Icon(
                        if (song.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        "Favorite",
                        modifier = Modifier.size(16.dp),
                        tint = if (song.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.MoreVert, "More", modifier = Modifier.size(16.dp))
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Play now") },
                            onClick = { menu = false; onPlay() }
                        )
                        DropdownMenuItem(
                            text = { Text("Play next") },
                            onClick = { menu = false; actions.onPlayNext(song) }
                        )
                        DropdownMenuItem(
                            text = { Text("Add to queue") },
                            onClick = { menu = false; actions.onAddToQueue(song) }
                        )
                        DropdownMenuItem(
                            text = { Text("Add to playlist") },
                            onClick = { menu = false; actions.onAddToPlaylist(song) }
                        )
                        DropdownMenuItem(
                            text = { Text("Share") },
                            onClick = { menu = false; actions.onShare(song) }
                        )
                        extraMenu { menu = false }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoverChartsShelf(
    title: String,
    items: List<OnlineItem>,
    onOpen: (OnlineItem) -> Unit,
    onCollectionAction: (OnlineItem, CollectionAction) -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        )
        Spacer(Modifier.height(4.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(items, key = { "chart_${it.source}_${it.key}" }) { item ->
                var menu by remember { mutableStateOf(false) }
                Card(
                    onClick = { onOpen(item) },
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.width(154.dp)
                ) {
                    Column(Modifier.padding(10.dp)) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.AutoMirrored.Filled.QueueMusic, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            AsyncImage(
                                model = item.thumbnail?.let(Uri::parse),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.9f),
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier.align(Alignment.BottomStart).padding(6.dp)
                            ) {
                                Text(
                                    item.source.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    item.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    item.subtitle.ifBlank { item.source.label },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Box {
                                IconButton(onClick = { menu = true }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Default.MoreVert, "More", modifier = Modifier.size(16.dp))
                                }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Play now") },
                                        onClick = { menu = false; onCollectionAction(item, CollectionAction.PLAY_NOW) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Play next") },
                                        onClick = { menu = false; onCollectionAction(item, CollectionAction.PLAY_NEXT) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Add to queue") },
                                        onClick = { menu = false; onCollectionAction(item, CollectionAction.ADD_TO_QUEUE) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
