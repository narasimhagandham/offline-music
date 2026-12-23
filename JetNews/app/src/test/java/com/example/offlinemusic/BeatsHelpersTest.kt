package com.example.offlinemusic

import com.example.offlinemusic.ui.AudioQuality
import com.example.offlinemusic.ui.OnlineSource
import com.example.offlinemusic.ui.QueueItem
import com.example.offlinemusic.ui.applySaavnQuality
import com.example.offlinemusic.ui.audioLanguageLabel
import com.example.offlinemusic.ui.buildStableQueueKeys
import com.example.offlinemusic.ui.formatFrequencyHz
import com.example.offlinemusic.ui.formatTime
import com.example.offlinemusic.ui.normalizeTrackDedupKey
import com.example.offlinemusic.ui.onlineSongId
import com.example.offlinemusic.ui.unescapeHtml
import com.example.offlinemusic.ui.upgradeThumbUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BeatsHelpersTest {
    @Test
    fun formatTime_formatsMinutesAndSeconds() {
        assertEquals("0:00", formatTime(0L))
        assertEquals("0:09", formatTime(9_000L))
        assertEquals("3:45", formatTime(225_000L))
    }

    @Test
    fun formatFrequencyHz_formatsHzAndDecimalKhz() {
        assertEquals("60 Hz", formatFrequencyHz(60))
        assertEquals("1 kHz", formatFrequencyHz(1000))
        assertEquals("1.5 kHz", formatFrequencyHz(1500))
    }

    @Test
    fun onlineSongId_isNegativeAndDeterministic() {
        val a1 = onlineSongId(OnlineSource.YouTube, "abc")
        val a2 = onlineSongId(OnlineSource.YouTube, "abc")
        val b = onlineSongId(OnlineSource.YouTubeMusic, "abc")
        assertTrue(a1 < 0L)
        assertEquals(a1, a2)
        assertNotEquals(a1, b)
    }

    @Test
    fun applySaavnQuality_updatesBitrateSuffix() {
        val url = "https://aac.saavncdn.com/123/abc_96.mp4"
        assertEquals("https://aac.saavncdn.com/123/abc_160.mp4", applySaavnQuality(url, AudioQuality.MEDIUM))
        assertEquals("https://aac.saavncdn.com/123/abc_320.mp4", applySaavnQuality(url, AudioQuality.HIGH))
    }

    @Test
    fun upgradeThumbUrl_upscalesGoogleUserContentUrls() {
        val small = "https://lh3.googleusercontent.com/abc=w60-h60-l90-rj"
        assertEquals("https://lh3.googleusercontent.com/abc=w544-h544-l90-rj", upgradeThumbUrl(small))
    }

    @Test
    fun unescapeHtml_decodesEntities() {
        assertEquals("Tom & Jerry's \"Show\"", unescapeHtml("Tom &amp; Jerry&#039;s &quot;Show&quot;"))
    }

    @Test
    fun audioLanguageLabel_resolvesKnownAndFallbackCodes() {
        assertEquals("English", audioLanguageLabel("en"))
        assertEquals("Hindi", audioLanguageLabel("hi"))
        assertEquals("Original", audioLanguageLabel("original"))
    }

    @Test
    fun buildStableQueueKeys_handlesDuplicateItems() {
        val items = listOf(
            QueueItem("10", "A", "Artist", null),
            QueueItem("20", "B", "Artist", null),
            QueueItem("10", "A", "Artist", null)
        )
        assertEquals(listOf("10#1", "20#1", "10#2"), buildStableQueueKeys(items))
    }

    @Test
    fun normalizeTrackDedupKey_stripsSuffixesAndPunctuation() {
        assertEquals(
            normalizeTrackDedupKey("Shape of You (Official Video)"),
            normalizeTrackDedupKey("Shape of You [Lyrics]")
        )
        assertEquals(
            normalizeTrackDedupKey("Kesariya (From \"Brahmastra\")"),
            normalizeTrackDedupKey("Kesariya")
        )
    }
}
