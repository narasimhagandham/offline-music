package com.example.offlinemusic.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

sealed interface DownloadState {
    data class Running(val progress: Float) : DownloadState
    data class Completed(val message: String) : DownloadState
    data class Failed(val message: String) : DownloadState
}

data class DownloadEntry(val song: Song, val state: DownloadState)

/** App-scoped download manager that tracks persistent downloads, supports cancel/retry, and verifies local existence. */
class BeatsDownloadManager(
    private val onlineRepo: OnlineMusicRepository,
    private val settingsStore: SettingsStore,
    private val musicStore: MusicStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _states = MutableStateFlow<Map<Long, DownloadState>>(emptyMap())
    val states: StateFlow<Map<Long, DownloadState>> = _states.asStateFlow()

    private val _entries = MutableStateFlow<Map<Long, DownloadEntry>>(emptyMap())
    val entries: StateFlow<Map<Long, DownloadEntry>> = _entries.asStateFlow()

    private val jobs = ConcurrentHashMap<Long, Job>()
    private val cancelledIds = ConcurrentHashMap.newKeySet<Long>()

    init {
        scope.launch { verifyExistingDownloads() }
    }

    /** Removes stale completed records if the user deleted the file locally (e.g. via File Manager). */
    fun verifyExistingDownloads() {
        val records = musicStore.loadDownloadedRecords()
        if (records.isEmpty()) {
            _states.update { map -> map.filterValues { it is DownloadState.Running } }
            _entries.update { map -> map.filterValues { it.state !is DownloadState.Completed } }
            return
        }
        val validRecords = records.filterValues { onlineRepo.isRecordPresentOnDevice(it) }
        if (validRecords.size != records.size) {
            records.filterKeys { it !in validRecords }.values.forEach { removed ->
                onlineRepo.cleanupDownloadArt(removed.mediaId)
            }
            musicStore.saveDownloadedRecords(validRecords)
        }
        val missingMetadata = validRecords.keys.any { id -> _entries.value[id]?.song == null }
        val catalogById = if (missingMetadata) {
            (musicStore.loadOnlineCatalog() + musicStore.loadOnlineFavorites() +
                musicStore.loadOnlineFavorites("online_history")).associateBy { it.id }
        } else {
            emptyMap()
        }
        _states.update { current ->
            val running = current.filterValues { it is DownloadState.Running }
            val completed = validRecords.mapValues { (_, rec) ->
                DownloadState.Completed("Saved to Music/${rec.fileName}")
            }
            completed + running
        }
        _entries.update { current ->
            val nonCompleted = current.filterValues { it.state !is DownloadState.Completed }
            val completedEntries = validRecords.mapNotNull { (songId, rec) ->
                val song = current[songId]?.song ?: catalogById[songId] ?: Song(
                    id = songId,
                    title = rec.fileName.substringBeforeLast('.'),
                    artist = "Downloaded",
                    album = "Music",
                    duration = 0L,
                    uri = android.net.Uri.EMPTY,
                    artUri = android.net.Uri.EMPTY
                )
                songId to DownloadEntry(song, DownloadState.Completed("Saved to Music/${rec.fileName}"))
            }.toMap()
            completedEntries + nonCompleted
        }
    }

    fun isDownloaded(songId: Long): Boolean = _states.value[songId] is DownloadState.Completed

    fun cancel(songId: Long) {
        cancelledIds.add(songId)
        jobs.remove(songId)?.cancel()
        _states.update { it - songId }
        _entries.update { it - songId }
    }

    fun clearFinished() {
        _entries.update { map -> map.filterValues { it.state is DownloadState.Running } }
    }

    fun enqueue(song: Song, onFinished: (DownloadOutcome) -> Unit) {
        if (_states.value[song.id] is DownloadState.Running) return
        cancelledIds.remove(song.id)
        val running = DownloadState.Running(0f)
        _states.update { it + (song.id to running) }
        _entries.update { it + (song.id to DownloadEntry(song, running)) }

        val job = scope.launch {
            val s = settingsStore.load()
            val outcome = runCatching {
                onlineRepo.downloadWithProgress(
                    song = song,
                    quality = s.audioQuality,
                    preferredLang = s.preferredAudioLanguage,
                    isCancelled = { song.id in cancelledIds }
                ) { p ->
                    val r = DownloadState.Running(p)
                    _states.update { it + (song.id to r) }
                    _entries.update { it + (song.id to DownloadEntry(song, r)) }
                }
            }.getOrElse { DownloadOutcome.Failed(it.message ?: "Download failed") }

            jobs.remove(song.id)
            if (song.id in cancelledIds) {
                cancelledIds.remove(song.id)
                _states.update { it - song.id }
                _entries.update { it - song.id }
                return@launch
            }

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
            _entries.update { it + (song.id to DownloadEntry(song, finalState)) }
            onFinished(outcome)
        }
        jobs[song.id] = job
    }
}
