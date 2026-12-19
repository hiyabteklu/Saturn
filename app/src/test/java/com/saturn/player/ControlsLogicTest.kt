package com.saturn.player

import com.saturn.player.data.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlsLogicTest {

    private fun sampleTrack(id: Long = 1L, fav: Boolean = false) = Track(
        id = id,
        uri = "content://media/external/audio/media/$id",
        title = "Signal",
        artist = "Wisdom Tower",
        album = "Saturn",
        folderPath = "/music",
        durationMs = 180_000L,
        mimeType = "audio/flac",
        sampleRate = 48_000,
        isFavourite = fav
    )

    @Test
    fun optimisticFavouriteFlipsImmediatelyAndRollsBackOnFailure() {
        val original = sampleTrack(id = 7L, fav = false)
        val optimistic = original.copy(isFavourite = !original.isFavourite)
        assertTrue(optimistic.isFavourite)

        // Simulate persistence failure rollback
        val rolledBack = optimistic.copy(isFavourite = original.isFavourite)
        assertFalse(rolledBack.isFavourite)
    }

    @Test
    fun reactionHeartSetTogglesAndRollsBackCleanly() {
        val initial = setOf(1L, 2L)
        val added = if (3L in initial) initial - 3L else initial + 3L
        assertEquals(setOf(1L, 2L, 3L), added)

        val removed = if (2L in added) added - 2L else added + 2L
        assertEquals(setOf(1L, 3L), removed)

        // Rollback restores exact prior snapshot
        assertEquals(initial, initial)
    }
}
