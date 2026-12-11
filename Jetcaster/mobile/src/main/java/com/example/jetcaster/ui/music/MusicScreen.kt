/*
 * Copyright 2024 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.example.jetcaster.ui.music

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.jetcaster.R
import com.example.jetcaster.core.data.music.MusicTrack
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicScreen(onBackPress: () -> Unit, modifier: Modifier = Modifier, viewModel: MusicViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.messageShown()
        }
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            state.current?.let { track ->
                MusicPlayerPanel(
                    track = track,
                    isDownloading = state.isDownloading,
                    onDownload = { viewModel.download(track) },
                    onClose = viewModel::stop,
                )
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = {
                    if (state.selectedChannel != null) viewModel.closeChannel() else onBackPress()
                }) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                }
                OutlinedTextField(
                    value = state.query,
                    onValueChange = viewModel::onQueryChange,
                    singleLine = true,
                    placeholder = {
                        Text(if (state.mode == SearchMode.Songs) "Search songs" else "Search YouTube channels")
                    },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { viewModel.search() }),
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.weight(1f),
                )
            }
            Row(Modifier.padding(horizontal = 16.dp)) {
                SearchMode.entries.forEach { mode ->
                    FilterChip(
                        selected = state.mode == mode,
                        onClick = { viewModel.onModeChange(mode) },
                        label = { Text(if (mode == SearchMode.Songs) "Songs" else "Channels") },
                        modifier = Modifier.padding(end = 8.dp),
                    )
                }
            }
            if (state.isLoading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))

            LazyColumn(contentPadding = PaddingValues(vertical = 8.dp), modifier = Modifier.fillMaxSize()) {
                when {
                    state.selectedChannel != null -> {
                        item {
                            Text(
                                state.selectedChannel!!.title,
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                        items(state.channelUploads, key = { it.id }) { TrackRow(it, showDate = true, onClick = viewModel::play) }
                    }

                    state.mode == SearchMode.Channels -> items(state.channels, key = { it.id }) { channel ->
                        ListItem(
                            headlineContent = { Text(channel.title) },
                            leadingContent = { Thumbnail(channel.thumbnailUrl, round = true) },
                            modifier = Modifier.clickable { viewModel.openChannel(channel) },
                        )
                    }

                    else -> state.results.forEach { result ->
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
                                    result.error!!,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            }
                        }
                        items(result.tracks, key = { "${result.source}-${it.id}" }) {
                            TrackRow(it, showDate = false, onClick = viewModel::play)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackRow(track: MusicTrack, showDate: Boolean, onClick: (MusicTrack) -> Unit) {
    ListItem(
        headlineContent = { Text(track.title, maxLines = 2) },
        supportingContent = {
            val date = if (showDate) track.published?.format(dateFormat) else null
            Text(listOfNotNull(track.artist.ifEmpty { null }, date).joinToString(" · "))
        },
        leadingContent = { Thumbnail(track.thumbnailUrl, round = false) },
        modifier = Modifier.clickable { onClick(track) },
    )
}

@Composable
private fun Thumbnail(url: String?, round: Boolean) {
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .size(56.dp)
            .clip(if (round) RoundedCornerShape(50) else RoundedCornerShape(8.dp)),
    )
}
