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
import com.saturn.player.data.EqSlotState
import com.saturn.player.data.LyricLine
import com.saturn.player.data.M3uParser
import com.saturn.player.data.OutputClass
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
    val abCompDb: Float = 0f,
    val detectedCliff: Float = 0f,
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
    val limiterReleaseMs: Float = 120f,
    // Batch S Signature Sound & Batch C2
    val outputClass: Int = 1,
    val abBypassSignature: Boolean = false,
    val abLoudnessMatch: Boolean = true,
    val powerEnabled: Boolean = false,
    val powerMode: Int = 1,
    val powerAmount: Float = 65f,
    val powerContour: Float = 50f,
    val powerDynamics: Float = 45f,
    val powerWarmth: Float = 30f,
    val powerWidth: Float = 70f,
    val powerPresenceDb: Float = 1.2f,
    val powerBassDb: Float = 1f,
    val spatialSuiteEnabled: Boolean = false,
    val surroundVariant: Int = 1,
    val surroundDistance: Float = 50f,
    val surroundRoom: Float = 50f,
    val zBass: Float = 50f,
    val zBassCutoffHz: Float = 95f,
    val zBassHarmBal: Float = 70f,
    val zTreble: Float = 45f,
    val zTrebleGuard: Float = 55f,
    val zSurround: Float = 60f,
    val zBoost: Float = 20f,
    val crystalEnabled: Boolean = false,
    val crystalMode: Int = 0,
    val crystalAmount: Float = 42f,
    val crystalAttack: Float = 55f,
    val crystalSustain: Float = 58f,
    val crystalAir: Float = 52f,
    val crystalExtension: Float = 0f,
    val crystalDeharsh: Float = 45f,
    val reverbEnabled: Boolean = false,
    val reverbMode: Int = 0,
    val reverbLevel: Float = 25f,
    val reverbDepth: Float = 50f,
    val agcEnabled: Boolean = false,
    val agcDepth: Float = 60f,
    val balance: Float = 0f,
    val monoOutput: Boolean = false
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

    private val _activeOutputClass = MutableStateFlow(OutputClass.PHONE_SPEAKER)
    val activeOutputClass: StateFlow<OutputClass> = _activeOutputClass.asStateFlow()

    private val _eqSlots = MutableStateFlow(PresetStore.defaultEqSlots())
    val eqSlots: StateFlow<List<EqSlotState>> = _eqSlots.asStateFlow()

    private val _activeEqSlot = MutableStateFlow(0)
    val activeEqSlot: StateFlow<Int> = _activeEqSlot.asStateFlow()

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

    private val _reactedTrackIds = MutableStateFlow<Set<Long>>(emptySet())
    val reactedTrackIds: StateFlow<Set<Long>> = _reactedTrackIds.asStateFlow()

    private val tuneGuardEngine = TuneGuardEngine()
    private val _guardHint = MutableStateFlow<GuardHintState?>(null)
    val guardHint: StateFlow<GuardHintState?> = _guardHint.asStateFlow()

    private var lastSlowTelemetryMs = 0L
    private var cachedOutputInfo = NativeEngine.OutputInfo(48000, 0, 0, false, 0, 0, 0, 0f, 0f)
    private var cachedAbCompDb = 0f
    private var cachedCliff = 0f
    private val pulseBins = FloatArray(32)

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
        viewModelScope.launch {
            presetStore.reactedTrackIdsFlow.collect { _reactedTrackIds.value = it }
        }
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
        serviceJobs.add(viewModelScope.launch { svc.activeOutputClass.collect { _activeOutputClass.value = it } })
        serviceJobs.add(viewModelScope.launch { svc.eqSlots.collect { _eqSlots.value = it; _eqVersion.value++ } })
        serviceJobs.add(viewModelScope.launch { svc.activeEqSlot.collect { _activeEqSlot.value = it; _eqVersion.value++ } })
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
                    val now = android.os.SystemClock.elapsedRealtime()
                    val tr = NativeEngine.transportState()
                    val lv = NativeEngine.levels()
                    // Poll heavier native diagnostics only every 300 ms instead of every frame.
                    if (now - lastSlowTelemetryMs >= 300L) {
                        lastSlowTelemetryMs = now
                        cachedOutputInfo = NativeEngine.outputInfo()
                        cachedAbCompDb = NativeEngine.abCompDb()
                        cachedCliff = NativeEngine.detectedCliff()
                    }
                    _telemetry.value = EngineTelemetry(
                        positionSec = tr.positionSec,
                        durationSec = tr.durationSec,
                        peakL = lv.peakL,
                        peakR = lv.peakR,
                        rmsL = lv.rmsL,
                        rmsR = lv.rmsR,
                        limiterGrDb = lv.limiterGrDb,
                        abCompDb = cachedAbCompDb,
                        detectedCliff = cachedCliff,
                        outputInfo = cachedOutputInfo
                    )
                    evaluateTuneGuard(now, lv.limiterGrDb)
                }
                delay(if (_isPlaying.value) 33L else 120L) // ~30 Hz playing, ~8 Hz paused
            }
        }
    }

    private fun evaluateTuneGuard(nowMs: Long, limiterGrDb: Float) {
        if (!settings.value.tuneGuardEnabled) {
            if (_guardHint.value != null) _guardHint.value = null
            return
        }
        val dsp = _dspParams.value
        val activeSlot = _eqSlots.value.getOrNull(_activeEqSlot.value)
        val freqs = activeSlot?.let { PresetStore.freqsForCount(it.bandCount).toList() } ?: emptyList()
        val gains = activeSlot?.gainsDb ?: emptyList()
        val roomMix = maxOf(
            if (dsp.reverbEnabled) dsp.reverbLevel else 0f,
            if (dsp.convolverEnabled) dsp.convolverWet * 100f else 0f
        )
        val spatialPct = maxOf(
            if (dsp.spatialSuiteEnabled) dsp.zSurround else 0f,
            if (dsp.spatialEnabled) (dsp.spatialWidth * 50f).coerceIn(0f, 100f) else 0f
        )
        val hint = tuneGuardEngine.evaluate(
            GuardInput(
                enhancementEnabled = dsp.enhancementEnabled && !dsp.bitPerfect,
                isPlaying = _isPlaying.value,
                eqEnabled = dsp.eqEnabled,
                eqBandsDb = gains,
                eqBandFreqsHz = freqs,
                powerEnabled = dsp.powerEnabled,
                powerAmountPct = dsp.powerAmount,
                powerBassDb = dsp.powerBassDb,
                crystalEnabled = dsp.crystalEnabled,
                crystalAmountPct = dsp.crystalAmount,
                spatialEnabled = dsp.spatialSuiteEnabled || dsp.spatialEnabled,
                spatialWidthPct = spatialPct,
                monoOutput = dsp.monoOutput,
                roomMixPct = roomMix,
                limiterGrDb = limiterGrDb,
                outputGain = _outputGain.value
            ),
            nowMs = nowMs
        )
        if (hint != _guardHint.value) _guardHint.value = hint
    }

    fun dismissGuardHint() {
        val cur = _guardHint.value ?: return
        tuneGuardEngine.dismiss(cur.rule, android.os.SystemClock.elapsedRealtime())
        _guardHint.value = null
    }

    fun applyGuardFix() {
        val cur = _guardHint.value ?: return
        val dsp = _dspParams.value
        when (cur.rule) {
            GuardRuleId.HEADROOM, GuardRuleId.LIMITER_OVERWORKED -> {
                if (dsp.powerEnabled) setParam(ParamId.POWER_AMOUNT, (dsp.powerAmount * 0.75f).coerceAtLeast(0f))
                if (dsp.crystalEnabled) setParam(ParamId.CRYSTAL_AMOUNT, (dsp.crystalAmount * 0.75f).coerceAtLeast(0f))
            }
            GuardRuleId.BASS_STACKING -> {
                if (dsp.powerEnabled) setParam(ParamId.POWER_BASS_DB, (dsp.powerBassDb * 0.75f).coerceAtLeast(0f))
                setParam(ParamId.POWER_AMOUNT, (dsp.powerAmount * 0.80f).coerceAtLeast(0f))
            }
            GuardRuleId.OVER_WIDENING -> {
                setParam(ParamId.Z_SURROUND, (dsp.zSurround * 0.75f).coerceAtLeast(0f))
                setParam(ParamId.CRYSTAL_AMOUNT, (dsp.crystalAmount * 0.75f).coerceAtLeast(0f))
            }
            GuardRuleId.MONO_CLASH -> {
                setParam(ParamId.SPATIAL_SUITE_ENABLED, 0f)
                setParam(ParamId.SPATIAL_ENABLED, 0f)
            }
            GuardRuleId.ROOM_SPATIAL_OVERLOAD -> {
                if (dsp.reverbEnabled) setParam(ParamId.REVERB_LEVEL, (dsp.reverbLevel * 0.75f).coerceAtLeast(0f))
                if (dsp.convolverEnabled) setParam(ParamId.CONVOLVER_WET, (dsp.convolverWet * 0.75f).coerceAtLeast(0f))
            }
            GuardRuleId.USELESS_EQ -> Unit
        }
        dismissGuardHint()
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
            limiterReleaseMs = svc.getParam(ParamId.LIMITER_RELEASE_MS),
            outputClass = svc.getParam(ParamId.OUTPUT_CLASS).toInt(),
            abBypassSignature = svc.getParam(ParamId.AB_BYPASS_SIGNATURE) >= 0.5f,
            abLoudnessMatch = svc.getParam(ParamId.AB_LOUDNESS_MATCH) >= 0.5f,
            powerEnabled = svc.getParam(ParamId.POWER_ENABLED) >= 0.5f,
            powerMode = svc.getParam(ParamId.POWER_MODE).toInt(),
            powerAmount = svc.getParam(ParamId.POWER_AMOUNT),
            powerContour = svc.getParam(ParamId.POWER_CONTOUR),
            powerDynamics = svc.getParam(ParamId.POWER_DYNAMICS),
            powerWarmth = svc.getParam(ParamId.POWER_WARMTH),
            powerWidth = svc.getParam(ParamId.POWER_WIDTH),
            powerPresenceDb = svc.getParam(ParamId.POWER_PRESENCE_DB),
            powerBassDb = svc.getParam(ParamId.POWER_BASS_DB),
            spatialSuiteEnabled = svc.getParam(ParamId.SPATIAL_SUITE_ENABLED) >= 0.5f,
            surroundVariant = svc.getParam(ParamId.SURROUND_VARIANT).toInt(),
            surroundDistance = svc.getParam(ParamId.SURROUND_DISTANCE),
            surroundRoom = svc.getParam(ParamId.SURROUND_ROOM),
            zBass = svc.getParam(ParamId.Z_BASS),
            zBassCutoffHz = svc.getParam(ParamId.Z_BASS_CUTOFF_HZ),
            zBassHarmBal = svc.getParam(ParamId.Z_BASS_HARM_BAL),
            zTreble = svc.getParam(ParamId.Z_TREBLE),
            zTrebleGuard = svc.getParam(ParamId.Z_TREBLE_GUARD),
            zSurround = svc.getParam(ParamId.Z_SURROUND),
            zBoost = svc.getParam(ParamId.Z_BOOST),
            crystalEnabled = svc.getParam(ParamId.CRYSTAL_ENABLED) >= 0.5f,
            crystalMode = svc.getParam(ParamId.CRYSTAL_MODE).toInt(),
            crystalAmount = svc.getParam(ParamId.CRYSTAL_AMOUNT),
            crystalAttack = svc.getParam(ParamId.CRYSTAL_ATTACK),
            crystalSustain = svc.getParam(ParamId.CRYSTAL_SUSTAIN),
            crystalAir = svc.getParam(ParamId.CRYSTAL_AIR),
            crystalExtension = svc.getParam(ParamId.CRYSTAL_EXTENSION),
            crystalDeharsh = svc.getParam(ParamId.CRYSTAL_DEHARSH),
            reverbEnabled = svc.getParam(ParamId.REVERB_ENABLED) >= 0.5f,
            reverbMode = svc.getParam(ParamId.REVERB_MODE).toInt(),
            reverbLevel = svc.getParam(ParamId.REVERB_LEVEL),
            reverbDepth = svc.getParam(ParamId.REVERB_DEPTH),
            agcEnabled = svc.getParam(ParamId.AGC_ENABLED) >= 0.5f,
            agcDepth = svc.getParam(ParamId.AGC_DEPTH),
            balance = svc.getParam(ParamId.BALANCE),
            monoOutput = svc.getParam(ParamId.MONO_OUTPUT) >= 0.5f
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
    fun toggleFavourite(track: Track) {
        val nextFav = !track.isFavourite
        // Optimistic ViewModel mirror updates UI before service round-trip completes.
        if (_currentTrack.value?.id == track.id) {
            _currentTrack.value = _currentTrack.value?.copy(isFavourite = nextFav)
        }
        _queue.value = _queue.value.map { if (it.id == track.id) it.copy(isFavourite = nextFav) else it }
        service?.toggleFavourite(track)
    }

    fun toggleReaction(trackId: Long) {
        val prev = _reactedTrackIds.value
        val next = if (trackId in prev) prev - trackId else prev + trackId
        _reactedTrackIds.value = next
        viewModelScope.launch {
            try {
                presetStore.setReactedTrackIds(next)
            } catch (_: Exception) {
                _reactedTrackIds.value = prev
            }
        }
    }

    fun rescanLibrary() = service?.triggerRescan()
    fun clearError() = service?.clearError()

    // DSP & Presets
    fun setParam(param: ParamId, value: Float) {
        service?.setParam(param, value)
        if (param == ParamId.ENHANCEMENT_ENABLED || param == ParamId.OUTPUT_CLASS || param == ParamId.POWER_MODE || param == ParamId.CRYSTAL_MODE) {
            refreshDspSnapshot()
        } else {
            patchDspSnapshot(param, value)
        }
    }

    private fun patchDspSnapshot(param: ParamId, value: Float) {
        val b = value >= 0.5f
        val cur = _dspParams.value
        _dspParams.value = when (param) {
            ParamId.BIT_PERFECT_MODE -> cur.copy(bitPerfect = b)
            ParamId.CLARITY_ENABLED -> cur.copy(clarityEnabled = b)
            ParamId.CLARITY_PROCESS -> cur.copy(clarityProcess = value)
            ParamId.CLARITY_AMOUNT -> cur.copy(clarityAmount = value)
            ParamId.CLARITY_LOW_DELAY_MS -> cur.copy(clarityLowDelayMs = value)
            ParamId.SUB_BASS_ENABLED -> cur.copy(subBassEnabled = b)
            ParamId.SUB_BASS_MIX -> cur.copy(subBassMix = value)
            ParamId.SUB_BASS_INPUT_HZ -> cur.copy(subBassInputHz = value)
            ParamId.SUB_BASS_OUTPUT_HZ -> cur.copy(subBassOutputHz = value)
            ParamId.SPATIAL_ENABLED -> cur.copy(spatialEnabled = b)
            ParamId.SPATIAL_WIDTH -> cur.copy(spatialWidth = value)
            ParamId.SPATIAL_CROSSFEED -> cur.copy(spatialCrossfeed = value)
            ParamId.SPATIAL_DISTANCE -> cur.copy(spatialDistance = value)
            ParamId.EQ_ENABLED -> cur.copy(eqEnabled = b)
            ParamId.EQ_PREAMP_DB -> cur.copy(eqPreampDb = value)
            ParamId.EQ_AUTO_PREAMP -> cur.copy(eqAutoPreamp = b)
            ParamId.DYNAMICS_ENABLED -> cur.copy(dynamicsEnabled = b)
            ParamId.DYNAMICS_AMOUNT -> cur.copy(dynamicsAmount = value)
            ParamId.DYNAMICS_LOW_DB -> cur.copy(dynamicsLowDb = value)
            ParamId.DYNAMICS_MID_DB -> cur.copy(dynamicsMidDb = value)
            ParamId.DYNAMICS_HIGH_DB -> cur.copy(dynamicsHighDb = value)
            ParamId.DYNAMICS_SPEED -> cur.copy(dynamicsSpeed = value)
            ParamId.DYNAMICS_SOLO -> cur.copy(dynamicsSolo = value.toInt())
            ParamId.CONVOLVER_ENABLED -> cur.copy(convolverEnabled = b)
            ParamId.CONVOLVER_WET -> cur.copy(convolverWet = value)
            ParamId.CONVOLVER_PRE_DELAY_MS -> cur.copy(convolverPreDelayMs = value)
            ParamId.LIMITER_ENABLED -> cur.copy(limiterEnabled = b)
            ParamId.LIMITER_CEILING_DB -> cur.copy(limiterCeilingDb = value)
            ParamId.LIMITER_RELEASE_MS -> cur.copy(limiterReleaseMs = value)
            ParamId.AB_BYPASS_SIGNATURE -> cur.copy(abBypassSignature = b)
            ParamId.AB_LOUDNESS_MATCH -> cur.copy(abLoudnessMatch = b)
            ParamId.POWER_ENABLED -> cur.copy(powerEnabled = b)
            ParamId.POWER_AMOUNT -> cur.copy(powerAmount = value)
            ParamId.POWER_CONTOUR -> cur.copy(powerContour = value)
            ParamId.POWER_DYNAMICS -> cur.copy(powerDynamics = value)
            ParamId.POWER_WARMTH -> cur.copy(powerWarmth = value)
            ParamId.POWER_WIDTH -> cur.copy(powerWidth = value)
            ParamId.POWER_PRESENCE_DB -> cur.copy(powerPresenceDb = value)
            ParamId.POWER_BASS_DB -> cur.copy(powerBassDb = value)
            ParamId.SPATIAL_SUITE_ENABLED -> cur.copy(spatialSuiteEnabled = b)
            ParamId.SURROUND_VARIANT -> cur.copy(surroundVariant = value.toInt())
            ParamId.SURROUND_DISTANCE -> cur.copy(surroundDistance = value)
            ParamId.SURROUND_ROOM -> cur.copy(surroundRoom = value)
            ParamId.Z_BASS -> cur.copy(zBass = value)
            ParamId.Z_BASS_CUTOFF_HZ -> cur.copy(zBassCutoffHz = value)
            ParamId.Z_BASS_HARM_BAL -> cur.copy(zBassHarmBal = value)
            ParamId.Z_TREBLE -> cur.copy(zTreble = value)
            ParamId.Z_TREBLE_GUARD -> cur.copy(zTrebleGuard = value)
            ParamId.Z_SURROUND -> cur.copy(zSurround = value)
            ParamId.Z_BOOST -> cur.copy(zBoost = value)
            ParamId.CRYSTAL_ENABLED -> cur.copy(crystalEnabled = b)
            ParamId.CRYSTAL_AMOUNT -> cur.copy(crystalAmount = value)
            ParamId.CRYSTAL_ATTACK -> cur.copy(crystalAttack = value)
            ParamId.CRYSTAL_SUSTAIN -> cur.copy(crystalSustain = value)
            ParamId.CRYSTAL_AIR -> cur.copy(crystalAir = value)
            ParamId.CRYSTAL_EXTENSION -> cur.copy(crystalExtension = value)
            ParamId.CRYSTAL_DEHARSH -> cur.copy(crystalDeharsh = value)
            ParamId.REVERB_ENABLED -> cur.copy(reverbEnabled = b)
            ParamId.REVERB_MODE -> cur.copy(reverbMode = value.toInt())
            ParamId.REVERB_LEVEL -> cur.copy(reverbLevel = value)
            ParamId.REVERB_DEPTH -> cur.copy(reverbDepth = value)
            ParamId.AGC_ENABLED -> cur.copy(agcEnabled = b)
            ParamId.AGC_DEPTH -> cur.copy(agcDepth = value)
            ParamId.BALANCE -> cur.copy(balance = value)
            ParamId.MONO_OUTPUT -> cur.copy(monoOutput = b)
            else -> cur
        }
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

    // Batch S Signature & EQ Slot actions
    fun applySignaturePreset(outputClass: OutputClass = _activeOutputClass.value) {
        service?.applySignaturePreset(outputClass)
        refreshDspSnapshot()
    }

    fun setOutputClass(outputClass: OutputClass) {
        service?.setOutputClass(outputClass)
        refreshDspSnapshot()
    }

    fun toggleAbBypass() {
        service?.toggleAbBypass()
        refreshDspSnapshot()
    }

    fun selectEqSlot(slotIndex: Int) {
        service?.selectEqSlot(slotIndex)
        refreshDspSnapshot()
    }

    fun setEqSlotLayout(bandCount: Int) {
        service?.setEqSlotLayout(bandCount)
        refreshDspSnapshot()
    }

    fun setEqSlotX2(enabled: Boolean) {
        service?.setEqSlotX2(enabled)
        refreshDspSnapshot()
    }

    fun applyAuthoredEqPreset(presetIndex: Int) {
        service?.applyAuthoredEqPreset(presetIndex)
        refreshDspSnapshot()
    }

    fun setEqSlotBand(bandIndex: Int, gainDb: Float) {
        service?.setEqSlotBand(bandIndex, gainDb)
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

    fun resetAllSettings() {
        viewModelScope.launch { presetStore.resetAllSettingsKeepLibrary() }
    }

    fun setPresetForOutput(output: AudioOutputType, presetId: String) {
        viewModelScope.launch { presetStore.setPresetForOutput(output, presetId) }
    }

    fun readBassPulse(): Float {
        if (service == null || !_isPlaying.value) return 0f
        val n = NativeEngine.getAnalyzer(pulseBins)
        if (n <= 0) return 0f
        var sum = 0f
        val count = minOf(4, n)
        for (i in 0 until count) sum += pulseBins[i]
        val avg = sum / count
        return if (avg < 0f) ((avg + 60f) / 60f).coerceIn(0f, 1f) else avg.coerceIn(0f, 1f)
    }

    fun stopAndQuit(activity: android.app.Activity) {
        val svc = service
        if (svc != null && _isPlaying.value) {
            svc.togglePlayPause()
        }
        val ctx = getApplication<Application>()
        if (bound) {
            runCatching { ctx.unbindService(connection) }
            bound = false
        }
        runCatching { ctx.stopService(Intent(ctx, PlaybackService::class.java)) }
        activity.finishAndRemoveTask()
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
