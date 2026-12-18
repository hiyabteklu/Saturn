#pragma once
// SubBassDsp: Sub-harmonic octave-down synthesizer using a hysteresis zero-crossing
// flip-flop divider driven by LP-filtered bass (40-150 Hz), envelope-tracked to
// source bass (zero rumble on silence), smoothed with LP output (25-70 Hz),
// heavily compressed, and blended back smoothly. Bypass-transparent.

#include <atomic>
#include <vector>

#include "Biquad.h"
#include "DspModule.h"
#include "Smoothed.h"

namespace saturn {

class SubBassDsp : public DspModule {
public:
    void prepare(double sampleRate, int maxFrames) override;
    void process(float* interleavedStereo, int frames) override;
    void reset() override;
    const char* name() const override { return "SubBassDsp"; }

    // Wet blend mix (0.0 .. 1.0, default 0.30).
    void setMix(float mix);
    float mix() const { return mMix.load(std::memory_order_relaxed); }

    // Input LP detection cutoff in Hz (40..150, default 90).
    void setInputCutoffHz(float hz);
    float inputCutoffHz() const { return mInputCutoffHz.load(std::memory_order_relaxed); }

    // Output LP smoothing cutoff in Hz (25..70, default 55).
    // Lower (~30 Hz) for headphones, higher (~60 Hz) for small speakers.
    void setOutputCutoffHz(float hz);
    float outputCutoffHz() const { return mOutputCutoffHz.load(std::memory_order_relaxed); }

private:
    void updateFilters(bool immediate);
    void processChunk(float* buf, int frames);

    std::atomic<float> mMix{0.30f};
    std::atomic<float> mInputCutoffHz{90.0f};
    std::atomic<float> mOutputCutoffHz{55.0f};
    float mLastInCutoff = -1.0f;
    float mLastOutCutoff = -1.0f;

    Biquad mInLp1, mInLp2;     // 4th-order LP on mono bass sum
    Biquad mOutLp1, mOutLp2;   // 4th-order LP smoothing octave square wave into sub sine
    Biquad mOutHp;             // 18 Hz DC/infra-sonic guard

    // Zero-crossing flip-flop state
    bool mPrevPos = false;
    double mFlipFlop = 1.0;

    // Envelope follower tracking input bass energy
    double mEnvAttackCoeff = 0.01;
    double mEnvReleaseCoeff = 0.001;
    double mBassEnv = 0.0;

    LinearSmoothed mMixSmooth;
    BypassFader mBypassFader;
    std::vector<float> mDryBuf;
};

}  // namespace saturn
