package com.example.offlinemusic.ui

import android.graphics.drawable.BitmapDrawable
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.palette.graphics.Palette
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun formatTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}

@Composable
fun ArtThumb(model: Any?, sizeDp: Int, round: Boolean = false) {
    val shape = if (round) CircleShape else RoundedCornerShape(10.dp)
    Box(
        Modifier.size(sizeDp.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Default.MusicNote, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        AsyncImage(
            model = model,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(sizeDp.dp)
        )
    }
}

fun Song.subtitle(): String {
    val parts = mutableListOf<String>()
    if (artist.isNotBlank()) parts += artist
    if (duration > 0) parts += formatTime(duration)
    if (published > 0) {
        parts += java.text.SimpleDateFormat("d MMM yyyy, h:mm a", java.util.Locale.getDefault()).format(java.util.Date(published))
    } else if (publishedText.isNotBlank()) {
        parts += publishedText
    }
    remote?.let { r -> OnlineSource.entries.firstOrNull { it.name == r }?.let { parts += it.label } }
    return parts.joinToString(" • ")
}

@Composable
fun SongRow(
    song: Song,
    current: Boolean,
    isPlaying: Boolean,
    actions: SongActions,
    onClick: () -> Unit,
    downloadState: DownloadState? = null,
    extraMenu: (@Composable (dismiss: () -> Unit) -> Unit)? = null
) {
    var menu by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        colors = if (current) {
            ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
        } else {
            ListItemDefaults.colors()
        },
        leadingContent = { ArtThumb(song.artworkModel(), 48) },
        headlineContent = {
            Text(song.title, maxLines = 1, fontWeight = if (current) FontWeight.Bold else null)
        },
        supportingContent = { Text(song.subtitle(), maxLines = 1) },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                when (downloadState) {
                    is DownloadState.Running -> CircularProgressIndicator(
                        progress = { downloadState.progress.coerceIn(0.05f, 1f) },
                        modifier = Modifier.padding(end = 6.dp).size(18.dp),
                        strokeWidth = 2.dp
                    )
                    is DownloadState.Completed -> Icon(
                        Icons.Default.CheckCircle,
                        "Downloaded",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(end = 4.dp).size(18.dp)
                    )
                    else -> Unit
                }
                if (current && isPlaying) Icon(Icons.Default.Equalizer, "Playing", tint = MaterialTheme.colorScheme.primary)
                IconButton(onClick = { actions.onFavorite(song) }) {
                    Icon(
                        if (song.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        "Favorite",
                        tint = if (song.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Play now") },
                            onClick = { menu = false; onClick() }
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
                        if (song.remote == null && song.album.isNotBlank() && actions.onGoToAlbum != null) {
                            DropdownMenuItem(
                                text = { Text("Go to album") },
                                onClick = { menu = false; actions.onGoToAlbum.invoke(song.album) }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Share") },
                            onClick = { menu = false; actions.onShare(song) }
                        )
                        extraMenu?.invoke { menu = false }
                        if (song.remote == null && actions.onDeleteLocal != null) {
                            DropdownMenuItem(
                                text = { Text("Delete from device") },
                                onClick = { menu = false; actions.onDeleteLocal.invoke(song) }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Info") },
                            onClick = { menu = false; showInfo = true }
                        )
                    }
                }
            }
        }
    )
    if (showInfo) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            confirmButton = { TextButton(onClick = { showInfo = false }) { Text("Close") } },
            title = { Text(song.title, maxLines = 2) },
            text = {
                val uploaded = when {
                    song.published > 0 -> java.text.SimpleDateFormat("d MMM yyyy, h:mm a", java.util.Locale.getDefault())
                        .format(java.util.Date(song.published))
                    song.publishedText.isNotBlank() -> song.publishedText
                    else -> "Unknown"
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (song.artist.isNotBlank()) Text("Artist: ${song.artist}")
                    if (song.album.isNotBlank()) Text("Album: ${song.album}")
                    if (song.duration > 0) Text("Duration: ${formatTime(song.duration)}")
                    if (song.remote != null) {
                        val src = OnlineSource.entries.firstOrNull { it.name == song.remote }?.label ?: song.remote
                        Text("Source: $src")
                        Text("Uploaded: $uploaded")
                    } else if (song.folder.isNotBlank()) {
                        Text("Folder: ${song.folder}")
                    }
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongList(
    songs: List<Song>,
    currentId: Long?,
    isPlaying: Boolean,
    actions: SongActions,
    onPlay: (Song) -> Unit,
    onShuffle: () -> Unit,
    emptyText: String,
    downloads: Map<Long, DownloadState> = emptyMap(),
    isRefreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    header: (@Composable () -> Unit)? = null,
    extraMenu: ((Song) -> (@Composable (dismiss: () -> Unit) -> Unit))? = null
) {
    val listContent: @Composable () -> Unit = {
        LazyColumn(Modifier.fillMaxSize()) {
            if (header != null) {
                item { Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) { header() } }
            }
            if (songs.isEmpty()) {
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.size(64.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.MusicNote,
                                    null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            emptyText,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                item {
                    FilledTonalButton(
                        onClick = onShuffle,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Shuffle, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Shuffle ${songs.size} songs")
                    }
                }
                items(songs, key = { it.id }) { song ->
                    SongRow(
                        song = song,
                        current = song.id == currentId,
                        isPlaying = isPlaying,
                        actions = actions,
                        onClick = { onPlay(song) },
                        downloadState = downloads[song.id],
                        extraMenu = extraMenu?.invoke(song)
                    )
                }
            }
        }
    }

    if (onRefresh != null) {
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize()
        ) {
            listContent()
        }
    } else {
        listContent()
    }
}

@Composable
fun GroupGrid(
    songs: List<Song>,
    keyOf: (Song) -> String,
    round: Boolean,
    currentId: Long?,
    isPlaying: Boolean,
    actions: SongActions,
    onPlay: (Song, List<Song>) -> Unit,
    onShuffle: (List<Song>) -> Unit,
    externalSelected: String? = null,
    onExternalConsumed: (() -> Unit)? = null
) {
    val groups = remember(songs) { songs.groupBy(keyOf).toList().sortedBy { it.first.lowercase() } }
    var selected by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(externalSelected) {
        if (externalSelected != null) {
            selected = externalSelected
            onExternalConsumed?.invoke()
        }
    }

    val selectedSongs = selected?.let { key -> groups.firstOrNull { it.first == key }?.second }

    if (selectedSongs == null) {
        if (groups.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Nothing here yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(groups, key = { it.first }) { (name, list) ->
                var menu by remember { mutableStateOf(false) }
                Card(
                    onClick = { selected = name },
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(
                        Modifier.padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            Modifier.fillMaxWidth().aspectRatio(1f)
                                .clip(if (round) CircleShape else RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.MusicNote, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            AsyncImage(
                                model = list.first().artworkModel(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            Modifier.fillMaxWidth().padding(start = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(name, maxLines = 1, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${list.size} songs",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Box {
                                IconButton(onClick = { menu = true }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Default.MoreVert, "More", modifier = Modifier.size(18.dp))
                                }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Play now") },
                                        onClick = { menu = false; actions.onPlayNowAll(list) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Play next") },
                                        onClick = { menu = false; actions.onPlayNextAll(list) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Add to queue") },
                                        onClick = { menu = false; actions.onAddAllToQueue(list) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    } else {
        BackHandler { selected = null }
        var headerMenu by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { selected = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                Text(selected.orEmpty(), Modifier.weight(1f), maxLines = 1, style = MaterialTheme.typography.titleMedium)
                Box {
                    IconButton(onClick = { headerMenu = true }) { Icon(Icons.Default.MoreVert, "More") }
                    DropdownMenu(expanded = headerMenu, onDismissRequest = { headerMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Play now") },
                            onClick = { headerMenu = false; actions.onPlayNowAll(selectedSongs) }
                        )
                        DropdownMenuItem(
                            text = { Text("Play next") },
                            onClick = { headerMenu = false; actions.onPlayNextAll(selectedSongs) }
                        )
                        DropdownMenuItem(
                            text = { Text("Add to queue") },
                            onClick = { headerMenu = false; actions.onAddAllToQueue(selectedSongs) }
                        )
                    }
                }
            }
            Box(Modifier.weight(1f)) {
                SongList(
                    songs = selectedSongs,
                    currentId = currentId,
                    isPlaying = isPlaying,
                    actions = actions,
                    onPlay = { onPlay(it, selectedSongs) },
                    onShuffle = { onShuffle(selectedSongs) },
                    emptyText = "No songs"
                )
            }
        }
    }
}

@Composable
fun PlaylistList(
    playlists: List<Playlist>,
    songsById: Map<Long, Song>,
    currentId: Long?,
    isPlaying: Boolean,
    actions: SongActions,
    downloads: Map<Long, DownloadState> = emptyMap(),
    onPlay: (Song, List<Song>) -> Unit,
    onShuffle: (List<Song>) -> Unit,
    onCreate: () -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    onRemoveSong: (String, Song) -> Unit,
    onMoveSong: (String, Int, Int) -> Unit = { _, _, _ -> },
    extraMenu: ((Song) -> (@Composable (dismiss: () -> Unit) -> Unit))? = null
) {
    var selectedId by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf<Playlist?>(null) }
    val playlist = playlists.firstOrNull { it.id == selectedId }

    if (playlist == null) {
        if (playlists.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.size(72.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.AutoMirrored.Filled.QueueMusic,
                            null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text("No playlists yet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Save your favorite mixes and queues here",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(16.dp))
                Button(onClick = onCreate) {
                    Icon(Icons.Default.Add, null)
                    Spacer(Modifier.width(8.dp))
                    Text("New playlist")
                }
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(playlists, key = { it.id }) { pl ->
                    val plSongs = pl.songIds.mapNotNull { songsById[it] }
                    var menu by remember { mutableStateOf(false) }
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ListItem(
                            modifier = Modifier.clickable { selectedId = pl.id },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            leadingContent = {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.QueueMusic,
                                            null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                            },
                            headlineContent = { Text(pl.name, maxLines = 1, fontWeight = FontWeight.SemiBold) },
                            supportingContent = { Text("${plSongs.size} songs") },
                            trailingContent = {
                                Box {
                                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More") }
                                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                        DropdownMenuItem(
                                            text = { Text("Play now") },
                                            onClick = { menu = false; actions.onPlayNowAll(plSongs) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Play next") },
                                            onClick = { menu = false; actions.onPlayNextAll(plSongs) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Add to queue") },
                                            onClick = { menu = false; actions.onAddAllToQueue(plSongs) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Rename") },
                                            onClick = { menu = false; renaming = pl }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Delete") },
                                            onClick = { menu = false; onDelete(pl.id) }
                                        )
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    } else {
        BackHandler { selectedId = null }
        val list = playlist.songIds.mapNotNull { songsById[it] }
        var headerMenu by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { selectedId = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                Text(playlist.name, Modifier.weight(1f), maxLines = 1, style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = { renaming = playlist }) { Icon(Icons.Default.Edit, "Rename") }
                Box {
                    IconButton(onClick = { headerMenu = true }) { Icon(Icons.Default.MoreVert, "More") }
                    DropdownMenu(expanded = headerMenu, onDismissRequest = { headerMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Play now") },
                            onClick = { headerMenu = false; actions.onPlayNowAll(list) }
                        )
                        DropdownMenuItem(
                            text = { Text("Play next") },
                            onClick = { headerMenu = false; actions.onPlayNextAll(list) }
                        )
                        DropdownMenuItem(
                            text = { Text("Add to queue") },
                            onClick = { headerMenu = false; actions.onAddAllToQueue(list) }
                        )
                    }
                }
            }
            Box(Modifier.weight(1f)) {
                SongList(
                    songs = list,
                    currentId = currentId,
                    isPlaying = isPlaying,
                    actions = actions,
                    downloads = downloads,
                    onPlay = { onPlay(it, list) },
                    onShuffle = { onShuffle(list) },
                    emptyText = "This playlist is empty",
                    extraMenu = { song ->
                        { dismiss ->
                            val visIdx = list.indexOfFirst { it.id == song.id }
                            val rawIdx = playlist.songIds.indexOf(song.id)
                            if (visIdx > 0 && rawIdx >= 0) {
                                val prevRawIdx = playlist.songIds.indexOf(list[visIdx - 1].id)
                                if (prevRawIdx >= 0) {
                                    DropdownMenuItem(
                                        text = { Text("Move up") },
                                        onClick = { dismiss(); onMoveSong(playlist.id, rawIdx, prevRawIdx) }
                                    )
                                }
                            }
                            if (visIdx in 0 until list.lastIndex && rawIdx >= 0) {
                                val nextRawIdx = playlist.songIds.indexOf(list[visIdx + 1].id)
                                if (nextRawIdx >= 0) {
                                    DropdownMenuItem(
                                        text = { Text("Move down") },
                                        onClick = { dismiss(); onMoveSong(playlist.id, rawIdx, nextRawIdx) }
                                    )
                                }
                            }
                            DropdownMenuItem(
                                text = { Text("Remove from playlist") },
                                onClick = { dismiss(); onRemoveSong(playlist.id, song) }
                            )
                            extraMenu?.invoke(song)?.invoke(dismiss)
                        }
                    }
                )
            }
        }
    }

    renaming?.let { pl ->
        var name by remember(pl.id) { mutableStateOf(pl.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename Playlist") },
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
                        onRename(pl.id, name.trim())
                        renaming = null
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } }
        )
    }
}

@Composable
fun MiniPlayer(
    song: Song,
    isPlaying: Boolean,
    progress: Float,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit
) {
    var dragAccumulator by remember { mutableFloatStateOf(0f) }
    Surface(
        tonalElevation = 3.dp,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { dragAccumulator = 0f },
                    onHorizontalDrag = { _, dragAmount -> dragAccumulator += dragAmount },
                    onDragEnd = {
                        if (dragAccumulator < -90f) onNext() else if (dragAccumulator > 90f) onPrev()
                        dragAccumulator = 0f
                    }
                )
            }
            .clickable(onClick = onOpen)
    ) {
        Column {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                ArtThumb(song.artworkModel(), 44)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(song.title, maxLines = 1, fontWeight = FontWeight.SemiBold)
                    Text(
                        song.artist,
                        maxLines = 1,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onPrev) { Icon(Icons.Default.SkipPrevious, "Previous") }
                FilledTonalIconButton(onClick = onToggle) {
                    Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, if (isPlaying) "Pause" else "Play")
                }
                IconButton(onClick = onNext) { Icon(Icons.Default.SkipNext, "Next") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingSheet(
    song: Song,
    settings: AppSettings,
    isPlaying: Boolean,
    position: Long,
    shuffle: Boolean,
    repeatMode: Int,
    speed: Float,
    lyricsState: LyricsUiState,
    downloadState: DownloadState?,
    availableAudioTracks: List<AudioTrackOption>,
    activeAudioLang: String,
    isFromFollowing: Boolean,
    onRequestLyrics: () -> Unit,
    onRequestAudioTracks: () -> Unit,
    onSelectAudioLanguage: (String) -> Unit,
    onDismiss: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSeek: (Long) -> Unit,
    onFavorite: () -> Unit,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onDownload: () -> Unit,
    onEqualizer: () -> Unit,
    onShare: () -> Unit,
    onQueue: () -> Unit
) {
    var langMenu by remember { mutableStateOf(false) }
    var speedMenu by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    var showLyrics by remember { mutableStateOf(false) }
    val duration = song.duration.coerceAtLeast(1L)
    val shownPos = dragging ?: position.toFloat()
    val accent = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val isYtTrack = song.remote == OnlineSource.YouTube.name || song.remote == OnlineSource.YouTubeMusic.name
    val showSeekAndSpeed = settings.seekAndSpeedAllSongs || isFromFollowing
    val showAudioLang = isYtTrack && availableAudioTracks.isNotEmpty() &&
        (!settings.audioLangFollowingOnly || isFromFollowing)

    val ctx = LocalContext.current
    val baseBg = MaterialTheme.colorScheme.surfaceContainerLow
    var extractedColor by remember(song.id) { mutableStateOf<Color?>(null) }

    LaunchedEffect(song.id, settings.lowPower) {
        if (settings.lowPower) {
            extractedColor = null
            return@LaunchedEffect
        }
        val art = song.artworkModel()
        val colorInt = withContext(Dispatchers.IO) {
            val req = ImageRequest.Builder(ctx)
                .data(art)
                .size(160)
                .allowHardware(false)
                .build()
            val res = runCatching { ctx.imageLoader.execute(req) }.getOrNull()
            val bmp = (res as? SuccessResult)?.drawable?.let { it as? BitmapDrawable }?.bitmap ?: return@withContext null
            val palette = Palette.from(bmp).generate()
            palette.getDarkMutedColor(palette.getMutedColor(palette.getDominantColor(0)))
        }
        extractedColor = colorInt?.takeIf { it != 0 }?.let { Color(it).copy(alpha = 0.45f) }
    }
    val topTint by animateColorAsState(targetValue = extractedColor ?: baseBg, label = "PlayerTint")

    LaunchedEffect(song.id) {
        if (isYtTrack) onRequestAudioTracks()
    }

    LaunchedEffect(showLyrics, song.id) {
        if (showLyrics) onRequestLyrics()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = topTint
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(topTint, baseBg)))
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(top = 10.dp, bottom = 12.dp)
        ) {
            val fixedControlsBudget = if (showSeekAndSpeed) 318.dp else 268.dp
            val minSpacingBudget = 60.dp
            val artSize = minOf(maxWidth, (maxHeight - fixedControlsBudget - minSpacingBudget).coerceAtLeast(160.dp))
            Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    Modifier
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(muted.copy(alpha = 0.45f))
                )
                if (showLyrics) {
                    Spacer(Modifier.height(12.dp))
                    LyricsPanel(
                        state = lyricsState,
                        positionMs = position,
                        onSeek = onSeek,
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )
                    Spacer(Modifier.height(16.dp))
                } else {
                    Spacer(Modifier.weight(1f))
                    var artDrag by remember { mutableFloatStateOf(0f) }
                    Surface(
                        shape = RoundedCornerShape(if (settings.lowPower) 12.dp else 28.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shadowElevation = if (settings.lowPower) 0.dp else 12.dp,
                        modifier = Modifier
                            .size(artSize)
                            .pointerInput(Unit) {
                                detectHorizontalDragGestures(
                                    onDragStart = { artDrag = 0f },
                                    onHorizontalDrag = { _, d -> artDrag += d },
                                    onDragEnd = {
                                        if (artDrag < -110f) onNext() else if (artDrag > 110f) onPrev()
                                        artDrag = 0f
                                    }
                                )
                            }
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.MusicNote, null, Modifier.size(72.dp), tint = muted)
                            AsyncImage(
                                model = song.artworkModel(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(song.title, maxLines = 1, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(song.artist, maxLines = 1, color = muted)
                    }
                    if (showAudioLang) {
                        Box {
                            Row(
                                Modifier.clickable { langMenu = true }.padding(horizontal = 6.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Language, "Audio language", tint = accent, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(3.dp))
                                Text(
                                    if (activeAudioLang == "original") "ORIG" else activeAudioLang.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            DropdownMenu(expanded = langMenu, onDismissRequest = { langMenu = false }) {
                                availableAudioTracks.forEach { track ->
                                    DropdownMenuItem(
                                        text = { Text(track.label) },
                                        leadingIcon = {
                                            if (activeAudioLang.equals(track.code, ignoreCase = true)) {
                                                Icon(Icons.Default.Check, null)
                                            }
                                        },
                                        onClick = {
                                            langMenu = false
                                            onSelectAudioLanguage(track.code)
                                        }
                                    )
                                }
                            }
                        }
                    }
                    IconButton(onClick = { showLyrics = !showLyrics }) {
                        Icon(Icons.Default.Lyrics, "Lyrics", tint = if (showLyrics) accent else muted)
                    }
                    IconButton(onClick = onFavorite) {
                        Icon(
                            if (song.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            "Favorite",
                            tint = if (song.isFavorite) accent else muted
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Slider(
                    value = shownPos.coerceIn(0f, duration.toFloat()),
                    onValueChange = { dragging = it },
                    onValueChangeFinished = {
                        dragging?.let { onSeek(it.toLong()) }
                        dragging = null
                    },
                    valueRange = 0f..duration.toFloat()
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatTime(shownPos.toLong()), style = MaterialTheme.typography.labelMedium)
                    Text(formatTime(duration), style = MaterialTheme.typography.labelMedium)
                }

                if (showLyrics) Spacer(Modifier.height(10.dp)) else Spacer(Modifier.weight(1f))

                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (showSeekAndSpeed) {
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(onClick = { onSeek((position - 10_000L).coerceAtLeast(0L)) }) {
                                Icon(Icons.Default.Replay10, "Rewind 10 seconds", Modifier.size(22.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("-10s")
                            }
                            Spacer(Modifier.width(10.dp))
                            Box {
                                Surface(
                                    onClick = { speedMenu = true },
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                                ) {
                                    Row(
                                        Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Default.Speed,
                                            "Playback speed",
                                            tint = if (speed != 1f) accent else muted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            "${"%.2f".format(speed).trimEnd('0').trimEnd('.')}x",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (speed != 1f) accent else MaterialTheme.colorScheme.onSurface
                                        )
                                        Icon(
                                            Icons.Default.ArrowDropDown,
                                            null,
                                            tint = muted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                DropdownMenu(expanded = speedMenu, onDismissRequest = { speedMenu = false }) {
                                    listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).forEach { s ->
                                        val selected = kotlin.math.abs(speed - s) < 0.01f
                                        DropdownMenuItem(
                                            text = { Text("${"%.2f".format(s).trimEnd('0').trimEnd('.')}x") },
                                            leadingIcon = { if (selected) Icon(Icons.Default.Check, null) },
                                            onClick = {
                                                speedMenu = false
                                                onSelectSpeed(s)
                                            }
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            TextButton(onClick = { onSeek((position + 10_000L).coerceAtMost(duration)) }) {
                                Text("+10s")
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.Default.Forward10, "Forward 10 seconds", Modifier.size(22.dp))
                            }
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onShuffle, modifier = Modifier.size(44.dp)) {
                            Icon(Icons.Default.Shuffle, "Shuffle", tint = if (shuffle) accent else muted, modifier = Modifier.size(24.dp))
                        }
                        IconButton(onClick = onPrev, modifier = Modifier.size(52.dp)) {
                            Icon(Icons.Default.SkipPrevious, "Previous", Modifier.size(38.dp))
                        }
                        FilledIconButton(
                            onClick = onToggle,
                            modifier = Modifier.size(width = 96.dp, height = 72.dp),
                            shape = if (isPlaying) RoundedCornerShape(24.dp) else CircleShape,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Icon(
                                if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                if (isPlaying) "Pause" else "Play",
                                Modifier.size(40.dp)
                            )
                        }
                        IconButton(onClick = onNext, modifier = Modifier.size(52.dp)) {
                            Icon(Icons.Default.SkipNext, "Next", Modifier.size(38.dp))
                        }
                        IconButton(onClick = onRepeat, modifier = Modifier.size(44.dp)) {
                            Icon(
                                if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                                "Repeat",
                                tint = if (repeatMode == Player.REPEAT_MODE_OFF) muted else accent,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (song.remote != null) {
                                val dlEnabled = downloadState !is DownloadState.Completed && downloadState !is DownloadState.Running
                                IconButton(
                                    onClick = onDownload,
                                    enabled = dlEnabled,
                                    modifier = Modifier.size(42.dp)
                                ) {
                                    when (downloadState) {
                                        is DownloadState.Running -> CircularProgressIndicator(
                                            progress = { downloadState.progress.coerceIn(0.05f, 1f) },
                                            modifier = Modifier.size(20.dp),
                                            strokeWidth = 2.dp
                                        )
                                        is DownloadState.Completed -> Icon(
                                            Icons.Default.CheckCircle,
                                            "Downloaded",
                                            tint = accent,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        else -> Icon(
                                            Icons.Default.Download,
                                            "Download",
                                            tint = muted,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = onEqualizer, modifier = Modifier.size(42.dp)) {
                                Icon(Icons.Default.Equalizer, "Equalizer", tint = muted, modifier = Modifier.size(22.dp))
                            }
                            IconButton(onClick = onShare, modifier = Modifier.size(42.dp)) {
                                Icon(Icons.Default.Share, "Share", tint = muted, modifier = Modifier.size(22.dp))
                            }
                            IconButton(onClick = onQueue, modifier = Modifier.size(42.dp)) {
                                Icon(Icons.AutoMirrored.Filled.QueueMusic, "Queue", tint = muted, modifier = Modifier.size(22.dp))
                            }
                        }
                    }
                }

                if (showLyrics) Spacer(Modifier.height(8.dp)) else Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun LyricsPanel(
    state: LyricsUiState,
    positionMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f))
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        when (state) {
            LyricsUiState.Idle, LyricsUiState.Loading -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Spacer(Modifier.height(12.dp))
                Text("Looking up lyrics…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LyricsUiState.NotFound -> Text(
                "No lyrics found for this track",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            is LyricsUiState.Loaded -> {
                val data = state.data
                if (data.synced.isNotEmpty()) {
                    val activeIndex = LrcParser.activeLineIndex(data.synced, positionMs)
                    val listState = rememberLazyListState()
                    LaunchedEffect(activeIndex) {
                        if (activeIndex >= 0) {
                            listState.animateScrollToItem((activeIndex - 2).coerceAtLeast(0))
                        }
                    }
                    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                        itemsIndexed(data.synced, key = { i, line -> "${line.timeMs}_$i" }) { i, line ->
                            val isActive = i == activeIndex
                            Text(
                                text = line.text,
                                style = if (isActive) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onSeek(line.timeMs) }
                                    .padding(vertical = 8.dp, horizontal = 4.dp)
                            )
                        }
                        if (data.source.isNotBlank()) {
                            item {
                                Text(
                                    "Source: ${data.source}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 12.dp)
                                )
                            }
                        }
                    }
                } else {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        Text(data.plain.orEmpty(), style = MaterialTheme.typography.bodyLarge)
                        if (data.source.isNotBlank()) {
                            Spacer(Modifier.height(12.dp))
                            Text(
                                "Source: ${data.source}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

// NowPlayingSheet speed control now uses an inline dropdown menu.
