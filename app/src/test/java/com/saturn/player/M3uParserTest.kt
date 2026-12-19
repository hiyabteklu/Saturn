package com.saturn.player

import com.saturn.player.data.M3uParser
import com.saturn.player.data.Track
import org.junit.Assert.assertEquals
import org.junit.Test

class M3uParserTest {
    @Test
    fun parseAndExportRoundTrip() {
        val tracks = listOf(
            Track(1L, "content://audio/1", "Starlight", "Muse", "BHAR", durationMs = 240_000L),
            Track(2L, "content://audio/2", "Midnight", "", "Single", durationMs = 185_000L)
        )
        val exported = M3uParser.export(tracks)
        val parsed = M3uParser.parse(exported)
        assertEquals(2, parsed.size)
        assertEquals("content://audio/1", parsed[0].uri)
        assertEquals("Muse - Starlight", parsed[0].title)
        assertEquals(240, parsed[0].durationSec)
        assertEquals("Midnight", parsed[1].title)
    }

    @Test
    fun ignoresCommentsAndBlankLines() {
        val raw = """
            #EXTM3U
            
            # random comment
            #EXTINF:123,Artist - Song
            /storage/emulated/0/Music/song.flac
        """.trimIndent()
        val parsed = M3uParser.parse(raw)
        assertEquals(1, parsed.size)
        assertEquals("/storage/emulated/0/Music/song.flac", parsed[0].uri)
        assertEquals("Artist - Song", parsed[0].title)
        assertEquals(123, parsed[0].durationSec)
    }
}
