#pragma once
// Lock-free tap for real-time spectrum analyzer (FFT runs on UI thread!) and L/R peak/RMS meters.
// pushStereo() is safe on the real-time audio callback (no locks, no allocs, no FFT).

#include <atomic>
#include <vector>

#include "Fft.h"
#include "SpscRingBuffer.h"

namespace saturn {

struct AnalyzerLevels {
    float peakL = 0.0f;
    float peakR = 0.0f;
    float rmsL = 0.0f;
    float rmsR = 0.0f;
    float limiterGrDb = 0.0f;
};

class AnalyzerTap {
public:
    static constexpr int kFftSize = 2048;
    static constexpr int kBins = kFftSize / 2 + 1;

    AnalyzerTap();

    void prepare(double sampleRate);
    void reset();

    // Real-time audio thread: push mono-averaged samples and update peak/RMS meters.
    void pushStereo(const float* interleavedStereo, int frames, float limiterGrDb);

    // UI thread: compute log-spaced magnitude spectrum in dBFS (clamped -90..0 dB).
    // Returns number of output bins written.
    int computeSpectrumDb(float* outBins, int numBins);

    // UI thread: read and decay peak/RMS levels.
    AnalyzerLevels readLevels();

private:
    double mSampleRate = 48000.0;
    SpscRingBuffer<float> mMonoRing;
    std::vector<float> mRingWindow;  // UI thread rolling window of kFftSize samples
    std::vector<float> mHann;
    std::vector<float> mWindowed;
    std::vector<float> mSpecRe;
    std::vector<float> mSpecIm;
    std::vector<float> mSmoothBins;
    Fft mFft;

    std::atomic<float> mPeakL{0.0f};
    std::atomic<float> mPeakR{0.0f};
    std::atomic<float> mRmsL{0.0f};
    std::atomic<float> mRmsR{0.0f};
    std::atomic<float> mLimiterGrDb{0.0f};
};

}  // namespace saturn
