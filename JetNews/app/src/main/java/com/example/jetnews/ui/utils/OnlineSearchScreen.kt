package com.example.jetnews.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Searches YouTube, YouTube Music and JioSaavn. [onPlay] receives a track with a resolved stream URL. */
@Composable
fun OnlineSearchScreen(
    initialQuery: String,
    isPlaying: Boolean,
    onToggle: () -> Unit,
    onPlay: (OnlineTrack) -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val repo = remember { OnlineMusicRepository(ctx.applicationContext) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var query by remember { mutableStateOf(initialQuery) }
    var results by remember { mutableStateOf<List<OnlineResult>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var current by remember { mutableStateOf<OnlineTrack?>(null) }
    var downloading by remember { mutableStateOf(false) }
    var searchJob by remember { mutableStateOf<Job?>(null) }

    fun search() {
        val q = query.trim()
        if (q.isEmpty()) return
        searchJob?.cancel()
        searchJob = scope.launch {
            loading = true
            try {
                results = repo.search(q)
            } finally {
                loading = false
            }
        }
    }

    fun play(track: OnlineTrack) {
        scope.launch {
            loading = true
            try {
                val resolved = repo.resolve(track)
                current = resolved
                onPlay(resolved)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                snackbar.showSnackbar("Can't play: ${e.message ?: "unknown error"}")
            } finally {
                loading = false
            }
        }
    }

    fun download(track: OnlineTrack) {
        if (downloading) return
        scope.launch {
            downloading = true
            val message = try {
                "Saved to Music/OfflineMusic: ${repo.download(track)}"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                "Download failed: ${e.message ?: "unknown error"}"
            }
            downloading = false
            snackbar.showSnackbar(message)
        }
    }

    LaunchedEffect(Unit) { if (initialQuery.isNotBlank()) search() }

    SubScreen(title = "Search online", onBack = onBack) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                current?.let { track ->
                    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Thumb(track.thumbnailUrl)
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                                Text(track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                            }
                            IconButton(onClick = onToggle) {
                                Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, if (isPlaying) "Pause" else "Play")
                            }
                            if (downloading) {
                                CircularProgressIndicator(Modifier.size(24.dp))
                            } else {
                                IconButton(onClick = { download(track) }) { Icon(Icons.Default.Download, "Download") }
                            }
                        }
                    }
                }
            },
        ) { pad ->
            Column(Modifier.padding(pad).fillMaxSize()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text("Search YouTube, YouTube Music, JioSaavn") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search() }),
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                LazyColumn(Modifier.fillMaxSize()) {
                    results.forEach { result ->
                        item(key = "header-${result.source}") {
                            Text(
                                result.source.label,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                        if (result.error != null) {
                            item(key = "error-${result.source}") {
                                Text(
                                    result.error,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            }
                        }
                        items(result.tracks, key = { "${result.source}-${it.id}" }) { track ->
                            ListItem(
                                modifier = Modifier.clickable { play(track) },
                                leadingContent = { Thumb(track.thumbnailUrl) },
                                headlineContent = { Text(track.title, maxLines = 2) },
                                supportingContent = { Text(track.artist, maxLines = 1) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Thumb(url: String?) {
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)),
    )
}
