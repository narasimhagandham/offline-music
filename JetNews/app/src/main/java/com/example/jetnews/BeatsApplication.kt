package com.example.jetnews

import android.app.Application
import com.example.jetnews.ui.BeatsDownloadManager
import com.example.jetnews.ui.LyricsRepository
import com.example.jetnews.ui.MusicRepository
import com.example.jetnews.ui.MusicStore
import com.example.jetnews.ui.OnlineMusicRepository
import com.example.jetnews.ui.SettingsStore

class BeatsApplication : Application() {
    val settingsStore: SettingsStore by lazy { SettingsStore(this) }
    val musicStore: MusicStore by lazy { MusicStore(this) }
    val musicRepository: MusicRepository by lazy { MusicRepository(this) }
    val onlineRepository: OnlineMusicRepository by lazy { OnlineMusicRepository(this) }
    val lyricsRepository: LyricsRepository by lazy { LyricsRepository(this) }
    val downloadManager: BeatsDownloadManager by lazy { BeatsDownloadManager(onlineRepository, settingsStore) }
}
