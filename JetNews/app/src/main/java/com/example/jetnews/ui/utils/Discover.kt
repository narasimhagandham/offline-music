package com.example.jetnews.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

enum class DiscoverMode(val label: String) {
    ALL("All"),
    RECENT("Recently played"),
    MOST("Most played"),
    WEEKLY("This week"),
    TOP("Top 20"),
    FOLLOWING("Following")
}

/** Language based weekly / top 20 songs, plus the latest videos of followed channels. */
@Composable
fun DiscoverTab(
    settings: AppSettings,
    online: OnlineMusicRepository,
    favIds: Set<Long>,
    currentId: Long?,
    isPlaying: Boolean,
    actions: SongActions,
    onPlay: (Song, List<Song>) -> Unit,
    recentSongs: List<Song>,
    mostPlayedSongs: List<Song>,
    onShuffle: (List<Song>) -> Unit,
    onOpenSettings: () -> Unit
) {
    val languages = MUSIC_LANGUAGES.filter { it in settings.musicLanguages }
    var mode by remember { mutableStateOf(DiscoverMode.ALL) }
    var language by remember { mutableStateOf<String?>(null) }
    val activeLanguage = language?.takeIf { it in languages } ?: languages.firstOrNull()

    var items by remember { mutableStateOf<List<Song>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }

    LaunchedEffect(mode, activeLanguage, settings.followedChannels, reload) {
        failed = false
        items = emptyList()
        if (mode == DiscoverMode.RECENT || mode == DiscoverMode.MOST) return@LaunchedEffect
        if ((mode == DiscoverMode.WEEKLY || mode == DiscoverMode.TOP) && activeLanguage == null) return@LaunchedEffect
        loading = true
        try {
            val result = withContext(Dispatchers.IO) {
                when (mode) {
                    DiscoverMode.ALL -> online.latestSongs(activeLanguage)
                    DiscoverMode.RECENT, DiscoverMode.MOST -> emptyList()
                    DiscoverMode.WEEKLY -> online.weeklySongs(activeLanguage!!)
                    DiscoverMode.TOP -> online.topSongs(activeLanguage!!)
                    DiscoverMode.FOLLOWING -> coroutineScope {
                        settings.followedChannels.map { ch ->
                            async { runCatching { online.channelVideos(ch).take(10) }.getOrDefault(emptyList()) }
                        }.awaitAll()
                    }.flatMap { it }.sortedByDescending { it.published }
                }
            }
            items = result.map { it.toSong() }.distinctBy { it.id }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
        }
        loading = false
    }

    val base = when (mode) {
        DiscoverMode.RECENT -> recentSongs
        DiscoverMode.MOST -> mostPlayedSongs
        else -> items
    }
    val shown = base.map { it.copy(isFavorite = it.id in favIds) }
    val emptyText = when {
        mode == DiscoverMode.RECENT || mode == DiscoverMode.MOST -> "Nothing played yet"
        loading -> "Loading…"
        failed -> "Couldn't load songs. Check your connection."
        mode == DiscoverMode.FOLLOWING && settings.followedChannels.isEmpty() ->
            "Follow a channel from search results to see its latest videos here"
        (mode == DiscoverMode.WEEKLY || mode == DiscoverMode.TOP) && activeLanguage == null ->
            "Pick your music languages in Settings"
        else -> "Nothing found"
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DiscoverMode.entries.forEach { m ->
                FilterChip(selected = mode == m, onClick = { mode = m }, label = { Text(m.label) })
            }
        }
        if (mode == DiscoverMode.ALL || mode == DiscoverMode.WEEKLY || mode == DiscoverMode.TOP) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                languages.forEach { l ->
                    FilterChip(selected = activeLanguage == l, onClick = { language = l }, label = { Text(l) })
                }
            }
        }
        Box(Modifier.weight(1f)) {
            SongList(
                songs = shown,
                currentId = currentId,
                isPlaying = isPlaying,
                actions = actions,
                onPlay = { onPlay(it, shown) },
                onShuffle = { onShuffle(shown) },
                emptyText = emptyText,
                header = {
                    if (failed) TextButton(onClick = { reload++ }) { Text("Retry") }
                    else if ((mode == DiscoverMode.WEEKLY || mode == DiscoverMode.TOP) && languages.isEmpty()) {
                        TextButton(onClick = onOpenSettings) {
                            Text("Choose languages", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            )
        }
    }
}
