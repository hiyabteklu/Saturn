package com.saturn.player

/**
 * Thin JNI wrapper around the C++ Saturn audio engine.
 * Keep ParamId ordinal order strictly synchronized with SATURN_PARAM_LIST in engine/ParamStore.h.
 */
object NativeEngine {
    init {
        System.loadLibrary("saturn_engine")
    }

    const val SOURCE_SINE = 0
    const val SOURCE_PLAYER = 1

    const val STATE_STOPPED = 0
    const val STATE_PLAYING = 1
    const val STATE_PAUSED = 2

    const val BIQUAD_BYPASS = 0
    const val BIQUAD_PEAKING = 1
    const val BIQUAD_LOW_SHELF = 2
    const val BIQUAD_HIGH_SHELF = 3
    const val BIQUAD_LOW_PASS = 4
    const val BIQUAD_HIGH_PASS = 5
    const val BIQUAD_NOTCH = 6
    const val BIQUAD_BAND_PASS = 7
    const val BIQUAD_ALL_PASS = 8

    // Exact ordinal match to SATURN_PARAM_LIST in app/src/main/cpp/engine/ParamStore.h
    enum class ParamId(val id: Int) {
        ENHANCEMENT_ENABLED(0),
        BIT_PERFECT_MODE(1),
        OUTPUT_GAIN(2),
        REPLAY_GAIN_MODE(3),
        REPLAY_GAIN_PREAMP_DB(4),
        REPLAY_GAIN_FALLBACK_DB(5),
        REPLAY_GAIN_PREVENT_CLIP(6),
        CROSSFADE_SECONDS(7),
        PLAYBACK_SPEED(8),
        CLARITY_ENABLED(9),
        CLARITY_PROCESS(10),
        CLARITY_AMOUNT(11),
        CLARITY_LOW_DELAY_MS(12),
        SUB_BASS_ENABLED(13),
        SUB_BASS_MIX(14),
        SUB_BASS_INPUT_HZ(15),
        SUB_BASS_OUTPUT_HZ(16),
        SPATIAL_ENABLED(17),
        SPATIAL_WIDTH(18),
        SPATIAL_CROSSFEED(19),
        SPATIAL_DISTANCE(20),
        EQ_ENABLED(21),
        EQ_PREAMP_DB(22),
        EQ_AUTO_PREAMP(23),
        EQ_MAX_GAIN_DB(24),
        DYNAMICS_ENABLED(25),
        DYNAMICS_AMOUNT(26),
        DYNAMICS_LOW_DB(27),
        DYNAMICS_MID_DB(28),
        DYNAMICS_HIGH_DB(29),
        DYNAMICS_SPEED(30),
        DYNAMICS_SOLO(31),
        CONVOLVER_ENABLED(32),
        CONVOLVER_WET(33),
        CONVOLVER_PRE_DELAY_MS(34),
        LIMITER_ENABLED(35),
        LIMITER_CEILING_DB(36),
        LIMITER_RELEASE_MS(37),
        OUTPUT_CLASS(38),
        AB_BYPASS_SIGNATURE(39),
        AB_LOUDNESS_MATCH(40),
        POWER_ENABLED(41),
        POWER_MODE(42),
        POWER_AMOUNT(43),
        POWER_CONTOUR(44),
        POWER_DYNAMICS(45),
        POWER_WARMTH(46),
        POWER_WIDTH(47),
        POWER_PRESENCE_DB(48),
        POWER_BASS_DB(49),
        SPATIAL_SUITE_ENABLED(50),
        SURROUND_VARIANT(51),
        SURROUND_DISTANCE(52),
        SURROUND_ROOM(53),
        Z_BASS(54),
        Z_BASS_CUTOFF_HZ(55),
        Z_BASS_HARM_BAL(56),
        Z_TREBLE(57),
        Z_TREBLE_GUARD(58),
        Z_SURROUND(59),
        Z_BOOST(60),
        CRYSTAL_ENABLED(61),
        CRYSTAL_MODE(62),
        CRYSTAL_AMOUNT(63),
        CRYSTAL_ATTACK(64),
        CRYSTAL_SUSTAIN(65),
        CRYSTAL_AIR(66),
        CRYSTAL_EXTENSION(67),
        CRYSTAL_DEHARSH(68),
        REVERB_ENABLED(69),
        REVERB_MODE(70),
        REVERB_LEVEL(71),
        REVERB_DEPTH(72),
        AGC_ENABLED(73),
        AGC_DEPTH(74),
        BALANCE(75),
        MONO_OUTPUT(76)
    }

    data class Levels(
        val peakL: Float,
        val peakR: Float,
        val rmsL: Float,
        val rmsR: Float,
        val limiterGrDb: Float
    )

    data class TransportState(
        val state: Int,
        val positionSec: Double,
        val durationSec: Double,
        val trackTransitions: Int,
        val ended: Boolean
    )

    data class OutputInfo(
        val sampleRate: Int,
        val framesPerBurst: Int,
        val bufferSizeFrames: Int,
        val exclusive: Boolean,
        val xruns: Int,
        val ringUnderruns: Int,
        val latencyFrames: Int,
        val perfLoad: Float,
        val ringFillRatio: Float = 0f
    )

    private val levelsBuf = FloatArray(5)
    private val transportBuf = DoubleArray(5)
    private val outputBuf = FloatArray(9)

    // Lifecycle & Tone test
    fun create() = nativeCreate()
    fun destroy() = nativeDestroy()
    fun start(): Boolean = nativeStart()
    fun stop() = nativeStop()
    fun setSource(source: Int) = nativeSetSource(source)
    fun setSineHz(hz: Float) = nativeSetSineHz(hz)
    fun setGain(gain: Float) = nativeSetGain(gain)

    // Track loading & transport
    fun loadTrackPath(path: String): Boolean = nativeLoadTrackPath(path)
    fun loadTrackFd(fd: Int, offset: Long = 0L, length: Long = -1L, hintExt: String = ""): Boolean =
        nativeLoadTrackFd(fd, offset, length, hintExt)
    fun preloadNextFd(fd: Int, offset: Long = 0L, length: Long = -1L, hintExt: String = ""): Boolean =
        nativePreloadNextFd(fd, offset, length, hintExt)
    fun clearNextTrack() = nativeClearNextTrack()
    fun play() = nativePlay()
    fun pause() = nativePause()
    fun seek(seconds: Double) = nativeSeek(seconds)
    fun setABLoop(startSec: Double, endSec: Double) = nativeSetABLoop(startSec, endSec)

    fun transportState(): TransportState {
        nativeGetTransportState(transportBuf)
        return TransportState(
            state = transportBuf[0].toInt(),
            positionSec = transportBuf[1],
            durationSec = transportBuf[2],
            trackTransitions = transportBuf[3].toInt(),
            ended = transportBuf[4] >= 0.5
        )
    }

    // Params & presets
    fun setParam(param: ParamId, value: Float) = nativeSetParam(param.id, value)
    fun getParam(param: ParamId): Float = nativeGetParam(param.id)
    fun setParamRaw(id: Int, value: Float) = nativeSetParam(id, value)
    fun paramCount(): Int = nativeGetParamCount()
    fun paramName(id: Int): String = nativeGetParamName(id)
    fun exportPresetJson(): String = nativeExportPresetJson()
    fun importPresetJson(json: String): Boolean = nativeImportPresetJson(json)

    // EQ
    fun setEqBand(index: Int, type: Int, freqHz: Float, gainDb: Float, q: Float, enabled: Boolean = true) =
        nativeSetEqBand(index, type, freqHz, gainDb, q, enabled)
    fun setGraphicBand(index10: Int, gainDb: Float) = nativeSetGraphicBand(index10, gainDb)
    fun resetEqFlat() = nativeResetEqFlat()
    fun eqCurve(freqsHz: FloatArray, outDb: FloatArray) = nativeGetEqCurve(freqsHz, outDb)

    // Convolver
    fun loadConvolverIrFd(fd: Int, offset: Long = 0L, length: Long = -1L) =
        nativeLoadConvolverIrFd(fd, offset, length)
    fun clearConvolverIr() = nativeClearConvolverIr()
    fun hasConvolverIr(): Boolean = nativeHasConvolverIr()

    // Analyzer & Telemetry
    fun getAnalyzer(outBins: FloatArray): Int = nativeGetAnalyzer(outBins)
    fun levels(): Levels {
        nativeGetLevels(levelsBuf)
        return Levels(levelsBuf[0], levelsBuf[1], levelsBuf[2], levelsBuf[3], levelsBuf[4])
    }
    fun sampleRate(): Int = nativeGetSampleRate()
    fun audioSessionId(): Int = nativeGetAudioSessionId()
    fun xruns(): Int = nativeGetXruns()
    fun outputInfo(): OutputInfo {
        nativeGetOutputInfo(outputBuf)
        return OutputInfo(
            sampleRate = outputBuf[0].toInt(),
            framesPerBurst = outputBuf[1].toInt(),
            bufferSizeFrames = outputBuf[2].toInt(),
            exclusive = outputBuf[3].toInt() == 0,
            xruns = outputBuf[4].toInt(),
            ringUnderruns = outputBuf[5].toInt(),
            latencyFrames = outputBuf[6].toInt(),
            perfLoad = outputBuf[7],
            ringFillRatio = outputBuf[8]
        )
    }
    fun trackInfoJson(): String = nativeGetTrackInfoJson()

    // Signature Sound & Authored EQ Presets
    fun applySignaturePreset(outputClass: Int) = nativeApplySignaturePreset(outputClass)
    fun abCompDb(): Float = nativeGetAbCompDb()
    fun detectedCliff(): Float = nativeGetDetectedCliff()
    fun eqPresetCount(): Int = nativeGetEqPresetCount()
    fun eqPresetName(index: Int): String = nativeGetEqPresetName(index)
    fun applyEqPreset(index: Int) = nativeApplyEqPreset(index)

    // JNI externals (must match jni_bridge.cpp signatures verbatim)
    private external fun nativeCreate()
    private external fun nativeDestroy()
    private external fun nativeStart(): Boolean
    private external fun nativeStop()
    private external fun nativeSetSource(source: Int)
    private external fun nativeSetSineHz(hz: Float)
    private external fun nativeSetGain(gain: Float)

    private external fun nativeLoadTrackPath(path: String): Boolean
    private external fun nativeLoadTrackFd(fd: Int, offset: Long, length: Long, hintExt: String): Boolean
    private external fun nativePreloadNextFd(fd: Int, offset: Long, length: Long, hintExt: String): Boolean
    private external fun nativeClearNextTrack()
    private external fun nativePlay()
    private external fun nativePause()
    private external fun nativeSeek(seconds: Double)
    private external fun nativeSetABLoop(startSec: Double, endSec: Double)
    private external fun nativeGetTransportState(out5: DoubleArray)

    private external fun nativeSetParam(id: Int, value: Float)
    private external fun nativeGetParam(id: Int): Float
    private external fun nativeGetParamCount(): Int
    private external fun nativeGetParamName(id: Int): String
    private external fun nativeExportPresetJson(): String
    private external fun nativeImportPresetJson(json: String): Boolean

    private external fun nativeSetEqBand(index: Int, type: Int, freqHz: Float, gainDb: Float, q: Float, enabled: Boolean)
    private external fun nativeSetGraphicBand(index10: Int, gainDb: Float)
    private external fun nativeResetEqFlat()
    private external fun nativeGetEqCurve(freqsHz: FloatArray, outDb: FloatArray)

    private external fun nativeLoadConvolverIrFd(fd: Int, offset: Long, length: Long)
    private external fun nativeClearConvolverIr()
    private external fun nativeHasConvolverIr(): Boolean

    private external fun nativeGetAnalyzer(outBins: FloatArray): Int
    private external fun nativeGetLevels(out5: FloatArray)
    private external fun nativeGetSampleRate(): Int
    private external fun nativeGetAudioSessionId(): Int
    private external fun nativeGetXruns(): Int
    private external fun nativeGetOutputInfo(out8: FloatArray)
    private external fun nativeGetTrackInfoJson(): String

    private external fun nativeApplySignaturePreset(outputClass: Int)
    private external fun nativeGetAbCompDb(): Float
    private external fun nativeGetDetectedCliff(): Float
    private external fun nativeGetEqPresetCount(): Int
    private external fun nativeGetEqPresetName(index: Int): String
    private external fun nativeApplyEqPreset(index: Int)
}
