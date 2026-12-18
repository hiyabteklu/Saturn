#pragma once
// Common interface and real-time safety helpers for all Saturn DSP modules.
// Audio thread contract: no allocations, locks, logging, JNI, or file I/O.

#include <atomic>
#include <cmath>
#include <cstdint>
#include <cstring>

namespace saturn {

// Enable Flush-To-Zero / Denormals-Are-Zero on the current audio thread.
inline void enableFlushToZero() {
#if defined(__aarch64__) || defined(__arm64__)
    uint64_t fpcr = 0;
    __asm__ __volatile__("mrs %0, fpcr" : "=r"(fpcr));
    fpcr |= (1ULL << 24);  // FZ bit
    __asm__ __volatile__("msr fpcr, %0" : : "r"(fpcr));
#elif defined(__x86_64__) || defined(_M_X64)
    uint32_t mxcsr = 0;
    __asm__ __volatile__("stmxcsr %0" : "=m"(mxcsr));
    mxcsr |= (1u << 15) | (1u << 6);  // FTZ | DAZ
    __asm__ __volatile__("ldmxcsr %0" : : "m"(mxcsr));
#endif
}

// Tiny helper to flush scalar denormals on platforms without hardware FTZ/DAZ.
inline double flushDenormal(double v) {
    return (std::fabs(v) < 1e-24) ? 0.0 : v;
}

inline float flushDenormalF(float v) {
    return (std::fabs(v) < 1e-20f) ? 0.0f : v;
}

// Check and zero block if any NaN or Inf sample is found. Returns true if clean.
inline bool sanitizeStereoBlock(float* interleavedStereo, int frames) {
    const int n = frames * 2;
    for (int i = 0; i < n; ++i) {
        if (!std::isfinite(interleavedStereo[i])) {
            std::memset(interleavedStereo, 0, static_cast<size_t>(n) * sizeof(float));
            return false;
        }
    }
    return true;
}

inline float dbToLinear(float db) {
    return std::pow(10.0f, db * 0.05f);
}

inline double dbToLinearD(double db) {
    return std::pow(10.0, db * 0.05);
}

inline float linearToDb(float lin) {
    const float safe = lin < 1e-10f ? 1e-10f : lin;
    return 20.0f * std::log10(safe);
}

inline double linearToDbD(double lin) {
    const double safe = lin < 1e-12 ? 1e-12 : lin;
    return 20.0 * std::log10(safe);
}

class DspModule {
public:
    virtual ~DspModule() = default;

    // Called off the audio thread (or before playback) to allocate all buffers.
    virtual void prepare(double sampleRate, int maxFrames) = 0;

    // Real-time in-place processing on interleaved float32 stereo (frames * 2 floats).
    virtual void process(float* interleavedStereo, int frames) = 0;

    // Clear internal filter/delay state without reallocating.
    virtual void reset() = 0;

    // Toggle bypass; modules crossfade smoothly when changing at runtime.
    virtual void setBypass(bool bypass) { mBypassed.store(bypass, std::memory_order_relaxed); }
    virtual bool isBypassed() const { return mBypassed.load(std::memory_order_relaxed); }

    // Processing latency in frames when active (0 when fully bypassed).
    virtual int latencySamples() const { return 0; }

    virtual const char* name() const = 0;

protected:
    std::atomic<bool> mBypassed{false};
    double mSampleRate = 48000.0;
    int mMaxFrames = 512;
};

}  // namespace saturn
