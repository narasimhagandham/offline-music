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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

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
    discoverCache: Map<DiscoverKey, List<Song>>,
    loadingKey: DiscoverKey?,
    errorKey: DiscoverKey?,
    favIds: Set<Long>,
    currentId: Long?,
    isPlaying: Boolean,
    actions: SongActions,
    downloads: Map<Long, DownloadState>,
    onLoad: (DiscoverMode, String?, Boolean) -> Unit,
    onPlay: (Song, List<Song>) -> Unit,
    recentSongs: List<Song>,
    mostPlayedSongs: List<Song>,
    onShuffle: (List<Song>) -> Unit,
    onOpenSettings: () -> Unit,
    extraMenu: ((Song) -> (@Composable (dismiss: () -> Unit) -> Unit))? = null
) {
    val languages = MUSIC_LANGUAGES.filter { it in settings.musicLanguages }
    var modeName by rememberSaveable { mutableStateOf(DiscoverMode.ALL.name) }
    val mode = DiscoverMode.entries.firstOrNull { it.name == modeName } ?: DiscoverMode.ALL
    var language by rememberSaveable { mutableStateOf<String?>(null) }
    val activeLanguage = language?.takeIf { it in languages } ?: languages.firstOrNull()

    val channelsKey = remember(mode, settings.followedChannels) {
        if (mode == DiscoverMode.FOLLOWING) settings.followedChannels.joinToString(",") { it.url } else ""
    }
    val key = DiscoverKey(mode, activeLanguage, channelsKey)

    LaunchedEffect(key) {
        onLoad(mode, activeLanguage, false)
    }

    val loading = loadingKey == key
    val failed = errorKey == key && key !in discoverCache
    val base = when (mode) {
        DiscoverMode.RECENT -> recentSongs
        DiscoverMode.MOST -> mostPlayedSongs
        else -> discoverCache[key].orEmpty()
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

    val canRefresh = mode != DiscoverMode.RECENT && mode != DiscoverMode.MOST

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DiscoverMode.entries.forEach { m ->
                FilterChip(selected = mode == m, onClick = { modeName = m.name }, label = { Text(m.label) })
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
                downloads = downloads,
                isRefreshing = loading,
                onRefresh = if (canRefresh) { { onLoad(mode, activeLanguage, true) } } else null,
                onPlay = { onPlay(it, shown) },
                onShuffle = { onShuffle(shown) },
                emptyText = emptyText,
                header = {
                    if (failed) {
                        TextButton(onClick = { onLoad(mode, activeLanguage, true) }) { Text("Retry") }
                    } else if ((mode == DiscoverMode.WEEKLY || mode == DiscoverMode.TOP) && languages.isEmpty()) {
                        TextButton(onClick = onOpenSettings) {
                            Text("Choose languages", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                },
                extraMenu = extraMenu
            )
        }
    }
}
