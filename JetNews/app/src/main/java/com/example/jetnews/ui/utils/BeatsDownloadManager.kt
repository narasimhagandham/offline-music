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

/** App-scoped download manager that tracks persistent downloads and verifies local existence. */
class BeatsDownloadManager(
    private val onlineRepo: OnlineMusicRepository,
    private val settingsStore: SettingsStore,
    private val musicStore: MusicStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _states = MutableStateFlow<Map<Long, DownloadState>>(emptyMap())
    val states: StateFlow<Map<Long, DownloadState>> = _states.asStateFlow()

    init {
        scope.launch { verifyExistingDownloads() }
    }

    /** Removes stale completed records if the user deleted the file locally (e.g. via File Manager). */
    fun verifyExistingDownloads() {
        val records = musicStore.loadDownloadedRecords()
        if (records.isEmpty()) {
            _states.update { map -> map.filterValues { it is DownloadState.Running } }
            return
        }
        val validRecords = records.filterValues { onlineRepo.isRecordPresentOnDevice(it) }
        if (validRecords.size != records.size) {
            records.filterKeys { it !in validRecords }.values.forEach { removed ->
                onlineRepo.cleanupDownloadArt(removed.mediaId)
            }
            musicStore.saveDownloadedRecords(validRecords)
        }
        _states.update { current ->
            val running = current.filterValues { it is DownloadState.Running }
            val completed = validRecords.mapValues { (_, rec) ->
                DownloadState.Completed("Saved to Music/${rec.fileName}")
            }
            completed + running
        }
    }

    fun isDownloaded(songId: Long): Boolean = _states.value[songId] is DownloadState.Completed

    fun enqueue(song: Song, onFinished: (DownloadOutcome) -> Unit) {
        if (_states.value[song.id] is DownloadState.Running) return
        _states.update { it + (song.id to DownloadState.Running(0f)) }
        scope.launch {
            val s = settingsStore.load()
            val outcome = runCatching {
                onlineRepo.downloadWithProgress(song, s.audioQuality, s.preferredAudioLanguage) { p ->
                    _states.update { it + (song.id to DownloadState.Running(p)) }
                }
            }.getOrElse { DownloadOutcome.Failed(it.message ?: "Download failed") }

            val finalState = when (outcome) {
                is DownloadOutcome.Saved -> {
                    val updated = musicStore.loadDownloadedRecords() + (song.id to outcome.record)
                    musicStore.saveDownloadedRecords(updated)
                    DownloadState.Completed(outcome.message)
                }
                is DownloadOutcome.AlreadyExists -> {
                    val updated = musicStore.loadDownloadedRecords() + (song.id to outcome.record)
                    musicStore.saveDownloadedRecords(updated)
                    DownloadState.Completed(outcome.message)
                }
                is DownloadOutcome.Failed -> DownloadState.Failed(outcome.reason)
            }
            _states.update { it + (song.id to finalState) }
            onFinished(outcome)
        }
    }
}
