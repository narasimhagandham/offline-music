package com.example.offlinemusic

import com.example.offlinemusic.ui.AppSettings
import com.example.offlinemusic.ui.AudioQuality
import com.example.offlinemusic.ui.FollowedChannel
import com.example.offlinemusic.ui.FxSettings
import com.example.offlinemusic.ui.Playlist
import com.example.offlinemusic.ui.SortOrder
import com.example.offlinemusic.ui.ThemeMode
import com.example.offlinemusic.ui.exportSettingsJson
import com.example.offlinemusic.ui.importSettingsJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsBackupTest {
    @Test
    fun exportAndImport_roundTripsSettingsFxFavoritesAndPlaylists() {
        val settings = AppSettings(
            theme = ThemeMode.AMOLED,
            dynamicColor = false,
            minDurationSec = 45,
            hiddenFolders = setOf("/storage/emulated/0/Ringtones", "/storage/emulated/0/Recordings"),
            defaultSort = SortOrder.RECENT,
            resumeOnLaunch = false,
            skipSilence = true,
            autoBackup = false,
            seekAndSpeedAllSongs = true,
            audioLangFollowingOnly = false,
            lowPower = true,
            offlineSongs = false,
            audioQuality = AudioQuality.HIGH,
            preferredAudioLanguage = "te",
            musicLanguages = setOf("Telugu", "English"),
            enabledSearchSources = setOf("YouTubeMusic", "JioSaavn"),
            followedChannels = listOf(
                FollowedChannel(
                    url = "https://www.youtube.com/@SonyMusicIndia",
                    name = "Sony Music India",
                    thumbnail = "https://example.com/thumb.jpg"
                )
            )
        )
        val fx = FxSettings(
            enabled = true,
            bands = listOf(300, -100, 0, 200, 400),
            bass = 650,
            virtualizer = 400,
            loudnessGainMb = 300,
            preset = "Custom"
        )
        val favoriteIds = setOf(101L, 202L, -55L)
        val playlists = listOf(
            Playlist(id = "p1", name = "Road Trip", songIds = listOf(101L, 303L)),
            Playlist(id = "p2", name = "Focus", songIds = listOf(202L))
        )

        val json = exportSettingsJson(
            settings = settings,
            fx = fx,
            favoriteIds = favoriteIds,
            playlists = playlists
        )
        val imported = importSettingsJson(json)

        assertNotNull(imported)
        val backup = imported!!
        assertEquals(settings, backup.settings)
        assertEquals(fx, backup.fx)
        assertEquals(favoriteIds, backup.favoriteIds)
        assertEquals(playlists, backup.playlists)
    }

    @Test
    fun importSettingsJson_returnsNullForInvalidInput() {
        assertNull(importSettingsJson(""))
        assertNull(importSettingsJson("{not valid json"))
    }
}
