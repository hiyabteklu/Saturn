package com.saturn.player.service

import com.saturn.player.data.RepeatMode
import com.saturn.player.data.Track
import kotlin.random.Random

/**
 * Pure Kotlin playback queue manager (no Android dependencies -> JVM unit testable).
 * Supports shuffle order preservation, repeat Off/All/One, live reorder/remove without
 * breaking the active track index, and gapless next-track lookup.
 */
class QueueManager(private val random: Random = Random.Default) {
    private val items = mutableListOf<Track>()
    private var playOrder = mutableListOf<Int>()
    private var orderCursor = -1

    var repeatMode: RepeatMode = RepeatMode.OFF
    var shuffleEnabled: Boolean = false
        private set

    val tracks: List<Track> get() = items.toList()
    val size: Int get() = items.size
    val isEmpty: Boolean get() = items.isEmpty()

    val currentIndex: Int
        get() = if (orderCursor in playOrder.indices) playOrder[orderCursor] else -1

    val currentTrack: Track?
        get() = items.getOrNull(currentIndex)

    fun setQueue(newTracks: List<Track>, startIndex: Int = 0) {
        items.clear()
        items.addAll(newTracks)
        if (items.isEmpty()) {
            playOrder.clear()
            orderCursor = -1
            return
        }
        val clamped = startIndex.coerceIn(0, items.lastIndex)
        rebuildOrder(keepOriginalIndex = clamped)
    }

    fun setShuffle(enabled: Boolean) {
        if (shuffleEnabled == enabled) return
        val cur = currentIndex
        shuffleEnabled = enabled
        if (items.isNotEmpty()) {
            rebuildOrder(keepOriginalIndex = cur.coerceAtLeast(0))
        }
    }

    fun jumpToOriginalIndex(index: Int): Track? {
        if (index !in items.indices) return null
        val cursor = playOrder.indexOf(index)
        if (cursor >= 0) {
            orderCursor = cursor
        }
        return currentTrack
    }

    /** Returns the track that should play next (for gapless preload), or null if at queue end. */
    fun peekNextTrack(): Track? {
        if (items.isEmpty()) return null
        if (repeatMode == RepeatMode.ONE) return currentTrack
        val nextCursor = orderCursor + 1
        return if (nextCursor in playOrder.indices) {
            items[playOrder[nextCursor]]
        } else if (repeatMode == RepeatMode.ALL) {
            items[playOrder[0]]
        } else {
            null
        }
    }

    /** Advances to the next track; honors repeat One/All. Returns null if queue ended. */
    fun moveToNext(userInitiated: Boolean = false): Track? {
        if (items.isEmpty()) return null
        if (!userInitiated && repeatMode == RepeatMode.ONE) return currentTrack

        val nextCursor = orderCursor + 1
        return when {
            nextCursor in playOrder.indices -> {
                orderCursor = nextCursor
                currentTrack
            }
            repeatMode == RepeatMode.ALL -> {
                orderCursor = 0
                currentTrack
            }
            else -> null
        }
    }

    /** Moves to previous track; wraps when RepeatMode.ALL is active. */
    fun moveToPrevious(): Track? {
        if (items.isEmpty()) return null
        val prevCursor = orderCursor - 1
        return when {
            prevCursor in playOrder.indices -> {
                orderCursor = prevCursor
                currentTrack
            }
            repeatMode == RepeatMode.ALL -> {
                orderCursor = playOrder.lastIndex
                currentTrack
            }
            else -> {
                orderCursor = 0
                currentTrack
            }
        }
    }

    fun append(track: Track) {
        val newIdx = items.size
        items.add(track)
        if (playOrder.isEmpty()) {
            playOrder.add(newIdx)
            orderCursor = 0
        } else if (shuffleEnabled) {
            val insertAt = (orderCursor + 1..playOrder.size).random(random)
            playOrder.add(insertAt, newIdx)
        } else {
            playOrder.add(newIdx)
        }
    }

    fun removeAt(originalIndex: Int): Boolean {
        if (originalIndex !in items.indices) return false
        val wasCurrent = (originalIndex == currentIndex)
        items.removeAt(originalIndex)

        val newOrder = mutableListOf<Int>()
        var newCursor = orderCursor
        for (i in playOrder.indices) {
            val v = playOrder[i]
            when {
                v == originalIndex -> if (i < orderCursor) newCursor--
                v > originalIndex -> newOrder.add(v - 1)
                else -> newOrder.add(v)
            }
        }
        playOrder = newOrder
        orderCursor = when {
            playOrder.isEmpty() -> -1
            wasCurrent -> newCursor.coerceIn(0, playOrder.lastIndex)
            else -> newCursor.coerceIn(0, playOrder.lastIndex)
        }
        return wasCurrent
    }

    fun move(fromIndex: Int, toIndex: Int) {
        if (fromIndex !in items.indices || toIndex !in items.indices || fromIndex == toIndex) return
        val curTrack = currentTrack
        val moved = items.removeAt(fromIndex)
        items.add(toIndex, moved)
        if (!shuffleEnabled) {
            val newCur = items.indexOfFirst { it === curTrack }.coerceAtLeast(0)
            playOrder = items.indices.toMutableList()
            orderCursor = newCur
        } else {
            // Re-index existing playOrder entries to follow moved item
            val mapped = playOrder.map { idx ->
                when {
                    idx == fromIndex -> toIndex
                    fromIndex < toIndex && idx in (fromIndex + 1)..toIndex -> idx - 1
                    toIndex < fromIndex && idx in toIndex until fromIndex -> idx + 1
                    else -> idx
                }
            }
            playOrder = mapped.toMutableList()
        }
    }

    private fun rebuildOrder(keepOriginalIndex: Int) {
        playOrder = if (shuffleEnabled) {
            val others = items.indices.filter { it != keepOriginalIndex }.shuffled(random)
            (listOf(keepOriginalIndex) + others).toMutableList()
        } else {
            items.indices.toMutableList()
        }
        orderCursor = playOrder.indexOf(keepOriginalIndex).coerceAtLeast(0)
    }
}
