package com.example.offlinemusic.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubScreen(
    title: String,
    onBack: () -> Unit,
    snackbarHostState: SnackbarHostState? = null,
    actions: @Composable () -> Unit = {},
    content: @Composable BoxScope.() -> Unit
) {
    Scaffold(
        snackbarHost = { snackbarHostState?.let { SnackbarHost(it) } },
        topBar = {
            TopAppBar(
                title = { Text(title, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                actions = { actions() }
            )
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) { content() }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary
    )
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        modifier = Modifier.clickable { onChange(!checked) },
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        trailingContent = { Switch(checked = checked, onCheckedChange = onChange) }
    )
}

@Composable
fun SettingsScreen(
    settings: AppSettings,
    folders: List<Pair<String, Int>>,
    onChange: (AppSettings) -> Unit,
    onExportBackup: () -> String,
    onImportBackup: (String) -> Boolean,
    onBack: () -> Unit
) {
    val ctx = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val ok = runCatching {
            ctx.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(onExportBackup().toByteArray())
            } ?: error("Cannot write file")
        }.isSuccess
        scope.launch {
            snackbar.showSnackbar(if (ok) "Backup exported" else "Couldn't export backup")
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val raw = runCatching {
            ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()

        val ok = raw != null && onImportBackup(raw)
        scope.launch {
            snackbar.showSnackbar(if (ok) "Settings, favorites & playlists imported" else "Invalid backup file")
        }
    }

    SubScreen(title = "Settings", onBack = onBack, snackbarHostState = snackbar) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            SectionTitle("Appearance")
            var themeMenu by remember { mutableStateOf(false) }
            Box {
                ListItem(
                    modifier = Modifier.clickable { themeMenu = true },
                    headlineContent = { Text("Theme") },
                    supportingContent = { Text(settings.theme.label) }
                )
                DropdownMenu(expanded = themeMenu, onDismissRequest = { themeMenu = false }) {
                    ThemeMode.entries.forEach { mode ->
                        DropdownMenuItem(
                            text = { Text(mode.label) },
                            onClick = {
                                themeMenu = false
                                onChange(settings.copy(theme = mode))
                            }
                        )
                    }
                }
            }
            SwitchRow(
                "Dynamic color",
                "Use wallpaper colors (Android 12+)",
                settings.dynamicColor
            ) { onChange(settings.copy(dynamicColor = it)) }
            SwitchRow(
                "Reduce animations",
                "Skip transitions between tabs",
                settings.reduceAnimations
            ) { onChange(settings.copy(reduceAnimations = it)) }
            SwitchRow(
                "Low power mode",
                "Update the UI less often while playing",
                settings.lowPower
            ) { onChange(settings.copy(lowPower = it)) }

            HorizontalDivider()
            SectionTitle("Streaming & audio quality")
            Text(
                "Streaming & download quality (All sources)",
                Modifier.padding(horizontal = 20.dp),
                style = MaterialTheme.typography.bodyLarge
            )
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AudioQuality.entries.forEach { q ->
                    FilterChip(
                        selected = settings.audioQuality == q,
                        onClick = { onChange(settings.copy(audioQuality = q)) },
                        label = { Text(q.label) }
                    )
                }
            }
            Text(
                "Default video audio language",
                Modifier.padding(horizontal = 20.dp),
                style = MaterialTheme.typography.bodyLarge
            )
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AUDIO_LANGUAGE_OPTIONS.forEach { (code, label) ->
                    FilterChip(
                        selected = settings.preferredAudioLanguage.equals(code, ignoreCase = true),
                        onClick = { onChange(settings.copy(preferredAudioLanguage = code)) },
                        label = { Text(label) }
                    )
                }
            }

            HorizontalDivider()
            SectionTitle("Music language")
            Text(
                "Weekly and top 20 songs on the Discover tab follow these languages",
                Modifier.padding(horizontal = 20.dp),
                style = MaterialTheme.typography.bodyMedium
            )
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MUSIC_LANGUAGES.forEach { lang ->
                    val on = lang in settings.musicLanguages
                    FilterChip(
                        selected = on,
                        onClick = {
                            onChange(
                                settings.copy(
                                    musicLanguages = if (on) settings.musicLanguages - lang else settings.musicLanguages + lang
                                )
                            )
                        },
                        label = { Text(lang) }
                    )
                }
            }

            HorizontalDivider()
            SectionTitle("Followed channels")
            if (settings.followedChannels.isEmpty()) {
                Text(
                    "Open a channel from search and tap Follow",
                    Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
            }
            settings.followedChannels.forEach { ch ->
                ListItem(
                    headlineContent = { Text(ch.name, maxLines = 1) },
                    trailingContent = {
                        TextButton(onClick = {
                            onChange(settings.copy(followedChannels = settings.followedChannels.filterNot { it.url == ch.url }))
                        }) { Text("Unfollow") }
                    }
                )
            }

            HorizontalDivider()
            SectionTitle("Library")
            SwitchRow(
                "Offline songs",
                "Load songs stored on this device",
                settings.offlineSongs
            ) { onChange(settings.copy(offlineSongs = it)) }
            Text(
                "Default sort order",
                Modifier.padding(horizontal = 20.dp),
                style = MaterialTheme.typography.bodyLarge
            )
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SortOrder.entries.forEach { order ->
                    FilterChip(
                        selected = settings.defaultSort == order,
                        onClick = { onChange(settings.copy(defaultSort = order)) },
                        label = { Text(order.label, maxLines = 1) }
                    )
                }
            }
            Text(
                "Ignore tracks shorter than ${settings.minDurationSec} s",
                Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodyLarge
            )
            Slider(
                value = settings.minDurationSec.toFloat(),
                onValueChange = { onChange(settings.copy(minDurationSec = it.toInt())) },
                valueRange = 0f..120f,
                modifier = Modifier.padding(horizontal = 20.dp)
            )

            HorizontalDivider()
            SectionTitle("Playback")
            SwitchRow(
                "Resume on launch",
                "Restore the last queue when the app starts",
                settings.resumeOnLaunch
            ) { onChange(settings.copy(resumeOnLaunch = it)) }
            SwitchRow(
                "Skip silence",
                "Fast-forward silent gaps during playback",
                settings.skipSilence
            ) { onChange(settings.copy(skipSilence = it)) }

            HorizontalDivider()
            SectionTitle("Folders")
            if (folders.isEmpty()) {
                Text("No folders found", Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            }
            folders.forEach { (folder, count) ->
                val visible = folder !in settings.hiddenFolders
                ListItem(
                    modifier = Modifier.clickable {
                        val hidden = if (visible) settings.hiddenFolders + folder else settings.hiddenFolders - folder
                        onChange(settings.copy(hiddenFolders = hidden))
                    },
                    headlineContent = { Text(folder, maxLines = 1) },
                    supportingContent = { Text("$count songs") },
                    trailingContent = {
                        Checkbox(checked = visible, onCheckedChange = {
                            val hidden = if (it) settings.hiddenFolders - folder else settings.hiddenFolders + folder
                            onChange(settings.copy(hiddenFolders = hidden))
                        })
                    }
                )
            }

            HorizontalDivider()
            SectionTitle("Backup & restore")
            ListItem(
                modifier = Modifier.clickable { exportLauncher.launch("beats-backup.json") },
                leadingContent = { Icon(Icons.Default.FileUpload, null) },
                headlineContent = { Text("Export all settings & library") },
                supportingContent = { Text("Save settings, channels, equalizer, favorites, playlists & links") }
            )
            ListItem(
                modifier = Modifier.clickable {
                    importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                },
                leadingContent = { Icon(Icons.Default.FileDownload, null) },
                headlineContent = { Text("Import settings & library") },
                supportingContent = { Text("Restore from a previously exported JSON backup") }
            )
        }
    }
}

fun buildStableQueueKeys(items: List<QueueItem>): List<String> {
    val seen = HashMap<String, Int>()
    return items.map { item ->
        val occ = (seen[item.mediaId] ?: 0) + 1
        seen[item.mediaId] = occ
        "${item.mediaId}#$occ"
    }
}

@Composable
fun QueueScreen(
    items: List<QueueItem>,
    currentIndex: Int,
    onPlayAt: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onShuffle: () -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit
) {
    val keys = remember(items) { buildStableQueueKeys(items) }
    val totalDurationMs = remember(items) { items.sumOf { it.duration.coerceAtLeast(0L) } }
    val titleText = if (totalDurationMs > 0L) {
        "Queue (${items.size} • ${formatTime(totalDurationMs)})"
    } else {
        "Queue (${items.size})"
    }
    SubScreen(
        title = titleText,
        onBack = onBack,
        actions = {
            if (items.size > 1) {
                IconButton(onClick = onShuffle) { Icon(Icons.Default.Shuffle, "Shuffle queue") }
            }
            if (items.isNotEmpty()) {
                IconButton(onClick = onClear) { Icon(Icons.Default.Delete, "Clear queue") }
            }
        }
    ) {
        if (items.isEmpty()) {
            Text("The queue is empty", Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(items, key = { i, _ -> keys[i] }) { i, item ->
                    val current = i == currentIndex
                    val sub = if (item.duration > 0L) {
                        listOf(item.artist, formatTime(item.duration)).filter { it.isNotBlank() }.joinToString(" • ")
                    } else {
                        item.artist
                    }
                    ListItem(
                        modifier = Modifier.clickable { onPlayAt(i) },
                        colors = if (current) {
                            ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                        } else {
                            ListItemDefaults.colors()
                        },
                        leadingContent = { ArtThumb(item.art, 48) },
                        headlineContent = { Text(item.title, maxLines = 1, fontWeight = if (current) FontWeight.Bold else null) },
                        supportingContent = { Text(sub, maxLines = 1) },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { onMove(i, i - 1) }, enabled = i > 0) {
                                    Icon(Icons.Default.KeyboardArrowUp, "Move up")
                                }
                                IconButton(onClick = { onMove(i, i + 1) }, enabled = i < items.size - 1) {
                                    Icon(Icons.Default.KeyboardArrowDown, "Move down")
                                }
                                IconButton(onClick = { onRemove(i) }) { Icon(Icons.Default.Remove, "Remove") }
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun DownloadsScreen(
    entries: List<DownloadEntry>,
    onCancel: (Long) -> Unit,
    onRetry: (Song) -> Unit,
    onClearFinished: () -> Unit,
    onBack: () -> Unit
) {
    val hasFinished = entries.any { it.state !is DownloadState.Running }
    SubScreen(
        title = "Downloads (${entries.size})",
        onBack = onBack,
        actions = {
            if (hasFinished) {
                TextButton(onClick = onClearFinished) { Text("Clear") }
            }
        }
    ) {
        if (entries.isEmpty()) {
            Text(
                "No downloads yet",
                Modifier.align(Alignment.Center),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(entries, key = { it.song.id }) { entry ->
                    val state = entry.state
                    ListItem(
                        leadingContent = { ArtThumb(entry.song.artworkModel(), 48) },
                        headlineContent = { Text(entry.song.title, maxLines = 1) },
                        supportingContent = {
                            Column {
                                when (state) {
                                    is DownloadState.Running -> {
                                        Text("Downloading ${(state.progress * 100).toInt()}%")
                                        Spacer(Modifier.height(4.dp))
                                        LinearProgressIndicator(
                                            progress = { state.progress.coerceIn(0f, 1f) },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    is DownloadState.Completed -> Text(state.message, maxLines = 1)
                                    is DownloadState.Failed -> Text(
                                        state.message,
                                        maxLines = 1,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        },
                        trailingContent = {
                            when (state) {
                                is DownloadState.Running -> IconButton(onClick = { onCancel(entry.song.id) }) {
                                    Icon(Icons.Default.Close, "Cancel")
                                }
                                is DownloadState.Completed -> Icon(
                                    Icons.Default.CheckCircle,
                                    "Downloaded",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                                is DownloadState.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Default.ErrorOutline,
                                        "Failed",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    IconButton(onClick = { onRetry(entry.song) }) {
                                        Icon(Icons.Default.Refresh, "Retry")
                                    }
                                }
                            }
                        }
                    )
                }
            }
        }
    }
}
