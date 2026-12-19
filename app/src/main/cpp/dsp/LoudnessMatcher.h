#pragma once
// Real-time K-weighted short-term loudness estimator for loudness-matched A/B testing
// (docs/SIGNATURE_SOUND.md §1.1). Zero allocations on the audio thread.

#include <atomic>
#include <algorithm>
#include <cmath>

#include "Biquad.h"

namespace saturn {

class LoudnessMatcher {
public:
    void prepare(double sampleRate) {
        mSampleRate = sampleRate > 1.0 ? sampleRate : 48000.0;
        // Simplified BS.1770 K-weighting: high-shelf +4 dB @ 1682 Hz + high-pass @ 38 Hz
        mPreShelf.configure(BiquadType::HighShelf, mSampleRate, 1682.0, 0.707, 4.0, true);
        mPreHp.configure(BiquadType::HighPass, mSampleRate, 38.0, 0.5, 0.0, true);
        mPostShelf.configure(BiquadType::HighShelf, mSampleRate, 1682.0, 0.707, 4.0, true);
        mPostHp.configure(BiquadType::HighPass, mSampleRate, 38.0, 0.5, 0.0, true);

        // ~400 ms RMS integration window
        mAlpha = 1.0 - std::exp(-1.0 / (0.400 * mSampleRate));
        reset();
    }

    void reset() {
        mPreShelf.reset();
        mPreHp.reset();
        mPostShelf.reset();
        mPostHp.reset();
        mPreMs = 1e-8;
        mPostMs = 1e-8;
        mCompGainDb.store(0.0f, std::memory_order_relaxed);
    }

    inline void feedPre(float l, float r) {
        double dl = l, dr = r;
        mPreShelf.processSampleStereo(dl, dr);
        mPreHp.processSampleStereo(dl, dr);
        const double e = 0.5 * (dl * dl + dr * dr);
        mPreMs += mAlpha * (e - mPreMs);
    }

    inline void feedPost(float l, float r) {
        double dl = l, dr = r;
        mPostShelf.processSampleStereo(dl, dr);
        mPostHp.processSampleStereo(dl, dr);
        const double e = 0.5 * (dl * dl + dr * dr);
        mPostMs += mAlpha * (e - mPostMs);
    }

    void updateEstimate() {
        if (mPreMs < 1e-7 || mPostMs < 1e-7) return;
        const double preDb = -0.691 + 10.0 * std::log10(mPreMs);
        const double postDb = -0.691 + 10.0 * std::log10(mPostMs);
        const double diffDb = std::clamp(preDb - postDb, -12.0, 12.0);
        mCompGainDb.store(static_cast<float>(diffDb), std::memory_order_relaxed);
        mPreLufs.store(static_cast<float>(preDb), std::memory_order_relaxed);
        mPostLufs.store(static_cast<float>(postDb), std::memory_order_relaxed);
    }

    float compensationGainDb() const { return mCompGainDb.load(std::memory_order_relaxed); }
    float compensationLinear() const { return std::pow(10.0f, compensationGainDb() * 0.05f); }
    float preLufs() const { return mPreLufs.load(std::memory_order_relaxed); }
    float postLufs() const { return mPostLufs.load(std::memory_order_relaxed); }

private:
    double mSampleRate = 48000.0;
    double mAlpha = 0.0001;
    double mPreMs = 1e-8;
    double mPostMs = 1e-8;
    Biquad mPreShelf, mPreHp, mPostShelf, mPostHp;
    std::atomic<float> mCompGainDb{0.0f};
    std::atomic<float> mPreLufs{-70.0f};
    std::atomic<float> mPostLufs{-70.0f};
};

}  // namespace saturn
