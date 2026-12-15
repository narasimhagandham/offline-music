package com.example.offlinemusic.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

enum class CollectionAction { PLAY_NOW, PLAY_NEXT, ADD_TO_QUEUE }

private enum class ResultGroup(val label: String) {
    SONGS("Songs"), VIDEOS("Videos"), ALBUMS("Albums"), PLAYLISTS("Playlists"), CHANNELS("Channels"), DEVICE("On device")
}

/** Grouped search results: YouTube and YouTube Music first, then JioSaavn, then local files. */
@Composable
fun SearchResults(
    online: Map<OnlineSource, List<OnlineItem>>,
    local: List<Song>,
    loading: Boolean,
    errors: List<String>,
    currentId: Long?,
    isPlaying: Boolean,
    favIds: Set<Long>,
    downloads: Map<Long, DownloadState>,
    actions: SongActions,
    onPlay: (Song, List<Song>) -> Unit,
    onOpen: (OnlineItem) -> Unit,
    onCollectionAction: (OnlineItem, CollectionAction) -> Unit,
    extraMenu: (Song) -> (@Composable (dismiss: () -> Unit) -> Unit)
) {
    var selected by remember { mutableStateOf<ResultGroup?>(null) }
    val sourceRank = listOf(OnlineSource.Spotify, OnlineSource.YouTubeMusic, OnlineSource.YouTube, OnlineSource.JioSaavn)
    val all = remember(online) {
        online.values.flatten().sortedBy { sourceRank.indexOf(it.source) }
    }
    fun kinds(vararg k: OnlineKind) = all.filter { it.kind in k }
    val groups = remember(all, local) {
        linkedMapOf(
            ResultGroup.SONGS to kinds(OnlineKind.SONG),
            ResultGroup.VIDEOS to kinds(OnlineKind.VIDEO),
            ResultGroup.ALBUMS to kinds(OnlineKind.ALBUM),
            ResultGroup.PLAYLISTS to kinds(OnlineKind.PLAYLIST),
            ResultGroup.CHANNELS to kinds(OnlineKind.CHANNEL)
        )
    }
    val limit = if (selected == null) 6 else Int.MAX_VALUE
    val total = groups.values.sumOf { it.size } + local.size

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(selected = selected == null, onClick = { selected = null }, label = { Text("All") })
                ResultGroup.entries.forEach { g ->
                    FilterChip(selected = selected == g, onClick = { selected = g }, label = { Text(g.label) })
                }
            }
        }
        if (loading) {
            item {
                Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.padding(4.dp))
                }
            }
        }
        if (errors.isNotEmpty()) {
            item {
                Text(
                    "Some sources failed: ${errors.joinToString()}",
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
        if (!loading && total == 0) {
            item {
                Text(
                    "No results",
                    Modifier.fillMaxWidth().padding(32.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        groups.forEach { (group, items) ->
            if (items.isEmpty() || (selected != null && selected != group)) return@forEach
            item(key = "h_${group.name}") { SectionHeader(group.label) }
            val shown = items.take(limit)
            if (group == ResultGroup.SONGS || group == ResultGroup.VIDEOS) {
                val songs = shown.map { it.toSong() }.distinctBy { it.id }
                    .map { it.copy(isFavorite = it.id in favIds) }
                items(songs.size, key = { "o_${group.name}_${songs[it].id}" }) { i ->
                    val s = songs[i]
                    SongRow(
                        song = s,
                        current = s.id == currentId,
                        isPlaying = isPlaying,
                        actions = actions,
                        onClick = { onPlay(s, if (group == ResultGroup.VIDEOS) listOf(s) else songs) },
                        downloadState = downloads[s.id],
                        extraMenu = extraMenu(s)
                    )
                }
            } else {
                items(shown.size, key = { "c_${group.name}_${shown[it].source}_${shown[it].key}" }) { i ->
                    val it = shown[i]
                    var menu by remember { mutableStateOf(false) }
                    val isCollection = it.kind == OnlineKind.ALBUM || it.kind == OnlineKind.PLAYLIST
                    ListItem(
                        modifier = Modifier.clickable { onOpen(it) },
                        leadingContent = {
                            ArtThumb(it.thumbnail?.let(android.net.Uri::parse), 48, round = it.kind == OnlineKind.CHANNEL)
                        },
                        headlineContent = { Text(it.title, maxLines = 1) },
                        supportingContent = {
                            val extra = if (it.count > 0) " • ${it.count} tracks" else ""
                            Text("${it.subtitle}$extra • ${it.source.label}", maxLines = 1)
                        },
                        trailingContent = if (isCollection) {
                            {
                                Box {
                                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More") }
                                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                        DropdownMenuItem(
                                            text = { Text("Play now") },
                                            onClick = { menu = false; onCollectionAction(it, CollectionAction.PLAY_NOW) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Play next") },
                                            onClick = { menu = false; onCollectionAction(it, CollectionAction.PLAY_NEXT) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Add to queue") },
                                            onClick = { menu = false; onCollectionAction(it, CollectionAction.ADD_TO_QUEUE) }
                                        )
                                    }
                                }
                            }
                        } else {
                            null
                        }
                    )
                }
            }
        }

        if (local.isNotEmpty() && (selected == null || selected == ResultGroup.DEVICE)) {
            item(key = "h_device") { SectionHeader(ResultGroup.DEVICE.label) }
            val shown = local.take(limit)
            items(shown.size, key = { "l_${shown[it].id}" }) { i ->
                val s = shown[i]
                SongRow(s, s.id == currentId, isPlaying, actions, { onPlay(s, local) })
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary
    )
}
