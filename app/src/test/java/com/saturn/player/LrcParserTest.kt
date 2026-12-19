package com.saturn.player

import com.saturn.player.data.LrcParser
import org.junit.Assert.assertEquals
import org.junit.Test

class LrcParserTest {
    @Test
    fun parsesTimestampsMultiTagsAndOffset() {
        val raw = """
            [offset:500]
            [00:01.00]First line
            [00:05.50][00:12.25]Chorus
            [01:02.125]Final
        """.trimIndent()
        val lines = LrcParser.parse(raw)
        assertEquals(4, lines.size)
        assertEquals(1500L, lines[0].timeMs)
        assertEquals("First line", lines[0].text)
        assertEquals(6000L, lines[1].timeMs)
        assertEquals("Chorus", lines[1].text)
        assertEquals(12750L, lines[2].timeMs)
        assertEquals(62625L, lines[3].timeMs)
    }

    @Test
    fun activeLineBinarySearchMatchesPosition() {
        val lines = LrcParser.parse("[00:10.00]A\n[00:20.00]B\n[00:30.00]C")
        assertEquals(-1, LrcParser.activeLineIndex(lines, 9999L))
        assertEquals(0, LrcParser.activeLineIndex(lines, 10000L))
        assertEquals(1, LrcParser.activeLineIndex(lines, 25000L))
        assertEquals(2, LrcParser.activeLineIndex(lines, 99000L))
    }
}
