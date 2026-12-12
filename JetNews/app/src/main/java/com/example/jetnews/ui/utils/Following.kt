package com.example.jetnews.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Shuffle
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

/** Dedicated Following tab showing followed channels with language filter and horizontal video shelves. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FollowingTab(
    settings: AppSettings,
    followingCache: Map<FollowingKey, List<Song>>,
    loadingKeys: Set<FollowingKey>,
    errorKeys: Set<FollowingKey>,
    favIds: Set<Long>,
    currentId: Long?,
    isPlaying: Boolean,
    actions: SongActions,
    downloads: Map<Long, DownloadState>,
    onLoadChannel: (FollowedChannel, String?, Boolean) -> Unit,
    onRefreshAll: (String?) -> Unit,
    onPlay: (Song, List<Song>) -> Unit,
    onShuffle: (List<Song>) -> Unit,
    onUnfollow: (FollowedChannel) -> Unit,
    extraMenu: (Song) -> (@Composable (dismiss: () -> Unit) -> Unit)
) {
    val languageChoices = remember(settings.musicLanguages) {
        val preferred = MUSIC_LANGUAGES.filter { it in settings.musicLanguages }
        if (preferred.isNotEmpty()) preferred else MUSIC_LANGUAGES
    }
    var selectedLanguage by rememberSaveable { mutableStateOf<String?>(null) }
    val activeLanguage = selectedLanguage?.takeIf { it in languageChoices }

    LaunchedEffect(settings.followedChannels, activeLanguage) {
        settings.followedChannels.forEach { ch ->
            onLoadChannel(ch, activeLanguage, false)
        }
    }

    val isRefreshing = settings.followedChannels.any {
        FollowingKey(it.url, activeLanguage) in loadingKeys
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = activeLanguage == null,
                onClick = { selectedLanguage = null },
                label = { Text("All languages") }
            )
            languageChoices.forEach { lang ->
                FilterChip(
                    selected = activeLanguage == lang,
                    onClick = { selectedLanguage = lang },
                    label = { Text(lang) }
                )
            }
        }

        if (settings.followedChannels.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    "Follow a channel from Search to see its videos here",
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@Column
        }

        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { onRefreshAll(activeLanguage) },
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(settings.followedChannels, key = { it.url }) { ch ->
                    val key = FollowingKey(ch.url, activeLanguage)
                    val loading = key in loadingKeys
                    val failed = key in errorKeys && key !in followingCache
                    val tracks = followingCache[key].orEmpty().map { it.copy(isFavorite = it.id in favIds) }

                    Column(Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ArtThumb(
                                model = ch.thumbnail?.let { Uri.parse(upgradeThumbUrl(it)) },
                                sizeDp = 36,
                                round = true
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    ch.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (activeLanguage != null) {
                                    Text(
                                        activeLanguage,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            if (tracks.isNotEmpty()) {
                                IconButton(onClick = { onShuffle(tracks) }) {
                                    Icon(Icons.Default.Shuffle, "Shuffle ${ch.name}")
                                }
                            }
                            TextButton(onClick = { onUnfollow(ch) }) {
                                Text("Unfollow")
                            }
                        }

                        when {
                            loading && tracks.isEmpty() -> Box(
                                Modifier.fillMaxWidth().height(160.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(Modifier.size(28.dp))
                            }
                            failed -> Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Couldn't load videos",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { onLoadChannel(ch, activeLanguage, true) }) {
                                    Text("Retry")
                                }
                            }
                            tracks.isEmpty() -> Text(
                                if (activeLanguage != null) {
                                    "No $activeLanguage videos found for ${ch.name}"
                                } else {
                                    "No videos found"
                                },
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                            )
                            else -> LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(tracks, key = { "${ch.url}_${it.id}" }) { song ->
                                    FollowingVideoCard(
                                        song = song,
                                        current = song.id == currentId,
                                        isPlaying = isPlaying,
                                        downloadState = downloads[song.id],
                                        actions = actions,
                                        onPlay = { onPlay(song, tracks) },
                                        extraMenu = extraMenu(song)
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

@Composable
private fun FollowingVideoCard(
    song: Song,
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
        modifier = Modifier.width(210.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (current) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            }
        )
    ) {
        Column {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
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
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                if (current && isPlaying) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(6.dp),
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
            }
            Column(Modifier.padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 6.dp)) {
                Text(
                    song.title,
                    maxLines = 2,
                    minLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (current) FontWeight.Bold else FontWeight.SemiBold
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val meta = song.publishedText.ifBlank { song.artist }
                    Text(
                        meta,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    when (downloadState) {
                        is DownloadState.Running -> CircularProgressIndicator(
                            progress = { downloadState.progress.coerceIn(0.05f, 1f) },
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        is DownloadState.Completed -> Icon(
                            Icons.Default.CheckCircle,
                            "Downloaded",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        else -> Unit
                    }
                    IconButton(onClick = { actions.onFavorite(song) }, modifier = Modifier.size(32.dp)) {
                        Icon(
                            if (song.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            "Favorite",
                            modifier = Modifier.size(18.dp),
                            tint = if (song.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Box {
                        IconButton(onClick = { menu = true }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.MoreVert, "More", modifier = Modifier.size(18.dp))
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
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
}
