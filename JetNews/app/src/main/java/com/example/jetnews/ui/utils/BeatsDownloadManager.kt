package com.example.jetnews.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface DownloadState {
    data class Running(val progress: Float) : DownloadState
    data class Completed(val message: String) : DownloadState
    data class Failed(val message: String) : DownloadState
}

/** App-scoped download manager so downloads continue if the user leaves Search or rotates the screen. */
class BeatsDownloadManager(
    private val onlineRepo: OnlineMusicRepository,
    private val settingsStore: SettingsStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _states = MutableStateFlow<Map<Long, DownloadState>>(emptyMap())
    val states: StateFlow<Map<Long, DownloadState>> = _states.asStateFlow()

    fun enqueue(song: Song, onFinished: (DownloadOutcome) -> Unit) {
        if (_states.value[song.id] is DownloadState.Running) return
        _states.update { it + (song.id to DownloadState.Running(0f)) }
        scope.launch {
            val quality = settingsStore.load().saavnQuality
            val outcome = runCatching {
                onlineRepo.downloadWithProgress(song, quality) { p ->
                    _states.update { it + (song.id to DownloadState.Running(p)) }
                }
            }.getOrElse { DownloadOutcome.Failed(it.message ?: "Download failed") }

            val finalState = when (outcome) {
                is DownloadOutcome.Saved -> DownloadState.Completed(outcome.message)
                is DownloadOutcome.AlreadyExists -> DownloadState.Completed(outcome.message)
                is DownloadOutcome.Failed -> DownloadState.Failed(outcome.reason)
            }
            _states.update { it + (song.id to finalState) }
            onFinished(outcome)
        }
    }
}
