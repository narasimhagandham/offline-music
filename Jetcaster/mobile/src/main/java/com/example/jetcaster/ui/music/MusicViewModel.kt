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

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.jetcaster.core.data.music.MusicRepository
import com.example.jetcaster.core.data.music.MusicTrack
import com.example.jetcaster.core.data.music.SourceResult
import com.example.jetcaster.core.data.music.YouTubeChannel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SearchMode { Songs, Channels }

data class MusicUiState(
    val query: String = "",
    val mode: SearchMode = SearchMode.Songs,
    val isLoading: Boolean = false,
    val results: List<SourceResult> = emptyList(),
    val channels: List<YouTubeChannel> = emptyList(),
    val selectedChannel: YouTubeChannel? = null,
    val channelUploads: List<MusicTrack> = emptyList(),
    val current: MusicTrack? = null,
    val isDownloading: Boolean = false,
    val message: String? = null,
)

@HiltViewModel
class MusicViewModel @Inject constructor(
    private val repository: MusicRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    private val initialQuery = savedStateHandle.get<String>("query").orEmpty()
    private val _state = MutableStateFlow(MusicUiState(query = initialQuery))
    val state: StateFlow<MusicUiState> = _state.asStateFlow()
    private var searchJob: Job? = null

    init {
        if (initialQuery.isNotBlank()) search()
    }

    fun onQueryChange(query: String) = _state.update { it.copy(query = query) }

    fun onModeChange(mode: SearchMode) = _state.update {
        it.copy(mode = mode, selectedChannel = null, channelUploads = emptyList())
    }

    fun search() {
        val query = _state.value.query.trim()
        if (query.isEmpty()) return
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _state.update { it.copy(isLoading = true, selectedChannel = null, channelUploads = emptyList()) }
            try {
                if (_state.value.mode == SearchMode.Songs) {
                    val results = repository.search(query)
                    _state.update { it.copy(results = results) }
                } else {
                    val channels = repository.searchChannels(query)
                    _state.update { it.copy(channels = channels) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "Search failed") }
            } finally {
                _state.update { it.copy(isLoading = false) }
            }
        }
    }

    fun openChannel(channel: YouTubeChannel) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _state.update { it.copy(isLoading = true, selectedChannel = channel, channelUploads = emptyList()) }
            try {
                val uploads = repository.channelUploads(channel.id)
                _state.update { it.copy(channelUploads = uploads) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "Could not load channel") }
            } finally {
                _state.update { it.copy(isLoading = false) }
            }
        }
    }

    fun closeChannel() = _state.update { it.copy(selectedChannel = null, channelUploads = emptyList()) }

    fun play(track: MusicTrack) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            val playable = try {
                repository.prepare(track)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Fall back to the embedded YouTube player when no direct stream is available.
                _state.update { it.copy(message = "Direct stream unavailable: ${e.message ?: "unknown error"}") }
                track
            }
            _state.update { it.copy(current = playable, isLoading = false) }
        }
    }

    fun stop() = _state.update { it.copy(current = null) }

    fun download(track: MusicTrack) {
        if (_state.value.isDownloading) return
        viewModelScope.launch {
            _state.update { it.copy(isDownloading = true) }
            val message = try {
                "Saved to Music/Jetcaster: ${repository.download(track)}"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.message ?: "Download failed"
            }
            _state.update { it.copy(isDownloading = false, message = message) }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }
}
