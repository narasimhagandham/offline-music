package com.example.offlinemusic

import com.example.offlinemusic.ui.LrcParser
import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsParserTest {
    @Test
    fun parse_handlesStandardAndMultiTimestampsAndSorts() {
        val raw = """
            [ti:Test]
            [00:15.50]Second line
            [00:05.00][01:00.250]Chorus line
            [00:10]First line
        """.trimIndent()

        val parsed = LrcParser.parse(raw)
        assertEquals(4, parsed.size)
        assertEquals(5_000L, parsed[0].timeMs)
        assertEquals("Chorus line", parsed[0].text)
        assertEquals(10_000L, parsed[1].timeMs)
        assertEquals("First line", parsed[1].text)
        assertEquals(15_500L, parsed[2].timeMs)
        assertEquals("Second line", parsed[2].text)
        assertEquals(60_250L, parsed[3].timeMs)
        assertEquals("Chorus line", parsed[3].text)
    }

    @Test
    fun activeLineIndex_returnsLatestMatchingLine() {
        val lines = LrcParser.parse(
            """
            [00:05.00]Line A
            [00:12.00]Line B
            [00:20.00]Line C
            """.trimIndent()
        )
        assertEquals(-1, LrcParser.activeLineIndex(lines, 1_000L))
        assertEquals(0, LrcParser.activeLineIndex(lines, 5_000L))
        assertEquals(1, LrcParser.activeLineIndex(lines, 15_000L))
        assertEquals(2, LrcParser.activeLineIndex(lines, 25_000L))
    }

    @Test
    fun cleanTrackQuery_stripsYoutubeSuffixes() {
        assertEquals(
            "Shape of You",
            LrcParser.cleanTrackQuery("Shape of You (Official Music Video) | Ed Sheeran")
        )
        assertEquals(
            "Blinding Lights",
            LrcParser.cleanTrackQuery("Blinding Lights [Official Audio]")
        )
    }
}
