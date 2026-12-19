package com.saturn.player

import com.saturn.player.data.RepeatMode
import com.saturn.player.data.Track
import com.saturn.player.service.QueueManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class QueueManagerTest {
    private fun sampleTracks(count: Int): List<Track> = (1..count).map {
        Track(
            id = it.toLong(),
            uri = "content://saturn/$it",
            title = "Track $it",
            artist = "Artist $it",
            album = "Album"
        )
    }

    @Test
    fun linearNextPrevAndRepeatAll() {
        val q = QueueManager(Random(42))
        q.setQueue(sampleTracks(3), startIndex = 0)
        assertEquals(1L, q.currentTrack?.id)
        assertEquals(2L, q.peekNextTrack()?.id)
        assertEquals(2L, q.moveToNext()?.id)
        assertEquals(3L, q.moveToNext()?.id)
        assertNull(q.peekNextTrack())
        assertNull(q.moveToNext())

        q.repeatMode = RepeatMode.ALL
        assertEquals(1L, q.peekNextTrack()?.id)
        assertEquals(1L, q.moveToNext()?.id)
        assertEquals(3L, q.moveToPrevious()?.id)
    }

    @Test
    fun repeatOneLoopsAutomaticallyButSkipsOnUserNext() {
        val q = QueueManager(Random(7))
        q.setQueue(sampleTracks(3), startIndex = 1)
        q.repeatMode = RepeatMode.ONE
        assertEquals(2L, q.moveToNext(userInitiated = false)?.id)
        assertEquals(3L, q.moveToNext(userInitiated = true)?.id)
    }

    @Test
    fun shufflePreservesCurrentTrackAndRemoveAdjustsCursor() {
        val q = QueueManager(Random(99))
        q.setQueue(sampleTracks(6), startIndex = 2)
        assertEquals(3L, q.currentTrack?.id)
        q.setShuffle(true)
        assertEquals(3L, q.currentTrack?.id)
        val wasCurrent = q.removeAt(0)
        assertFalse(wasCurrent)
        assertEquals(3L, q.currentTrack?.id)
        assertEquals(5, q.size)
    }

    @Test
    fun moveAndAppendKeepQueueConsistent() {
        val q = QueueManager(Random(1))
        val tracks = sampleTracks(4)
        q.setQueue(tracks, startIndex = 1)
        q.move(fromIndex = 3, toIndex = 0)
        assertEquals(4L, q.tracks[0].id)
        assertEquals(2L, q.currentTrack?.id)
        q.append(Track(id = 99L, uri = "content://saturn/99", title = "Bonus", artist = "A", album = "B"))
        assertEquals(5, q.size)
        assertNotNull(q.peekNextTrack())
    }
}
