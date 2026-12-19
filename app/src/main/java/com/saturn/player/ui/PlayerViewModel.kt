package com.saturn.player.ui

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.IBinder
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.saturn.player.NativeEngine
import com.saturn.player.NativeEngine.ParamId
import com.saturn.player.data.AppSettings
import com.saturn.player.data.AudioOutputType
import com.saturn.player.data.LyricLine
import com.saturn.player.data.M3uParser
import com.saturn.player.data.PlaylistEntity
import com.saturn.player.data.PlaylistSummary
import com.saturn.player.data.RepeatMode
import com.saturn.player.data.SaturnDatabase
import com.saturn.player.data.Track
import com.saturn.player.prefs.PresetStore
import com.saturn.player.prefs.SoundPreset
import com.saturn.player.service.PlaybackService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class EngineTelemetry(
    val positionSec: Double = 0.0,
    val durationSec: Double = 0.0,
    val peakL: Float = 0f,
    val peakR: Float = 0f,
    val rmsL: Float = 0f,
    val rmsR: Float = 0f,
    val limiterGrDb: Float = 0f,
    val outputInfo: NativeEngine.OutputInfo = NativeEngine.OutputInfo(48000, 0, 0, false, 0, 0, 0, 0f, 0f)
)

data class DspParamSnapshot(
    val enhancementEnabled: Boolean = true,
    val bitPerfect: Boolean = false,
    val clarityEnabled: Boolean = false,
    val clarityProcess: Float = 0.35f,
    val clarityAmount: Float = 0.30f,
    val clarityLowDelayMs: Float = 1.5f,
    val subBassEnabled: Boolean = false,
    val subBassMix: Float = 0.30f,
    val subBassInputHz: Float = 90f,
    val subBassOutputHz: Float = 55f,
    val spatialEnabled: Boolean = false,
    val spatialWidth: Float = 1f,
    val spatialCrossfeed: Float = 0f,
    val spatialDistance: Float = 0.3f,
    val eqEnabled: Boolean = true,
    val eqPreampDb: Float = 0f,
    val eqAutoPreamp: Boolean = true,
    val dynamicsEnabled: Boolean = false,
    val dynamicsAmount: Float = 0.35f,
    val dynamicsLowDb: Float = 0f,
    val dynamicsMidDb: Float = 0f,
    val dynamicsHighDb: Float = 0f,
    val dynamicsSpeed: Float = 0.5f,
    val dynamicsSolo: Int = 0,
    val convolverEnabled: Boolean = false,
    val convolverWet: Float = 0.25f,
    val convolverPreDelayMs: Float = 0f,
    val limiterEnabled: Boolean = true,
    val limiterCeilingDb: Float = -0.1f,
    val limiterReleaseMs: Float = 120f
)

/**
 * Shared ViewModel binding to PlaybackService and exposing Compose-ready StateFlows.
 * Spectrum data is polled directly by SpectrumView at 60 fps to avoid recomposition.
 */
class PlayerViewModel(app: Application) : AndroidViewModel(app) {

    private val database = SaturnDatabase.get(app)
    private val presetStore = PresetStore(app)
    private var service: PlaybackService? = null
    private var bound = false
    private var pollJob: Job? = null
    private val serviceJobs = mutableListOf<Job>()

    private val _serviceConnected = MutableStateFlow(false)
    val serviceConnected: StateFlow<Boolean> = _serviceConnected.asStateFlow()

    val allTracks: StateFlow<List<Track>> = database.trackDao().observeAll()
        .map { list -> list.map { it.toModel() } }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val recentlyAdded: StateFlow<List<Track>> = database.trackDao().observeRecentlyAdded(16)
        .map { list -> list.map { it.toModel() } }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val mostPlayed: StateFlow<List<Track>> = database.trackDao().observeMostPlayed(16)
        .map { list -> list.map { it.toModel() } }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val playlists: StateFlow<List<PlaylistSummary>> = database.playlistDao().observePlaylists()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val settings: StateFlow<AppSettings> = presetStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val userPresets: StateFlow<List<SoundPreset>> = presetStore.userPresetsFlow
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val activePresetId: StateFlow<String> = presetStore.activePresetIdFlow
        .stateIn(viewModelScope, SharingStarted.Lazily, PresetStore.BUILT_IN_PRESETS.first().id)

    val outputPresetMap: StateFlow<Map<AudioOutputType, String>> = presetStore.outputPresetMapFlow
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyMap())

    private val _currentTrack = MutableStateFlow<Track?>(null)
    val currentTrack: StateFlow<Track?> = _currentTrack.asStateFlow()

    private val _queue = MutableStateFlow<List<Track>>(emptyList())
    val queue: StateFlow<List<Track>> = _queue.asStateFlow()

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

    private val _lyrics = MutableStateFlow<List<LyricLine>>(emptyList())
    val lyrics: StateFlow<List<LyricLine>> = _lyrics.asStateFlow()

    private val _sleepRemainingSec = MutableStateFlow(0)
    val sleepRemainingSec: StateFlow<Int> = _sleepRemainingSec.asStateFlow()

    private val _abLoop = MutableStateFlow(Pair(-1.0, -1.0))
    val abLoop: StateFlow<Pair<Double, Double>> = _abLoop.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private val _graphicEqBands = MutableStateFlow(List(10) { 0f })
    val graphicEqBands: StateFlow<List<Float>> = _graphicEqBands.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _outputGain = MutableStateFlow(0.2f)
    val outputGain: StateFlow<Float> = _outputGain.asStateFlow()

    private val _convolverIrLoaded = MutableStateFlow(false)
    val convolverIrLoaded: StateFlow<Boolean> = _convolverIrLoaded.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _telemetry = MutableStateFlow(EngineTelemetry())
    val telemetry: StateFlow<EngineTelemetry> = _telemetry.asStateFlow()

    private val _dspParams = MutableStateFlow(DspParamSnapshot())
    val dspParams: StateFlow<DspParamSnapshot> = _dspParams.asStateFlow()

    private val _selectedEqBand = MutableStateFlow(0)
    val selectedEqBand: StateFlow<Int> = _selectedEqBand.asStateFlow()

    private val _eqVersion = MutableStateFlow(0)
    val eqVersion: StateFlow<Int> = _eqVersion.asStateFlow()

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val svc = (binder as? PlaybackService.LocalBinder)?.service ?: return
            service = svc
            _serviceConnected.value = true
            attachServiceFlows(svc)
            refreshDspSnapshot()
            startPolling()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            detachServiceFlows()
            service = null
            _serviceConnected.value = false
        }
    }

    init {
        val ctx = app.applicationContext
        val startIntent = Intent(ctx, PlaybackService::class.java)
        ctx.startService(startIntent)
        val bindIntent = Intent(ctx, PlaybackService::class.java).apply {
            action = "com.saturn.player.LOCAL_BIND"
        }
        bound = ctx.bindService(bindIntent, connection, Context.BIND_AUTO_CREATE)
    }

    override fun onCleared() {
        pollJob?.cancel()
        detachServiceFlows()
        if (bound) {
            runCatching { getApplication<Application>().unbindService(connection) }
            bound = false
        }
        super.onCleared()
    }

    private fun attachServiceFlows(svc: PlaybackService) {
        detachServiceFlows()
        serviceJobs.add(viewModelScope.launch { svc.currentTrack.collect { _currentTrack.value = it } })
        serviceJobs.add(viewModelScope.launch { svc.queueSnapshot.collect { _queue.value = it } })
        serviceJobs.add(viewModelScope.launch { svc.queueIndex.collect { _queueIndex.value = it } })
        serviceJobs.add(viewModelScope.launch { svc.isPlaying.collect { _isPlaying.value = it } })
        serviceJobs.add(viewModelScope.launch { svc.repeatMode.collect { _repeatMode.value = it } })
        serviceJobs.add(viewModelScope.launch { svc.shuffleEnabled.collect { _shuffleEnabled.value = it } })
        serviceJobs.add(viewModelScope.launch { svc.activeOutput.collect { _activeOutput.value = it } })
        serviceJobs.add(viewModelScope.launch { svc.lyrics.collect { _lyrics.value = it } })
        serviceJobs.add(viewModelScope.launch { svc.sleepRemainingSec.collect { _sleepRemainingSec.value = it } })
        serviceJobs.add(viewModelScope.launch { svc.abLoopState.collect { _abLoop.value = it } })
        serviceJobs.add(viewModelScope.launch { svc.scanning.collect { _scanning.value = it } })
        serviceJobs.add(viewModelScope.launch { svc.graphicEqBands.collect { _graphicEqBands.value = it; _eqVersion.value++ } })
        serviceJobs.add(viewModelScope.launch { svc.playbackSpeed.collect { _playbackSpeed.value = it } })
        serviceJobs.add(viewModelScope.launch { svc.outputGain.collect { _outputGain.value = it } })
        serviceJobs.add(viewModelScope.launch { svc.convolverIrLoaded.collect { _convolverIrLoaded.value = it } })
        serviceJobs.add(viewModelScope.launch { svc.lastError.collect { _lastError.value = it } })
    }

    private fun detachServiceFlows() {
        serviceJobs.forEach { it.cancel() }
        serviceJobs.clear()
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            while (isActive) {
                if (service != null) {
                    val tr = NativeEngine.transportState()
                    val lv = NativeEngine.levels()
                    val oi = NativeEngine.outputInfo()
                    _telemetry.value = EngineTelemetry(
                        positionSec = tr.positionSec,
                        durationSec = tr.durationSec,
                        peakL = lv.peakL,
                        peakR = lv.peakR,
                        rmsL = lv.rmsL,
                        rmsR = lv.rmsR,
                        limiterGrDb = lv.limiterGrDb,
                        outputInfo = oi
                    )
                }
                delay(50L) // 20 Hz UI telemetry; SpectrumView reads FFT directly at 60 Hz
            }
        }
    }

    fun readSpectrumBins(out: FloatArray): Int {
        return if (service != null) NativeEngine.getAnalyzer(out) else 0
    }

    fun sampleEqCurve(freqsHz: FloatArray, outDb: FloatArray) {
        if (service != null) NativeEngine.eqCurve(freqsHz, outDb)
    }

    fun refreshDspSnapshot() {
        val svc = service ?: return
        _dspParams.value = DspParamSnapshot(
            enhancementEnabled = svc.getParam(ParamId.ENHANCEMENT_ENABLED) >= 0.5f,
            bitPerfect = svc.getParam(ParamId.BIT_PERFECT_MODE) >= 0.5f,
            clarityEnabled = svc.getParam(ParamId.CLARITY_ENABLED) >= 0.5f,
            clarityProcess = svc.getParam(ParamId.CLARITY_PROCESS),
            clarityAmount = svc.getParam(ParamId.CLARITY_AMOUNT),
            clarityLowDelayMs = svc.getParam(ParamId.CLARITY_LOW_DELAY_MS),
            subBassEnabled = svc.getParam(ParamId.SUB_BASS_ENABLED) >= 0.5f,
            subBassMix = svc.getParam(ParamId.SUB_BASS_MIX),
            subBassInputHz = svc.getParam(ParamId.SUB_BASS_INPUT_HZ),
            subBassOutputHz = svc.getParam(ParamId.SUB_BASS_OUTPUT_HZ),
            spatialEnabled = svc.getParam(ParamId.SPATIAL_ENABLED) >= 0.5f,
            spatialWidth = svc.getParam(ParamId.SPATIAL_WIDTH),
            spatialCrossfeed = svc.getParam(ParamId.SPATIAL_CROSSFEED),
            spatialDistance = svc.getParam(ParamId.SPATIAL_DISTANCE),
            eqEnabled = svc.getParam(ParamId.EQ_ENABLED) >= 0.5f,
            eqPreampDb = svc.getParam(ParamId.EQ_PREAMP_DB),
            eqAutoPreamp = svc.getParam(ParamId.EQ_AUTO_PREAMP) >= 0.5f,
            dynamicsEnabled = svc.getParam(ParamId.DYNAMICS_ENABLED) >= 0.5f,
            dynamicsAmount = svc.getParam(ParamId.DYNAMICS_AMOUNT),
            dynamicsLowDb = svc.getParam(ParamId.DYNAMICS_LOW_DB),
            dynamicsMidDb = svc.getParam(ParamId.DYNAMICS_MID_DB),
            dynamicsHighDb = svc.getParam(ParamId.DYNAMICS_HIGH_DB),
            dynamicsSpeed = svc.getParam(ParamId.DYNAMICS_SPEED),
            dynamicsSolo = svc.getParam(ParamId.DYNAMICS_SOLO).toInt(),
            convolverEnabled = svc.getParam(ParamId.CONVOLVER_ENABLED) >= 0.5f,
            convolverWet = svc.getParam(ParamId.CONVOLVER_WET),
            convolverPreDelayMs = svc.getParam(ParamId.CONVOLVER_PRE_DELAY_MS),
            limiterEnabled = svc.getParam(ParamId.LIMITER_ENABLED) >= 0.5f,
            limiterCeilingDb = svc.getParam(ParamId.LIMITER_CEILING_DB),
            limiterReleaseMs = svc.getParam(ParamId.LIMITER_RELEASE_MS)
        )
        _eqVersion.value++
    }

    // Playback actions
    fun playTracks(tracks: List<Track>, startIndex: Int = 0) = service?.playQueue(tracks, startIndex)
    fun enqueueTrack(track: Track) = service?.enqueueTrack(track)
    fun removeFromQueue(index: Int) = service?.removeFromQueue(index)
    fun moveQueueItem(from: Int, to: Int) = service?.moveQueueItem(from, to)
    fun jumpToQueueIndex(index: Int) = service?.jumpToQueueIndex(index)
    fun togglePlayPause() = service?.togglePlayPause()
    fun skipNext() = service?.skipNext()
    fun skipPrevious() = service?.skipPrevious()
    fun seekToMs(ms: Long) = service?.seekToMs(ms)
    fun cycleRepeatMode() = service?.cycleRepeatMode()
    fun toggleShuffle() {
        service?.setShuffle(!_shuffleEnabled.value)
    }
    fun setPlaybackSpeed(speed: Float) = service?.setPlaybackSpeed(speed)
    fun setOutputGain(gain: Float) = service?.setOutputGain(gain)
    fun setABLoop(startSec: Double, endSec: Double) = service?.setABLoop(startSec, endSec)
    fun clearABLoop() = service?.clearABLoop()
    fun startSleepTimer(minutes: Int) = service?.startSleepTimer(minutes)
    fun cancelSleepTimer() = service?.cancelSleepTimer()
    fun toggleFavourite(track: Track) = service?.toggleFavourite(track)
    fun rescanLibrary() = service?.triggerRescan()
    fun clearError() = service?.clearError()

    // DSP & Presets
    fun setParam(param: ParamId, value: Float) {
        service?.setParam(param, value)
        refreshDspSnapshot()
    }

    fun setEqBand(index: Int, freqHz: Float, gainDb: Float, q: Float) {
        service?.setEqBand(index, NativeEngine.BIQUAD_PEAKING, freqHz, gainDb, q, true)
        _selectedEqBand.value = index
        _eqVersion.value++
    }

    fun setGraphicBand(index10: Int, gainDb: Float) {
        service?.setGraphicBand(index10, gainDb)
        _eqVersion.value++
    }

    fun selectEqBand(index: Int) {
        _selectedEqBand.value = index.coerceIn(0, 19)
    }

    fun resetEqFlat() {
        service?.resetEqFlat()
        _eqVersion.value++
    }

    fun applyPreset(preset: SoundPreset) {
        service?.applyPreset(preset)
        refreshDspSnapshot()
    }

    fun saveCurrentPreset(name: String) {
        service?.saveCurrentAsPreset(name)
    }

    fun deleteUserPreset(id: String) {
        viewModelScope.launch { presetStore.deleteUserPreset(id) }
    }

    fun loadConvolverIr(uri: Uri) {
        service?.loadConvolverIrUri(uri)
        refreshDspSnapshot()
    }

    fun clearConvolverIr() {
        service?.clearConvolverIr()
        refreshDspSnapshot()
    }

    // Settings
    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { presetStore.updateSettings(transform) }
    }

    fun setPresetForOutput(output: AudioOutputType, presetId: String) {
        viewModelScope.launch { presetStore.setPresetForOutput(output, presetId) }
    }

    // Playlists
    fun observePlaylistTracks(playlistId: Long) =
        database.playlistDao().observePlaylistTracks(playlistId).map { list -> list.map { it.toModel() } }

    fun createPlaylist(name: String) {
        val clean = name.trim().ifEmpty { return }
        viewModelScope.launch(Dispatchers.IO) {
            database.playlistDao().insertPlaylist(PlaylistEntity(name = clean))
        }
    }

    fun deletePlaylist(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            database.playlistDao().deletePlaylist(id)
        }
    }

    fun addTrackToPlaylist(playlistId: Long, trackId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            database.playlistDao().addTrack(playlistId, trackId)
        }
    }

    fun removeTrackFromPlaylist(playlistId: Long, trackId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            database.playlistDao().removeTrackFromPlaylist(playlistId, trackId)
        }
    }

    fun reorderPlaylist(playlistId: Long, orderedTrackIds: List<Long>) {
        viewModelScope.launch(Dispatchers.IO) {
            database.playlistDao().replaceOrder(playlistId, orderedTrackIds)
        }
    }

    fun importM3u(name: String, uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<Application>()
            val text = runCatching {
                ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull() ?: return@launch
            val entries = M3uParser.parse(text)
            if (entries.isEmpty()) return@launch
            val pid = database.playlistDao().insertPlaylist(PlaylistEntity(name = name.ifBlank { "Imported" }))
            val tracksByUri = allTracks.value.associateBy { it.uri }
            val tracksByTitle = allTracks.value.associateBy { it.title.lowercase() }
            entries.forEach { e ->
                val match = tracksByUri[e.uri] ?: e.title?.let { tracksByTitle[it.lowercase()] }
                if (match != null) {
                    database.playlistDao().addTrack(pid, match.id)
                }
            }
        }
    }

    fun exportM3u(tracks: List<Track>, uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val content = M3uParser.export(tracks)
            runCatching {
                getApplication<Application>().contentResolver.openOutputStream(uri)?.bufferedWriter()?.use {
                    it.write(content)
                }
            }
        }
    }

    // Developer workbench helpers
    fun setDebugTone(enabled: Boolean, freqHz: Float = 440f) = service?.setDebugTone(enabled, freqHz)
    fun openDebugAudio(uri: Uri) = service?.openAudioUriForDebug(uri) ?: false
}
