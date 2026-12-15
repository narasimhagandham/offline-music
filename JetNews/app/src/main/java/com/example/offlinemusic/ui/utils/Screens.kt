package com.example.offlinemusic.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
private fun SettingsCard(
    icon: ImageVector,
    title: String,
    summary: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(vertical = 6.dp)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!expanded && !summary.isNullOrBlank()) {
                        Text(
                            summary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(Modifier.padding(bottom = 4.dp)) {
                    content()
                }
            }
        }
    }
}

@Composable
private fun CardDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    )
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        modifier = Modifier.clickable { onChange(!checked) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        headlineContent = { Text(title, fontWeight = FontWeight.Medium) },
        supportingContent = { Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant) },
        trailingContent = { Switch(checked = checked, onCheckedChange = onChange) }
    )
}

@Composable
private fun PickerRow(title: String, value: String, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        headlineContent = { Text(title, fontWeight = FontWeight.Medium) },
        supportingContent = {
            Text(
                value,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.primary
            )
        }
    )
}

@Composable
fun SettingsScreen(
    settings: AppSettings,
    folders: List<Pair<String, Int>>,
    autoBackupLocation: String = "Downloads/Beats/$AUTO_BACKUP_FILENAME",
    lastAutoBackupAt: Long = 0L,
    onChange: (AppSettings) -> Unit,
    onOpenEqualizer: () -> Unit = {},
    onSelectAutoBackupFolder: (Uri) -> Boolean = { false },
    onExportBackup: () -> String,
    onImportBackup: (String) -> Boolean,
    onBack: () -> Unit
) {
    val ctx = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showThemeDialog by remember { mutableStateOf(false) }
    var showAudioLangDialog by remember { mutableStateOf(false) }
    var showMusicLangDialog by remember { mutableStateOf(false) }
    var showSortDialog by remember { mutableStateOf(false) }
    var channelsExpanded by remember { mutableStateOf(false) }
    var foldersExpanded by remember { mutableStateOf(false) }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val ok = onSelectAutoBackupFolder(uri)
        scope.launch {
            snackbar.showSnackbar(if (ok) "Auto-backup folder updated" else "Couldn't use selected folder")
        }
    }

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
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SettingsCard(
                icon = Icons.Default.Palette,
                title = "Appearance",
                summary = "${settings.theme.label}${if (settings.dynamicColor) " • Dynamic" else ""}"
            ) {
                PickerRow("Theme", settings.theme.label) { showThemeDialog = true }
                CardDivider()
                SwitchRow(
                    "Dynamic color",
                    "Match wallpaper colors on Android 12+",
                    settings.dynamicColor
                ) { onChange(settings.copy(dynamicColor = it)) }
                CardDivider()
                SwitchRow(
                    "Low power mode",
                    "Refresh UI less frequently during playback",
                    settings.lowPower
                ) { onChange(settings.copy(lowPower = it)) }
            }

            SettingsCard(
                icon = Icons.Default.GraphicEq,
                title = "Playback & audio",
                summary = "${settings.audioQuality.targetKbps} kbps • Equalizer • Speed & audio controls"
            ) {
                ListItem(
                    modifier = Modifier.clickable(onClick = onOpenEqualizer),
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    leadingContent = { Icon(Icons.Default.Equalizer, null, tint = MaterialTheme.colorScheme.primary) },
                    headlineContent = { Text("Equalizer", fontWeight = FontWeight.Medium) },
                    supportingContent = { Text("Adjust presets, frequency bands & bass boost") }
                )
                CardDivider()
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text("Streaming & download quality", fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AudioQuality.entries.forEach { q ->
                            val shortLabel = when (q) {
                                AudioQuality.LOW -> "96 kbps"
                                AudioQuality.MEDIUM -> "160 kbps"
                                AudioQuality.HIGH -> "320 kbps"
                            }
                            FilterChip(
                                selected = settings.audioQuality == q,
                                onClick = { onChange(settings.copy(audioQuality = q)) },
                                label = { Text(shortLabel, maxLines = 1) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                CardDivider()
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text("Search servers", fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Choose which online servers Search queries",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    OnlineSource.entries.chunked(2).forEach { pair ->
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pair.forEach { src ->
                                val enabled = src.name in settings.enabledSearchSources
                                FilterChip(
                                    selected = enabled,
                                    onClick = {
                                        val next = if (enabled) {
                                            settings.enabledSearchSources - src.name
                                        } else {
                                            settings.enabledSearchSources + src.name
                                        }
                                        onChange(settings.copy(enabledSearchSources = next))
                                    },
                                    label = { Text(src.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
                CardDivider()
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text("10s seek & playback speed controls", fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !settings.seekAndSpeedAllSongs,
                            onClick = { onChange(settings.copy(seekAndSpeedAllSongs = false)) },
                            label = { Text("Following videos only", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = settings.seekAndSpeedAllSongs,
                            onClick = { onChange(settings.copy(seekAndSpeedAllSongs = true)) },
                            label = { Text("All songs & videos", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                CardDivider()
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text("Track audio language selector", fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = settings.audioLangFollowingOnly,
                            onClick = { onChange(settings.copy(audioLangFollowingOnly = true)) },
                            label = { Text("Following videos only", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = !settings.audioLangFollowingOnly,
                            onClick = { onChange(settings.copy(audioLangFollowingOnly = false)) },
                            label = { Text("All YouTube tracks", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                CardDivider()
                PickerRow(
                    "Default video audio language",
                    audioLanguageLabel(settings.preferredAudioLanguage)
                ) { showAudioLangDialog = true }
                CardDivider()
                SwitchRow(
                    "Resume on launch",
                    "Restore the last queue when opening Beats",
                    settings.resumeOnLaunch
                ) { onChange(settings.copy(resumeOnLaunch = it)) }
                CardDivider()
                SwitchRow(
                    "Skip silence",
                    "Fast-forward silent gaps during playback",
                    settings.skipSilence
                ) { onChange(settings.copy(skipSilence = it)) }
            }

            SettingsCard(
                icon = Icons.Default.Explore,
                title = "Discover & following",
                summary = "${settings.musicLanguages.size} languages • ${settings.followedChannels.size} channels"
            ) {
                val langSummary = if (settings.musicLanguages.isEmpty()) {
                    "None selected — tap to choose"
                } else {
                    settings.musicLanguages.joinToString()
                }
                PickerRow("Music languages", langSummary) { showMusicLangDialog = true }
                CardDivider()
                ListItem(
                    modifier = Modifier.clickable { channelsExpanded = !channelsExpanded },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text("Followed channels", fontWeight = FontWeight.Medium) },
                    supportingContent = {
                        Text(
                            if (settings.followedChannels.isEmpty()) {
                                "Open a channel from Search and tap Follow"
                            } else {
                                "${settings.followedChannels.size} channels"
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingContent = {
                        if (settings.followedChannels.isNotEmpty()) {
                            Icon(
                                if (channelsExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                "Toggle channels"
                            )
                        }
                    }
                )
                AnimatedVisibility(visible = channelsExpanded && settings.followedChannels.isNotEmpty()) {
                    Column {
                        settings.followedChannels.forEach { ch ->
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                leadingContent = {
                                    ArtThumb(
                                        model = ch.thumbnail?.let { Uri.parse(upgradeThumbUrl(it)) },
                                        sizeDp = 36,
                                        round = true
                                    )
                                },
                                headlineContent = { Text(ch.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                trailingContent = {
                                    TextButton(onClick = {
                                        onChange(settings.copy(followedChannels = settings.followedChannels.filterNot { it.url == ch.url }))
                                    }) { Text("Unfollow") }
                                }
                            )
                        }
                    }
                }
            }

            SettingsCard(
                icon = Icons.Default.LibraryMusic,
                title = "Local library",
                summary = if (settings.offlineSongs) "Offline enabled • Sort: ${settings.defaultSort.label}" else "Offline songs disabled"
            ) {
                SwitchRow(
                    "Offline songs",
                    "Show device music and Songs/Albums tabs",
                    settings.offlineSongs
                ) { onChange(settings.copy(offlineSongs = it)) }
                CardDivider()
                PickerRow("Default sort order", settings.defaultSort.label) { showSortDialog = true }
                CardDivider()
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Ignore short tracks", fontWeight = FontWeight.Medium)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                "< ${settings.minDurationSec} s",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Slider(
                        value = settings.minDurationSec.toFloat(),
                        onValueChange = { onChange(settings.copy(minDurationSec = it.toInt())) },
                        valueRange = 0f..120f
                    )
                }
                CardDivider()
                val visibleCount = folders.count { it.first !in settings.hiddenFolders }
                ListItem(
                    modifier = Modifier.clickable(enabled = folders.isNotEmpty()) { foldersExpanded = !foldersExpanded },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text("Music folders", fontWeight = FontWeight.Medium) },
                    supportingContent = {
                        Text(
                            if (folders.isEmpty()) "No folders found" else "$visibleCount of ${folders.size} visible",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingContent = {
                        if (folders.isNotEmpty()) {
                            Icon(
                                if (foldersExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                "Toggle folders"
                            )
                        }
                    }
                )
                AnimatedVisibility(visible = foldersExpanded && folders.isNotEmpty()) {
                    Column {
                        folders.forEach { (folder, count) ->
                            val visible = folder !in settings.hiddenFolders
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                modifier = Modifier.clickable {
                                    val hidden = if (visible) settings.hiddenFolders + folder else settings.hiddenFolders - folder
                                    onChange(settings.copy(hiddenFolders = hidden))
                                },
                                headlineContent = { Text(folder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = { Text("$count songs") },
                                trailingContent = {
                                    Checkbox(checked = visible, onCheckedChange = {
                                        val hidden = if (it) settings.hiddenFolders - folder else settings.hiddenFolders + folder
                                        onChange(settings.copy(hiddenFolders = hidden))
                                    })
                                }
                            )
                        }
                    }
                }
            }

            SettingsCard(
                icon = Icons.Default.Backup,
                title = "Backup & restore",
                summary = if (settings.autoBackup) "Auto backup on" else "Auto backup off"
            ) {
                val backupStatus = remember(lastAutoBackupAt, autoBackupLocation, settings.autoBackup) {
                    when {
                        !settings.autoBackup -> "Auto backup off ($autoBackupLocation)"
                        lastAutoBackupAt > 0L -> {
                            val timeStr = java.text.DateFormat.getDateTimeInstance(
                                java.text.DateFormat.SHORT,
                                java.text.DateFormat.SHORT
                            ).format(java.util.Date(lastAutoBackupAt))
                            "Updated $timeStr • $autoBackupLocation"
                        }
                        else -> "Saves automatically on likes, playlists & settings changes"
                    }
                }
                SwitchRow(
                    "Auto backup",
                    backupStatus,
                    settings.autoBackup
                ) { onChange(settings.copy(autoBackup = it)) }
                CardDivider()
                ListItem(
                    modifier = Modifier.clickable { folderPickerLauncher.launch(null) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    leadingContent = { Icon(Icons.Default.FolderOpen, null, tint = MaterialTheme.colorScheme.primary) },
                    headlineContent = { Text("Auto-backup folder", fontWeight = FontWeight.Medium) },
                    supportingContent = {
                        Text(
                            "$autoBackupLocation (pick folder to persist across reinstall on Android 11+)",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                )
                CardDivider()
                ListItem(
                    modifier = Modifier.clickable { exportLauncher.launch(MANUAL_BACKUP_FILENAME) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    leadingContent = { Icon(Icons.Default.FileUpload, null, tint = MaterialTheme.colorScheme.primary) },
                    headlineContent = { Text("Export settings & library", fontWeight = FontWeight.Medium) },
                    supportingContent = { Text("Save settings, channels, equalizer, favorites, playlists & links") }
                )
                CardDivider()
                ListItem(
                    modifier = Modifier.clickable {
                        importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    leadingContent = { Icon(Icons.Default.FileDownload, null, tint = MaterialTheme.colorScheme.primary) },
                    headlineContent = { Text("Import settings & library", fontWeight = FontWeight.Medium) },
                    supportingContent = { Text("Restore from a previously exported JSON backup") }
                )
            }

            SettingsCard(
                icon = Icons.Default.Info,
                title = "About",
                summary = "Beats v1.0 • GL Narasimha"
            ) {
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text("Beats", fontWeight = FontWeight.Medium) },
                    supportingContent = { Text("Offline & online music player") }
                )
                CardDivider()
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text("Version", fontWeight = FontWeight.Medium) },
                    supportingContent = { Text("1.0") }
                )
                CardDivider()
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text("Developed by", fontWeight = FontWeight.Medium) },
                    supportingContent = { Text("GL Narasimha") }
                )
            }
            Spacer(Modifier.height(12.dp))
        }
    }

    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            title = { Text("Theme") },
            text = {
                Column {
                    ThemeMode.entries.forEach { mode ->
                        ListItem(
                            modifier = Modifier.clickable {
                                onChange(settings.copy(theme = mode))
                                showThemeDialog = false
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            leadingContent = {
                                RadioButton(
                                    selected = settings.theme == mode,
                                    onClick = {
                                        onChange(settings.copy(theme = mode))
                                        showThemeDialog = false
                                    }
                                )
                            },
                            headlineContent = { Text(mode.label) }
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showThemeDialog = false }) { Text("Close") } }
        )
    }

    if (showAudioLangDialog) {
        AlertDialog(
            onDismissRequest = { showAudioLangDialog = false },
            title = { Text("Default video audio language") },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    AUDIO_LANGUAGE_OPTIONS.forEach { (code, label) ->
                        val selected = settings.preferredAudioLanguage.equals(code, ignoreCase = true)
                        ListItem(
                            modifier = Modifier.clickable {
                                onChange(settings.copy(preferredAudioLanguage = code))
                                showAudioLangDialog = false
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            leadingContent = {
                                RadioButton(
                                    selected = selected,
                                    onClick = {
                                        onChange(settings.copy(preferredAudioLanguage = code))
                                        showAudioLangDialog = false
                                    }
                                )
                            },
                            headlineContent = { Text(label) }
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAudioLangDialog = false }) { Text("Close") } }
        )
    }

    if (showMusicLangDialog) {
        AlertDialog(
            onDismissRequest = { showMusicLangDialog = false },
            title = { Text("Discover music languages") },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    MUSIC_LANGUAGES.forEach { lang ->
                        val on = lang in settings.musicLanguages
                        ListItem(
                            modifier = Modifier.clickable {
                                val next = if (on) settings.musicLanguages - lang else settings.musicLanguages + lang
                                onChange(settings.copy(musicLanguages = next))
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            leadingContent = {
                                Checkbox(
                                    checked = on,
                                    onCheckedChange = {
                                        val next = if (on) settings.musicLanguages - lang else settings.musicLanguages + lang
                                        onChange(settings.copy(musicLanguages = next))
                                    }
                                )
                            },
                            headlineContent = { Text(lang) }
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showMusicLangDialog = false }) { Text("Done") } }
        )
    }

    if (showSortDialog) {
        AlertDialog(
            onDismissRequest = { showSortDialog = false },
            title = { Text("Default sort order") },
            text = {
                Column {
                    SortOrder.entries.forEach { order ->
                        ListItem(
                            modifier = Modifier.clickable {
                                onChange(settings.copy(defaultSort = order))
                                showSortDialog = false
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            leadingContent = {
                                RadioButton(
                                    selected = settings.defaultSort == order,
                                    onClick = {
                                        onChange(settings.copy(defaultSort = order))
                                        showSortDialog = false
                                    }
                                )
                            },
                            headlineContent = { Text(order.label) }
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSortDialog = false }) { Text("Close") } }
        )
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
            Column(
                Modifier.align(Alignment.Center).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.AutoMirrored.Filled.QueueMusic,
                            null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("The queue is empty", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(items, key = { i, _ -> keys[i] }) { i, item ->
                    val current = i == currentIndex
                    val sub = if (item.duration > 0L) {
                        listOf(item.artist, formatTime(item.duration)).filter { it.isNotBlank() }.joinToString(" • ")
                    } else {
                        item.artist
                    }
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (current) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ListItem(
                            modifier = Modifier.clickable { onPlayAt(i) },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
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
            Column(
                Modifier.align(Alignment.Center).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.Download,
                            null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("No downloads yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(entries, key = { it.song.id }) { entry ->
                    val state = entry.state
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ListItem(
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            leadingContent = { ArtThumb(entry.song.artworkModel(), 48) },
                            headlineContent = { Text(entry.song.title, maxLines = 1, fontWeight = FontWeight.Medium) },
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
}
