package com.saturn.player

/** Thin JNI wrapper around the C++ engine. Keep logic in C++, not here. */
object NativeEngine {
    init {
        System.loadLibrary("saturn_engine")
    }

    fun create() = nativeCreate()
    fun destroy() = nativeDestroy()
    fun start(): Boolean = nativeStart()
    fun stop() = nativeStop()
    fun setSineHz(hz: Float) = nativeSetSineHz(hz)
    fun setGain(gain: Float) = nativeSetGain(gain)
    fun sampleRate(): Int = nativeGetSampleRate()
    fun xruns(): Int = nativeGetXruns()

    private external fun nativeCreate()
    private external fun nativeDestroy()
    private external fun nativeStart(): Boolean
    private external fun nativeStop()
    private external fun nativeSetSineHz(hz: Float)
    private external fun nativeSetGain(gain: Float)
    private external fun nativeGetSampleRate(): Int
    private external fun nativeGetXruns(): Int
}
