package com.saturn.player.service

import android.net.Uri
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.saturn.player.data.RepeatMode
import com.saturn.player.data.Track

/**
 * Media3 SimpleBasePlayer facade bridging Android system media controls, lock-screen,
 * Bluetooth AVRCP, and Android Auto to Saturn's native C++ audio engine.
 */
@OptIn(UnstableApi::class)
class SaturnPlayer(
    looper: Looper,
    private val delegate: Delegate
) : SimpleBasePlayer(looper) {

    interface Delegate {
        fun isPlaying(): Boolean
        fun isEnded(): Boolean
        fun currentQueue(): List<Track>
        fun currentIndex(): Int
        fun currentPositionMs(): Long
        fun currentDurationMs(): Long
        fun repeatMode(): RepeatMode
        fun shuffleEnabled(): Boolean
        fun playbackSpeed(): Float

        fun onSetPlayWhenReady(playWhenReady: Boolean)
        fun onSeek(positionMs: Long)
        fun onSeekToItem(index: Int, positionMs: Long)
        fun onSkipNext()
        fun onSkipPrevious()
        fun onSetRepeatMode(mode: RepeatMode)
        fun onSetShuffle(enabled: Boolean)
        fun onSetPlaybackSpeed(speed: Float)
        fun onStop()
    }

    fun notifyStateChanged() {
        invalidateState()
    }

    override fun getState(): State {
        val queue = delegate.currentQueue()
        val currentIdx = delegate.currentIndex().coerceAtLeast(0)
        val playing = delegate.isPlaying()
        val hasQueue = queue.isNotEmpty()
        val durMs = delegate.currentDurationMs().coerceAtLeast(0L)
        val posMs = delegate.currentPositionMs().coerceAtLeast(0L)
        val repeat = when (delegate.repeatMode()) {
            RepeatMode.OFF -> Player.REPEAT_MODE_OFF
            RepeatMode.ALL -> Player.REPEAT_MODE_ALL
            RepeatMode.ONE -> Player.REPEAT_MODE_ONE
        }

        val items = queue.mapIndexed { idx, track ->
            val metadata = MediaMetadata.Builder()
                .setTitle(track.title)
                .setArtist(track.displayArtist)
                .setAlbumTitle(track.displayAlbum)
                .setArtworkUri(track.artUri?.let { Uri.parse(it) })
                .build()
            val mediaItem = MediaItem.Builder()
                .setMediaId(track.uri)
                .setUri(Uri.parse(track.uri))
                .setMediaMetadata(metadata)
                .build()
            val itemDurationUs = if (idx == currentIdx && durMs > 0L) {
                durMs * 1_000L
            } else if (track.durationMs > 0L) {
                track.durationMs * 1_000L
            } else {
                C.TIME_UNSET
            }
            MediaItemData.Builder(track.uri)
                .setMediaItem(mediaItem)
                .setMediaMetadata(metadata)
                .setDurationUs(itemDurationUs)
                .setIsSeekable(true)
                .build()
        }

        val commands = Player.Commands.Builder()
            .add(Player.COMMAND_PLAY_PAUSE)
            .add(Player.COMMAND_STOP)
            .add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
            .add(Player.COMMAND_SEEK_TO_DEFAULT_POSITION)
            .add(Player.COMMAND_SEEK_TO_NEXT)
            .add(Player.COMMAND_SEEK_TO_PREVIOUS)
            .add(Player.COMMAND_SEEK_TO_MEDIA_ITEM)
            .add(Player.COMMAND_SET_REPEAT_MODE)
            .add(Player.COMMAND_SET_SHUFFLE_MODE)
            .add(Player.COMMAND_SET_SPEED_AND_PITCH)
            .add(Player.COMMAND_GET_CURRENT_MEDIA_ITEM)
            .add(Player.COMMAND_GET_TIMELINE)
            .add(Player.COMMAND_GET_METADATA)
            .build()

        val playbackState = when {
            !hasQueue -> Player.STATE_IDLE
            delegate.isEnded() -> Player.STATE_ENDED
            else -> Player.STATE_READY
        }

        return State.Builder()
            .setAvailableCommands(commands)
            .setPlayWhenReady(playing, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackState(playbackState)
            .setRepeatMode(repeat)
            .setShuffleModeEnabled(delegate.shuffleEnabled())
            .setPlaybackParameters(PlaybackParameters(delegate.playbackSpeed().coerceIn(0.5f, 2.0f)))
            .setPlaylist(items)
            .setCurrentMediaItemIndex(if (hasQueue) currentIdx.coerceIn(0, items.lastIndex) else C.INDEX_UNSET)
            .setContentPositionMs { posMs }
            .build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        delegate.onSetPlayWhenReady(playWhenReady)
        invalidateState()
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        delegate.onStop()
        invalidateState()
        return Futures.immediateVoidFuture()
    }

    override fun handleSetRepeatMode(repeatMode: Int): ListenableFuture<*> {
        val mapped = when (repeatMode) {
            Player.REPEAT_MODE_ALL -> RepeatMode.ALL
            Player.REPEAT_MODE_ONE -> RepeatMode.ONE
            else -> RepeatMode.OFF
        }
        delegate.onSetRepeatMode(mapped)
        invalidateState()
        return Futures.immediateVoidFuture()
    }

    override fun handleSetShuffleModeEnabled(shuffleModeEnabled: Boolean): ListenableFuture<*> {
        delegate.onSetShuffle(shuffleModeEnabled)
        invalidateState()
        return Futures.immediateVoidFuture()
    }

    override fun handleSetPlaybackParameters(playbackParameters: PlaybackParameters): ListenableFuture<*> {
        delegate.onSetPlaybackSpeed(playbackParameters.speed.coerceIn(0.5f, 2.0f))
        invalidateState()
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(
        mediaItemIndex: Int,
        positionMs: Long,
        seekCommand: Int
    ): ListenableFuture<*> {
        when (seekCommand) {
            Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> delegate.onSkipNext()
            Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> delegate.onSkipPrevious()
            Player.COMMAND_SEEK_TO_MEDIA_ITEM -> delegate.onSeekToItem(mediaItemIndex, positionMs.coerceAtLeast(0L))
            else -> {
                if (mediaItemIndex != delegate.currentIndex() && mediaItemIndex >= 0) {
                    delegate.onSeekToItem(mediaItemIndex, positionMs.coerceAtLeast(0L))
                } else {
                    delegate.onSeek(positionMs.coerceAtLeast(0L))
                }
            }
        }
        invalidateState()
        return Futures.immediateVoidFuture()
    }
}
