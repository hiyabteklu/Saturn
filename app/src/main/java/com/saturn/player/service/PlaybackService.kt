package com.saturn.player.service

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.saturn.player.MainActivity
import com.saturn.player.NativeEngine
import com.saturn.player.NativeEngine.ParamId
import com.saturn.player.R
import com.saturn.player.data.AppSettings
import com.saturn.player.data.AudioOutputType
import com.saturn.player.data.EqSlotState
import com.saturn.player.data.LrcParser
import com.saturn.player.data.LyricLine
import com.saturn.player.data.MediaStoreScanner
import com.saturn.player.data.OutputClass
import com.saturn.player.data.RepeatMode
import com.saturn.player.data.ResumeState
import com.saturn.player.data.SaturnDatabase
import com.saturn.player.data.Track
import com.saturn.player.prefs.EngineStateStore
import com.saturn.player.prefs.PresetStore
import com.saturn.player.prefs.SoundPreset
import com.saturn.player.widget.SaturnWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Foreground MediaSessionService owning the single NativeEngine instance, QueueManager,
 * MediaStoreScanner, PresetStore, SaturnDatabase, audio focus with ducking, Bluetooth/noisy
 * handling, output-route preset switching, sleep timer fade-out, gapless preloading, and lyrics.
 *
 * Sound state (every DSP param, master gain, EQ slots) is restored at start-up from
 * [EngineStateStore] / [PresetStore] and saved again (debounced) after every change.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    inner class LocalBinder : Binder() {
        val service: PlaybackService get() = this@PlaybackService
    }

    private val binder = LocalBinder()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    lateinit var database: SaturnDatabase
        private set
    lateinit var presetStore: PresetStore
        private set
    lateinit var scanner: MediaStoreScanner
        private set
    private lateinit var engineState: EngineStateStore

    val queue = QueueManager()

    private lateinit var audioManager: AudioManager
    private var focusRequest: AudioFocusRequest? = null
    private var hasFocus = false
    private var resumeOnFocusGain = false
    private var ducked = false
    private var userGain = EngineStateStore.HEAVY_GAIN

    private var mediaSession: MediaSession? = null
    private lateinit var saturnPlayer: SaturnPlayer

    private var lastTrackTransitions = 0
    private var preloadedForUri: String? = null
    private var currentSettings = AppSettings()
    private var activePresetMap: Map<AudioOutputType, String> = emptyMap()
    private var userPresets: List<SoundPreset> = emptyList()
    private var activeEqBands = FloatArray(10) { 0f }

    private var sleepEndEpochMs = 0L
    private var sleepFading = false
    private var abStartSec = -1.0
    private var abEndSec = -1.0
    private var lastResumeSaveMs = 0L
    private var currentPlayingUri: String? = null
    private var currentPlayingTrackId: Long? = null
    private var playingSinceMs = 0L
    private var playCountedForCurrent = false
    private var lastWidgetPushMs = 0L
    private var engineReady = false
    private var consecutiveLoadFailures = 0

    // True once saved sound state has been pushed into the engine; saving is blocked before that
    // so a half-initialised engine can never overwrite the user's saved tuning.
    private var stateRestored = false
    private var userEditedEq = false
    private var lastAudioSessionId = 0
    private val saveEngineStateRunnable = Runnable { persistEngineStateNow() }

    private val _currentTrack = MutableStateFlow<Track?>(null)
    val currentTrack: StateFlow<Track?> = _currentTrack.asStateFlow()

    private val _queueSnapshot = MutableStateFlow<List<Track>>(emptyList())
    val queueSnapshot: StateFlow<List<Track>> = _queueSnapshot.asStateFlow()

    private val _queueIndex = MutableStateFlow(-1)
    val queueIndex: StateFlow<Int> = _queueIndex.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _repeatMode = MutableStateFlow(RepeatMode.OFF)
    val repeatMode: StateFlow<RepeatMode> = _repeatMode.asStateFlow()

    private val _shuffleEnabled = MutableStateFlow(false)
    val shuffleEnabled: StateFlow<Boolean> = _shuffleEnabled.asStateFlow()

    private val _activeOutput = MutableStateFlow(AudioOutputType.SPEAKER)
    val activeOutput: StateFlow<AudioOutputType> = _activeOutput.asStateFlow()

    private val _activeOutputClass = MutableStateFlow(OutputClass.PHONE_SPEAKER)
    val activeOutputClass: StateFlow<OutputClass> = _activeOutputClass.asStateFlow()

    private var outputClassOverride: Int = -1
    private var eqSlotsList: MutableList<EqSlotState> = PresetStore.defaultEqSlots().toMutableList()

    private val _eqSlots = MutableStateFlow(PresetStore.defaultEqSlots())
    val eqSlots: StateFlow<List<EqSlotState>> = _eqSlots.asStateFlow()

    private val _activeEqSlot = MutableStateFlow(0)
    val activeEqSlot: StateFlow<Int> = _activeEqSlot.asStateFlow()

    private val _lyrics = MutableStateFlow<List<LyricLine>>(emptyList())
    val lyrics: StateFlow<List<LyricLine>> = _lyrics.asStateFlow()

    private val _sleepRemainingSec = MutableStateFlow(0)
    val sleepRemainingSec: StateFlow<Int> = _sleepRemainingSec.asStateFlow()

    private val _abLoopState = MutableStateFlow(Pair(-1.0, -1.0))
    val abLoopState: StateFlow<Pair<Double, Double>> = _abLoopState.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private val _graphicEqBands = MutableStateFlow(List(10) { 0f })
    val graphicEqBands: StateFlow<List<Float>> = _graphicEqBands.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _outputGain = MutableStateFlow(EngineStateStore.HEAVY_GAIN)
    val outputGain: StateFlow<Float> = _outputGain.asStateFlow()

    private val _convolverIrLoaded = MutableStateFlow(false)
    val convolverIrLoaded: StateFlow<Boolean> = _convolverIrLoaded.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                pausePlayback()
            }
        }
    }

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshOutputRoute(applyAutoPreset = true)
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refreshOutputRoute(applyAutoPreset = true)
        }
    }

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasFocus = true
                if (ducked) {
                    ducked = false
                    applyEffectiveGain()
                }
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false
                    resumePlayback()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                hasFocus = false
                resumeOnFocusGain = false
                pausePlayback()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                resumeOnFocusGain = _isPlaying.value
                pausePlayback()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                ducked = true
                applyEffectiveGain()
            }
        }
    }

    private val monitorRunnable = object : Runnable {
        override fun run() {
            if (engineReady) {
                val tr = NativeEngine.transportState()
                val playingNow = tr.state == NativeEngine.STATE_PLAYING
                val wasPlaying = _isPlaying.value
                if (playingNow != wasPlaying) {
                    _isPlaying.value = playingNow
                    syncAudioEffectSession()
                    saturnPlayer.notifyStateChanged()
                    pushWidgetUpdate(force = true)
                }

                // Detect gapless transition performed inside native PlayerCore
                if (tr.trackTransitions != lastTrackTransitions) {
                    lastTrackTransitions = tr.trackTransitions
                    val advanced = queue.moveToNext(userInitiated = false)
                    if (advanced != null) {
                        onActiveTrackChanged(advanced, resetPlayStats = true)
                        preloadNextIfEnabled()
                    }
                    saturnPlayer.notifyStateChanged()
                    pushWidgetUpdate(force = true)
                } else if (tr.ended && wasPlaying) {
                    val next = queue.moveToNext(userInitiated = false)
                    if (next != null) {
                        loadAndPlayTrack(next, autoStart = true)
                    } else {
                        _isPlaying.value = false
                        saturnPlayer.notifyStateChanged()
                        pushWidgetUpdate(force = true)
                    }
                }

                // Play count tracking after 15 s or 50% playback
                val tid = currentPlayingTrackId
                if (playingNow && tid != null && !playCountedForCurrent) {
                    val elapsed = System.currentTimeMillis() - playingSinceMs
                    val halfMs = (tr.durationSec * 500.0).toLong().coerceAtLeast(5_000L)
                    if (elapsed >= minOf(15_000L, halfMs)) {
                        playCountedForCurrent = true
                        serviceScope.launch(Dispatchers.IO) {
                            database.trackDao().incrementPlayCount(tid)
                        }
                    }
                }

                // Sleep timer countdown + 30 s fade-out
                if (sleepEndEpochMs > 0L) {
                    val remMs = sleepEndEpochMs - System.currentTimeMillis()
                    if (remMs <= 0L) {
                        sleepEndEpochMs = 0L
                        sleepFading = false
                        _sleepRemainingSec.value = 0
                        pausePlayback()
                        applyEffectiveGain()
                    } else {
                        _sleepRemainingSec.value = (remMs / 1000L).toInt()
                        if (remMs <= 30_000L) {
                            sleepFading = true
                            val factor = (remMs / 30_000f).coerceIn(0f, 1f)
                            NativeEngine.setParam(ParamId.OUTPUT_GAIN, userGain * factor)
                        }
                    }
                }

                // Periodic resume-state persistence (~10 s while playing)
                val now = System.currentTimeMillis()
                if (playingNow && now - lastResumeSaveMs > 10_000L) {
                    lastResumeSaveMs = now
                    persistResumeState((tr.positionSec * 1000.0).toLong())
                }
                if (now - lastWidgetPushMs > 5_000L && playingNow) {
                    pushWidgetUpdate(force = false)
                }
            }
            mainHandler.postDelayed(this, 250L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        database = SaturnDatabase.get(this)
        presetStore = PresetStore(this)
        engineState = EngineStateStore(this)
        scanner = MediaStoreScanner(this, database)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager

        NativeEngine.create()
        engineReady = true
        NativeEngine.setParam(ParamId.OUTPUT_GAIN, userGain)

        saturnPlayer = SaturnPlayer(
            looper = Looper.getMainLooper(),
            delegate = object : SaturnPlayer.Delegate {
                override fun isPlaying(): Boolean = _isPlaying.value
                override fun isEnded(): Boolean = engineReady && NativeEngine.transportState().ended
                override fun currentQueue(): List<Track> = queue.tracks
                override fun currentIndex(): Int = queue.currentIndex
                override fun currentPositionMs(): Long =
                    if (engineReady) (NativeEngine.transportState().positionSec * 1000.0).toLong() else 0L
                override fun currentDurationMs(): Long =
                    if (engineReady) (NativeEngine.transportState().durationSec * 1000.0).toLong() else 0L
                override fun repeatMode(): RepeatMode = _repeatMode.value
                override fun shuffleEnabled(): Boolean = _shuffleEnabled.value
                override fun playbackSpeed(): Float = _playbackSpeed.value
                override fun onSetPlayWhenReady(playWhenReady: Boolean) {
                    if (playWhenReady) resumePlayback() else pausePlayback()
                }
                override fun onSeek(positionMs: Long) = seekToMs(positionMs)
                override fun onSeekToItem(index: Int, positionMs: Long) {
                    val t = queue.jumpToOriginalIndex(index) ?: return
                    loadAndPlayTrack(t, autoStart = _isPlaying.value, seekMs = positionMs)
                }
                override fun onSkipNext() = skipNext()
                override fun onSkipPrevious() = skipPrevious()
                override fun onSetRepeatMode(mode: RepeatMode) = setRepeatMode(mode)
                override fun onSetShuffle(enabled: Boolean) = setShuffle(enabled)
                override fun onSetPlaybackSpeed(speed: Float) = setPlaybackSpeed(speed)
                override fun onStop() = pausePlayback()
            }
        )

        val sessionActivityIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaSession = MediaSession.Builder(this, saturnPlayer)
            .setSessionActivity(sessionActivityIntent)
            .build()

        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .build()
            .apply { setSmallIcon(R.drawable.ic_stat_saturn) }
        setMediaNotificationProvider(notificationProvider)

        val noisyFilter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(noisyReceiver, noisyFilter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(noisyReceiver, noisyFilter)
        }
        audioManager.registerAudioDeviceCallback(deviceCallback, mainHandler)

        observePreferences()
        refreshOutputRoute(applyAutoPreset = false)
        restoreEngineState()
        restoreResumeState()
        mainHandler.post(monitorRunnable)
    }

    override fun onBind(intent: Intent?): IBinder? {
        return if (intent?.action == "com.saturn.player.LOCAL_BIND") {
            binder
        } else {
            super.onBind(intent)
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            SaturnWidgetProvider.ACTION_PLAY_PAUSE -> togglePlayPause()
            SaturnWidgetProvider.ACTION_NEXT -> skipNext()
            SaturnWidgetProvider.ACTION_PREV -> skipPrevious()
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(monitorRunnable)
        mainHandler.removeCallbacks(saveEngineStateRunnable)
        runCatching { unregisterReceiver(noisyReceiver) }
        runCatching { audioManager.unregisterAudioDeviceCallback(deviceCallback) }
        abandonAudioFocus()
        if (engineReady) {
            // Final sound-state save outlives serviceScope, which is cancelled below.
            if (stateRestored) {
                val snap = engineState.snapshot(userGain, userEditedEq)
                CoroutineScope(Dispatchers.IO).launch { runCatching { engineState.save(snap) } }
            }
            closeAudioEffectSession()
            val posMs = (NativeEngine.transportState().positionSec * 1000.0).toLong()
            persistResumeState(posMs)
            NativeEngine.stop()
            NativeEngine.destroy()
            engineReady = false
        }
        mediaSession?.release()
        mediaSession = null
        serviceScope.cancel()
        super.onDestroy()
    }

    /**
     * Restores the saved sound (all DSP params, master gain, EQ slots) into the engine.
     * On first run or v1->v2 migration (`engine_state_v2` missing), applies Saturn V once and
     * replaces EQ slot 1 while keeping user presets and slots 2–4 intact.
     */
    private fun restoreEngineState() {
        serviceScope.launch {
            val saved = runCatching { withContext(Dispatchers.IO) { engineState.load() } }.getOrNull()
            val migratingOrFirstRun = saved == null
            val isPhoneSpeaker = _activeOutputClass.value == OutputClass.PHONE_SPEAKER
            val state = saved ?: EngineStateStore.saturnVDefaults(isPhoneSpeaker)

            if (!engineReady) return@launch
            engineState.apply(state)
            userGain = state.gain.coerceIn(0f, 1f)
            userEditedEq = state.userEditedEq
            _outputGain.value = userGain
            applyEffectiveGain()

            var slots = presetStore.eqSlotsFlow.first()
            var active = presetStore.activeEqSlotFlow.first().coerceIn(0, 3)
            if (migratingOrFirstRun) {
                // Replace only slot 1 (index 0) with Saturn V; preserve slots 2–4.
                slots = slots.toMutableList().also { it[0] = EngineStateStore.saturnVEqSlot0(isPhoneSpeaker) }
                active = 0
                presetStore.setActivePresetId("builtin_saturn_v")
            }
            eqSlotsList = slots.toMutableList()
            _eqSlots.value = slots
            _activeEqSlot.value = active
            pushEqSlotToEngine(eqSlotsList[active])
            if (migratingOrFirstRun) persistEqSlots()

            stateRestored = true
            if (migratingOrFirstRun) scheduleEngineStateSave()
        }
    }

    private fun scheduleEngineStateSave() {
        mainHandler.removeCallbacks(saveEngineStateRunnable)
        mainHandler.postDelayed(saveEngineStateRunnable, 600L)
    }

    private fun persistEngineStateNow() {
        if (!engineReady || !stateRestored) return
        val snap = engineState.snapshot(userGain, userEditedEq)
        serviceScope.launch(Dispatchers.IO) { runCatching { engineState.save(snap) } }
    }

    private fun observePreferences() {
        serviceScope.launch {
            presetStore.settingsFlow.collect { s ->
                currentSettings = s
                if (engineReady) {
                    NativeEngine.setParam(ParamId.REPLAY_GAIN_MODE, s.replayGainMode.toFloat())
                    NativeEngine.setParam(ParamId.CROSSFADE_SECONDS, s.crossfadeSeconds)
                    NativeEngine.setParam(ParamId.BIT_PERFECT_MODE, if (s.bitPerfectEnabled) 1f else 0f)
                }
            }
        }
        serviceScope.launch {
            presetStore.outputPresetMapFlow.collect { map -> activePresetMap = map }
        }
        serviceScope.launch {
            presetStore.userPresetsFlow.collect { list -> userPresets = list }
        }
        serviceScope.launch {
            presetStore.eqSlotsFlow.collect { slots ->
                eqSlotsList = slots.toMutableList()
                _eqSlots.value = slots
            }
        }
        serviceScope.launch {
            presetStore.activeEqSlotFlow.collect { idx ->
                _activeEqSlot.value = idx.coerceIn(0, 3)
            }
        }
        serviceScope.launch {
            presetStore.outputClassOverrideFlow.collect { ov ->
                outputClassOverride = ov
                if (ov >= 0) {
                    val cls = OutputClass.fromId(ov)
                    _activeOutputClass.value = cls
                    if (engineReady) NativeEngine.setParam(ParamId.OUTPUT_CLASS, cls.id.toFloat())
                }
            }
        }
    }

    private fun restoreResumeState() {
        serviceScope.launch(Dispatchers.IO) {
            val resume = presetStore.loadResumeState()
            if (resume.queueUris.isEmpty()) return@launch
            val allTracks = database.trackDao().observeAll().first().map { it.toModel() }
            val byUri = allTracks.associateBy { it.uri }
            val restored = resume.queueUris.mapNotNull { byUri[it] }
            if (restored.isEmpty()) return@launch
            mainHandler.post {
                if (queue.isEmpty) {
                    queue.setQueue(restored, resume.currentIndex.coerceIn(0, restored.lastIndex))
                    _queueSnapshot.value = queue.tracks
                    _queueIndex.value = queue.currentIndex
                    queue.currentTrack?.let { t ->
                        onActiveTrackChanged(t, resetPlayStats = false)
                        loadTrackIntoEngine(t, seekMs = resume.positionMs, autoStart = false)
                    }
                    saturnPlayer.notifyStateChanged()
                    pushWidgetUpdate(force = true)
                }
            }
        }
    }

    fun triggerRescan() {
        if (_scanning.value) return
        serviceScope.launch {
            _scanning.value = true
            runCatching { scanner.scanIncremental() }
            _scanning.value = false
        }
    }

    fun playQueue(tracks: List<Track>, startIndex: Int = 0) {
        if (tracks.isEmpty()) return
        queue.setQueue(tracks, startIndex.coerceIn(0, tracks.lastIndex))
        _queueSnapshot.value = queue.tracks
        _queueIndex.value = queue.currentIndex
        val track = queue.currentTrack ?: return
        loadAndPlayTrack(track, autoStart = true)
    }

    fun enqueueTrack(track: Track) {
        queue.append(track)
        _queueSnapshot.value = queue.tracks
        preloadNextIfEnabled()
        saturnPlayer.notifyStateChanged()
    }

    fun removeFromQueue(index: Int) {
        val wasCurrent = queue.removeAt(index)
        _queueSnapshot.value = queue.tracks
        _queueIndex.value = queue.currentIndex
        if (wasCurrent) {
            val next = queue.currentTrack
            if (next != null) {
                loadAndPlayTrack(next, autoStart = _isPlaying.value)
            } else {
                pausePlayback()
                _currentTrack.value = null
            }
        } else {
            preloadNextIfEnabled()
        }
        saturnPlayer.notifyStateChanged()
    }

    fun moveQueueItem(from: Int, to: Int) {
        queue.move(from, to)
        _queueSnapshot.value = queue.tracks
        _queueIndex.value = queue.currentIndex
        preloadNextIfEnabled()
        saturnPlayer.notifyStateChanged()
    }

    fun jumpToQueueIndex(index: Int) {
        val t = queue.jumpToOriginalIndex(index) ?: return
        loadAndPlayTrack(t, autoStart = true)
    }

    fun togglePlayPause() {
        if (_isPlaying.value) pausePlayback() else resumePlayback()
    }

    fun resumePlayback() {
        if (!engineReady) return
        val cur = queue.currentTrack ?: return
        val tr = NativeEngine.transportState()
        if (currentPlayingUri != cur.uri) {
            loadAndPlayTrack(cur, autoStart = true)
            return
        }
        if (tr.ended) {
            // Track finished: reload cleanly from the start so EOF flags & DSP tails are fully reset.
            loadAndPlayTrack(cur, autoStart = true, seekMs = 0L)
            return
        }
        if (requestAudioFocus()) {
            NativeEngine.setSource(NativeEngine.SOURCE_PLAYER)
            NativeEngine.play()
            _isPlaying.value = true
            syncAudioEffectSession()
            playingSinceMs = System.currentTimeMillis()
            saturnPlayer.notifyStateChanged()
            pushWidgetUpdate(force = true)
        }
    }

    fun pausePlayback() {
        if (!engineReady) return
        NativeEngine.pause()
        _isPlaying.value = false
        syncAudioEffectSession()
        val posMs = (NativeEngine.transportState().positionSec * 1000.0).toLong()
        persistResumeState(posMs)
        scheduleEngineStateSave()
        saturnPlayer.notifyStateChanged()
        pushWidgetUpdate(force = true)
    }

    fun skipNext() {
        val next = queue.moveToNext(userInitiated = true) ?: return
        loadAndPlayTrack(next, autoStart = true)
    }

    fun skipPrevious() {
        if (engineReady && NativeEngine.transportState().positionSec > 3.0) {
            seekToMs(0L)
            return
        }
        val prev = queue.moveToPrevious() ?: return
        loadAndPlayTrack(prev, autoStart = true)
    }

    fun seekToMs(posMs: Long) {
        if (!engineReady) return
        val durMs = (NativeEngine.transportState().durationSec * 1000.0).toLong()
        val maxSeekMs = if (durMs > 1500L) durMs - 500L else durMs.coerceAtLeast(0L)
        val targetMs = if (durMs > 0L) posMs.coerceIn(0L, maxSeekMs) else posMs.coerceAtLeast(0L)
        NativeEngine.seek(targetMs / 1000.0)
        saturnPlayer.notifyStateChanged()
    }

    fun setRepeatMode(mode: RepeatMode) {
        queue.repeatMode = mode
        _repeatMode.value = mode
        preloadNextIfEnabled()
        saturnPlayer.notifyStateChanged()
    }

    fun cycleRepeatMode() {
        val next = when (_repeatMode.value) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        setRepeatMode(next)
    }

    fun setShuffle(enabled: Boolean) {
        queue.setShuffle(enabled)
        _shuffleEnabled.value = enabled
        _queueIndex.value = queue.currentIndex
        preloadNextIfEnabled()
        saturnPlayer.notifyStateChanged()
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        _playbackSpeed.value = clamped
        if (engineReady) NativeEngine.setParam(ParamId.PLAYBACK_SPEED, clamped)
        saturnPlayer.notifyStateChanged()
    }

    fun setOutputGain(gain: Float) {
        userGain = gain.coerceIn(0f, 1f)
        _outputGain.value = userGain
        applyEffectiveGain()
        scheduleEngineStateSave()
    }

    fun setABLoop(startSec: Double, endSec: Double) {
        abStartSec = startSec
        abEndSec = endSec
        _abLoopState.value = Pair(startSec, endSec)
        if (engineReady) NativeEngine.setABLoop(startSec, endSec)
    }

    fun clearABLoop() = setABLoop(-1.0, -1.0)

    fun startSleepTimer(minutes: Int) {
        if (minutes <= 0) {
            cancelSleepTimer()
            return
        }
        sleepEndEpochMs = System.currentTimeMillis() + minutes * 60_000L
        sleepFading = false
        _sleepRemainingSec.value = minutes * 60
    }

    fun cancelSleepTimer() {
        sleepEndEpochMs = 0L
        sleepFading = false
        _sleepRemainingSec.value = 0
        applyEffectiveGain()
    }

    fun setParam(param: ParamId, value: Float) {
        if (!engineReady) return
        if (param == ParamId.OUTPUT_GAIN) {
            setOutputGain(value)
        } else {
            NativeEngine.setParam(param, value)
            if (param == ParamId.PLAYBACK_SPEED) _playbackSpeed.value = value.coerceIn(0.5f, 2f)
            scheduleEngineStateSave()
        }
    }

    fun getParam(param: ParamId): Float = if (engineReady) NativeEngine.getParam(param) else 0f

    fun setGraphicBand(index10: Int, gainDb: Float) {
        if (index10 !in 0 until 10) return
        userEditedEq = true
        activeEqBands[index10] = gainDb.coerceIn(-24f, 24f)
        _graphicEqBands.value = activeEqBands.toList()
        if (engineReady) NativeEngine.setGraphicBand(index10, activeEqBands[index10])
        scheduleEngineStateSave()
    }

    fun setEqBand(index: Int, type: Int, freqHz: Float, gainDb: Float, q: Float, enabled: Boolean = true) {
        userEditedEq = true
        if (engineReady) NativeEngine.setEqBand(index, type, freqHz, gainDb, q, enabled)
        scheduleEngineStateSave()
    }

    fun resetEqFlat() {
        userEditedEq = true
        activeEqBands = FloatArray(10) { 0f }
        _graphicEqBands.value = activeEqBands.toList()
        if (engineReady) NativeEngine.resetEqFlat()
        updateCurrentEqSlot { it.copy(presetIndex = 0, gainsDb = List(it.bandCount) { 0f }) }
        scheduleEngineStateSave()
    }

    fun applySignaturePreset(outputClass: OutputClass = _activeOutputClass.value) {
        if (!engineReady) return
        _activeOutputClass.value = outputClass
        NativeEngine.applySignaturePreset(outputClass.id)
        applyEffectiveGain()
        scheduleEngineStateSave()
    }

    fun setOutputClass(outputClass: OutputClass) {
        _activeOutputClass.value = outputClass
        outputClassOverride = outputClass.id
        if (engineReady) NativeEngine.setParam(ParamId.OUTPUT_CLASS, outputClass.id.toFloat())
        serviceScope.launch { presetStore.setOutputClassOverride(outputClass) }
    }

    fun toggleAbBypass() {
        if (!engineReady) return
        val cur = NativeEngine.getParam(ParamId.AB_BYPASS_SIGNATURE) >= 0.5f
        NativeEngine.setParam(ParamId.AB_BYPASS_SIGNATURE, if (cur) 0f else 1f)
    }

    fun selectEqSlot(slotIndex: Int) {
        val idx = slotIndex.coerceIn(0, 3)
        _activeEqSlot.value = idx
        pushEqSlotToEngine(eqSlotsList[idx])
        persistEqSlots()
    }

    fun setEqSlotLayout(bandCount: Int) {
        userEditedEq = true
        val count = if (bandCount in PresetStore.EQ_LAYOUT_COUNTS) bandCount else 10
        updateCurrentEqSlot { cur ->
            val srcFreqs = PresetStore.freqsForCount(cur.bandCount)
            val dstFreqs = PresetStore.freqsForCount(count)
            val resampled = PresetStore.resampleEqCurve(srcFreqs, cur.gainsDb, dstFreqs)
            cur.copy(bandCount = count, gainsDb = resampled)
        }
        scheduleEngineStateSave()
    }

    fun setEqSlotX2(enabled: Boolean) {
        userEditedEq = true
        if (engineReady) {
            NativeEngine.setParam(ParamId.EQ_MAX_GAIN_DB, if (enabled) 20f else 15f)
        }
        updateCurrentEqSlot { cur ->
            val maxAbs = if (enabled) 20f else 10f
            cur.copy(x2Range = enabled, gainsDb = cur.gainsDb.map { it.coerceIn(-maxAbs, maxAbs) })
        }
        scheduleEngineStateSave()
    }

    fun applyAuthoredEqPreset(presetIndex: Int) {
        userEditedEq = true
        val idx = presetIndex.coerceIn(0, PresetStore.EQ_PRESETS_10.lastIndex)
        val gains10 = PresetStore.EQ_PRESETS_10[idx].second
        updateCurrentEqSlot { cur ->
            val dstFreqs = PresetStore.freqsForCount(cur.bandCount)
            val resampled = PresetStore.resampleEqCurve(PresetStore.EQ_10_FREQS, gains10, dstFreqs)
            val maxAbs = if (cur.x2Range) 20f else 10f
            cur.copy(presetIndex = idx, gainsDb = resampled.map { it.coerceIn(-maxAbs, maxAbs) })
        }
        scheduleEngineStateSave()
    }

    fun setEqSlotBand(bandIndex: Int, gainDb: Float) {
        userEditedEq = true
        updateCurrentEqSlot { cur ->
            if (bandIndex !in 0 until cur.bandCount) return@updateCurrentEqSlot cur
            val maxAbs = if (cur.x2Range) 20f else 10f
            val updated = cur.gainsDb.toMutableList()
            while (updated.size < cur.bandCount) updated.add(0f)
            updated[bandIndex] = gainDb.coerceIn(-maxAbs, maxAbs)
            cur.copy(presetIndex = -1, gainsDb = updated)
        }
        scheduleEngineStateSave()
    }

    private fun updateCurrentEqSlot(transform: (EqSlotState) -> EqSlotState) {
        val idx = _activeEqSlot.value.coerceIn(0, 3)
        val updated = transform(eqSlotsList[idx])
        eqSlotsList[idx] = updated
        _eqSlots.value = eqSlotsList.toList()
        pushEqSlotToEngine(updated)
        persistEqSlots()
    }

    private fun pushEqSlotToEngine(slot: EqSlotState) {
        if (!engineReady) return
        NativeEngine.setParam(ParamId.EQ_MAX_GAIN_DB, if (slot.x2Range) 20f else 15f)
        NativeEngine.resetEqFlat()
        if (slot.bandCount == 10) {
            // Exact 1:1 push onto engine ISO centers [31, 62, 125, 250, 500, 1k, 2k, 4k, 8k, 16k] Hz.
            for (i in 0 until 10) {
                val g = slot.gainsDb.getOrElse(i) { 0f }
                NativeEngine.setGraphicBand(i, g)
                activeEqBands[i] = g
            }
            _graphicEqBands.value = activeEqBands.toList()
            return
        }
        val dstFreqs = PresetStore.freqsForCount(slot.bandCount)
        val gains20 = if (slot.bandCount == 20) {
            slot.gainsDb
        } else {
            PresetStore.resampleEqCurve(dstFreqs, slot.gainsDb, PresetStore.EQ_20_FREQS)
        }
        for (i in 0 until 20) {
            val type = when (i) {
                0 -> NativeEngine.BIQUAD_LOW_SHELF
                19 -> NativeEngine.BIQUAD_HIGH_SHELF
                else -> NativeEngine.BIQUAD_PEAKING
            }
            val q = if (type == NativeEngine.BIQUAD_PEAKING) 1.8f else 0.707f
            NativeEngine.setEqBand(i, type, PresetStore.EQ_20_FREQS[i], gains20.getOrElse(i) { 0f }, q, true)
        }
        // Keep 10-band mirror updated for presets/widgets
        val g10 = PresetStore.resampleEqCurve(dstFreqs, slot.gainsDb, PresetStore.EQ_10_FREQS)
        for (i in 0 until 10) activeEqBands[i] = g10.getOrElse(i) { 0f }
        _graphicEqBands.value = activeEqBands.toList()
    }

    private fun persistEqSlots() {
        val slot = _activeEqSlot.value
        val copy = eqSlotsList.toList()
        serviceScope.launch { presetStore.saveEqSlots(slot, copy) }
    }

    fun applyPreset(preset: SoundPreset) {
        if (!engineReady) return
        if (preset.id == "builtin_saturn_v") {
            applySaturnVForCurrentRoute()
            userEditedEq = false
            applyEffectiveGain()
            scheduleEngineStateSave()
            serviceScope.launch { presetStore.setActivePresetId(preset.id) }
            return
        }
        userEditedEq = true
        if (!preset.rawEngineJson.isNullOrBlank()) {
            NativeEngine.importPresetJson(preset.rawEngineJson)
        } else {
            preset.params.forEach { (key, value) ->
                val count = NativeEngine.paramCount()
                for (i in 0 until count) {
                    if (NativeEngine.paramName(i) == key) {
                        NativeEngine.setParamRaw(i, value)
                        break
                    }
                }
            }
        }
        val bands10 = (0 until 10).map { preset.graphicEq10.getOrElse(it) { 0f } }
        updateCurrentEqSlot { cur ->
            val maxAbs = if (cur.x2Range) 20f else 10f
            if (cur.bandCount == 10) {
                cur.copy(presetIndex = -1, gainsDb = bands10.map { it.coerceIn(-maxAbs, maxAbs) })
            } else {
                val resampled = PresetStore.resampleEqCurve(PresetStore.EQ_10_FREQS, bands10, PresetStore.freqsForCount(cur.bandCount))
                cur.copy(presetIndex = -1, gainsDb = resampled.map { it.coerceIn(-maxAbs, maxAbs) })
            }
        }
        // Never let a preset override safe user gain or active ducking
        applyEffectiveGain()
        scheduleEngineStateSave()
        serviceScope.launch { presetStore.setActivePresetId(preset.id) }
    }

    private fun applySaturnVForCurrentRoute() {
        val isPhoneSpeaker = _activeOutputClass.value == OutputClass.PHONE_SPEAKER
        engineState.apply(EngineStateStore.saturnVDefaults(isPhoneSpeaker))
        val satSlot = EngineStateStore.saturnVEqSlot0(isPhoneSpeaker)
        eqSlotsList[0] = satSlot
        _activeEqSlot.value = 0
        _eqSlots.value = eqSlotsList.toList()
        pushEqSlotToEngine(satSlot)
        persistEqSlots()
    }

    fun saveCurrentAsPreset(name: String) {
        if (!engineReady) return
        val json = NativeEngine.exportPresetJson()
        val bands = activeEqBands.toList()
        serviceScope.launch {
            presetStore.saveUserPreset(name, json, bands)
        }
    }

    fun loadConvolverIrUri(uri: Uri): Boolean {
        if (!engineReady) return false
        return try {
            contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                NativeEngine.loadConvolverIrFd(pfd.fd, 0L, pfd.statSize)
                NativeEngine.setParam(ParamId.CONVOLVER_ENABLED, 1f)
                _convolverIrLoaded.value = NativeEngine.hasConvolverIr()
                true
            } ?: false
        } catch (_: Exception) {
            _lastError.value = "Could not load impulse response file."
            false
        }
    }

    fun clearConvolverIr() {
        if (!engineReady) return
        NativeEngine.clearConvolverIr()
        _convolverIrLoaded.value = false
    }

    fun openAudioUriForDebug(uri: Uri): Boolean {
        if (!engineReady) return false
        val ext = guessExt(uri)
        return try {
            contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                val ok = NativeEngine.loadTrackFd(pfd.fd, 0L, pfd.statSize, ext)
                if (ok) {
                    currentPlayingUri = uri.toString()
                    NativeEngine.setSource(NativeEngine.SOURCE_PLAYER)
                    NativeEngine.play()
                    _isPlaying.value = true
                }
                ok
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    fun setDebugTone(enabled: Boolean, freqHz: Float = 440f) {
        if (!engineReady) return
        if (enabled) {
            pausePlayback()
            NativeEngine.setSource(NativeEngine.SOURCE_SINE)
            NativeEngine.setSineHz(freqHz)
            NativeEngine.start()
        } else {
            NativeEngine.stop()
            NativeEngine.setSource(NativeEngine.SOURCE_PLAYER)
        }
    }

    fun clearError() {
        _lastError.value = null
    }

    fun toggleFavourite(track: Track) {
        val nextFav = !track.isFavourite
        // Optimistic immediate update so icons & rows flip instantaneously.
        val prevCurrent = _currentTrack.value
        val prevQueue = _queueSnapshot.value
        if (prevCurrent?.id == track.id) {
            _currentTrack.value = prevCurrent.copy(isFavourite = nextFav)
        }
        _queueSnapshot.value = prevQueue.map {
            if (it.id == track.id) it.copy(isFavourite = nextFav) else it
        }
        serviceScope.launch(Dispatchers.IO) {
            try {
                database.trackDao().setFavourite(track.id, nextFav)
            } catch (_: Exception) {
                // Roll back on persistence error
                _currentTrack.value = prevCurrent
                _queueSnapshot.value = prevQueue
            }
        }
    }

    private fun loadAndPlayTrack(track: Track, autoStart: Boolean, seekMs: Long = 0L) {
        var ok = loadTrackIntoEngine(track, seekMs, autoStart)
        if (!ok) {
            // Silent single retry before skipping to the next playable file.
            ok = loadTrackIntoEngine(track, seekMs, autoStart)
        }
        if (ok) {
            consecutiveLoadFailures = 0
            onActiveTrackChanged(track, resetPlayStats = true)
            preloadNextIfEnabled()
        } else {
            consecutiveLoadFailures++
            _lastError.value = "This file would not open. Skipping to the next one."
            val maxAttempts = queue.tracks.size.coerceAtLeast(1)
            if (autoStart && consecutiveLoadFailures < maxAttempts) {
                val next = queue.moveToNext(userInitiated = false)
                if (next != null && next.id != track.id) {
                    mainHandler.post { loadAndPlayTrack(next, autoStart = true) }
                } else {
                    _isPlaying.value = false
                }
            } else {
                consecutiveLoadFailures = 0
                _isPlaying.value = false
            }
        }
        saturnPlayer.notifyStateChanged()
        pushWidgetUpdate(force = true)
    }

    private fun loadTrackIntoEngine(track: Track, seekMs: Long, autoStart: Boolean): Boolean {
        if (!engineReady) return false
        val uri = Uri.parse(track.uri)
        val ext = guessExt(uri).ifEmpty { track.mimeType.substringAfterLast('/', "") }
        return try {
            contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                NativeEngine.clearNextTrack()
                preloadedForUri = null
                val loaded = NativeEngine.loadTrackFd(pfd.fd, 0L, pfd.statSize, ext)
                if (!loaded) return false
                lastTrackTransitions = NativeEngine.transportState().trackTransitions
                currentPlayingUri = track.uri
                currentPlayingTrackId = track.id
                abStartSec = -1.0
                abEndSec = -1.0
                _abLoopState.value = Pair(-1.0, -1.0)
                NativeEngine.setABLoop(-1.0, -1.0)
                if (seekMs > 0L) NativeEngine.seek(seekMs / 1000.0)
                NativeEngine.setSource(NativeEngine.SOURCE_PLAYER)
                if (autoStart && requestAudioFocus()) {
                    NativeEngine.play()
                    _isPlaying.value = true
                } else {
                    _isPlaying.value = false
                }
                true
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    private fun preloadNextIfEnabled() {
        if (!engineReady) return
        if (!currentSettings.gaplessEnabled) {
            NativeEngine.clearNextTrack()
            preloadedForUri = null
            return
        }
        val next = queue.peekNextTrack()
        if (next == null) {
            NativeEngine.clearNextTrack()
            preloadedForUri = null
            return
        }
        if (next.uri == preloadedForUri) return
        try {
            val uri = Uri.parse(next.uri)
            val ext = guessExt(uri)
            contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                if (NativeEngine.preloadNextFd(pfd.fd, 0L, pfd.statSize, ext)) {
                    preloadedForUri = next.uri
                }
            }
        } catch (_: Exception) {
            // Silently ignore preload errors; fallback occurs at track end
        }
    }

    private fun onActiveTrackChanged(track: Track, resetPlayStats: Boolean) {
        _currentTrack.value = track
        _queueIndex.value = queue.currentIndex
        currentPlayingUri = track.uri
        currentPlayingTrackId = track.id
        if (resetPlayStats) {
            playingSinceMs = System.currentTimeMillis()
            playCountedForCurrent = false
        }
        loadLyricsForTrack(track)
        persistResumeState(0L)
    }

    private fun loadLyricsForTrack(track: Track) {
        serviceScope.launch(Dispatchers.IO) {
            val parsed = mutableListOf<LyricLine>()
            if (track.folderPath.isNotBlank()) {
                val dir = File(track.folderPath)
                if (dir.isDirectory) {
                    val baseName = track.title.trim()
                    val candidate = dir.listFiles()?.firstOrNull { f ->
                        f.extension.equals("lrc", ignoreCase = true) &&
                            (f.nameWithoutExtension.equals(baseName, ignoreCase = true) ||
                                f.nameWithoutExtension.contains(baseName, ignoreCase = true))
                    }
                    if (candidate != null && candidate.canRead()) {
                        runCatching { parsed.addAll(LrcParser.parse(candidate.readText())) }
                    }
                }
            }
            _lyrics.value = parsed
        }
    }

    private fun refreshOutputRoute(applyAutoPreset: Boolean) {
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val detected = when {
            outputs.any {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
            } -> AudioOutputType.BLUETOOTH
            outputs.any {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_USB_DEVICE
            } -> AudioOutputType.WIRED
            else -> AudioOutputType.SPEAKER
        }
        val detectedClass = if (outputClassOverride >= 0) {
            OutputClass.fromId(outputClassOverride)
        } else {
            when {
                outputs.any { it.type == AudioDeviceInfo.TYPE_USB_HEADSET || it.type == AudioDeviceInfo.TYPE_USB_DEVICE } ->
                    OutputClass.USB_DAC
                outputs.any { it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER } ->
                    OutputClass.BLUETOOTH_SPEAKER
                outputs.any { it.type == AudioDeviceInfo.TYPE_BLE_HEADSET } ->
                    OutputClass.WIRELESS_EARBUDS
                outputs.any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP } ->
                    OutputClass.BLUETOOTH_HEADPHONES
                outputs.any { it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES } ->
                    OutputClass.WIRED_OVER_EAR
                outputs.any { it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET } ->
                    OutputClass.WIRED_IN_EAR
                else -> OutputClass.PHONE_SPEAKER
            }
        }
        val changed = detected != _activeOutput.value || detectedClass != _activeOutputClass.value
        _activeOutput.value = detected
        _activeOutputClass.value = detectedClass
        if (engineReady) NativeEngine.setParam(ParamId.OUTPUT_CLASS, detectedClass.id.toFloat())
        if (applyAutoPreset && changed) {
            if (currentSettings.autoOutputPreset) {
                val presetId = activePresetMap[detected] ?: return
                val all = PresetStore.BUILT_IN_PRESETS + userPresets
                all.firstOrNull { it.id == presetId }?.let { applyPreset(it) }
            } else if (stateRestored && !userEditedEq) {
                // S2: follow route between Saturn V Earphones and Phone Speaker until user edits EQ.
                applySaturnVForCurrentRoute()
            }
        }
    }

    private fun syncAudioEffectSession() {
        if (!engineReady) return
        val sessionId = NativeEngine.audioSessionId()
        if (sessionId > 0 && sessionId != lastAudioSessionId) {
            closeAudioEffectSession()
            val intent = Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
            }
            sendBroadcast(intent)
            lastAudioSessionId = sessionId
        } else if (sessionId <= 0 && lastAudioSessionId > 0) {
            closeAudioEffectSession()
        }
    }

    private fun closeAudioEffectSession() {
        if (lastAudioSessionId <= 0) return
        val intent = Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION).apply {
            putExtra(AudioEffect.EXTRA_AUDIO_SESSION, lastAudioSessionId)
            putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
            putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
        }
        sendBroadcast(intent)
        lastAudioSessionId = 0
    }

    private fun applyEffectiveGain() {
        if (!engineReady || sleepFading) return
        val g = if (ducked) userGain * 0.25f else userGain
        NativeEngine.setParam(ParamId.OUTPUT_GAIN, g)
    }

    private fun requestAudioFocus(): Boolean {
        if (hasFocus) return true
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAcceptsDelayedFocusGain(true)
            .setOnAudioFocusChangeListener(focusChangeListener, mainHandler)
            .build()
        focusRequest = req
        val res = audioManager.requestAudioFocus(req)
        hasFocus = res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        return hasFocus
    }

    private fun abandonAudioFocus() {
        focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        hasFocus = false
    }

    private fun persistResumeState(positionMs: Long) {
        val uris = queue.tracks.map { it.uri }
        val idx = queue.currentIndex
        if (uris.isEmpty()) return
        serviceScope.launch(Dispatchers.IO) {
            presetStore.saveResumeState(ResumeState(uris, idx, positionMs.coerceAtLeast(0L)))
        }
    }

    private fun pushWidgetUpdate(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastWidgetPushMs < 4000L) return
        lastWidgetPushMs = now
        val track = _currentTrack.value
        SaturnWidgetProvider.updateAll(
            context = this,
            title = track?.title ?: "Saturn",
            artist = track?.displayArtist ?: "Tap to play",
            isPlaying = _isPlaying.value
        )
    }

    private fun guessExt(uri: Uri): String {
        val s = uri.lastPathSegment?.lowercase(Locale.US) ?: ""
        return if (s.contains('.')) s.substringAfterLast('.') else ""
    }
}
