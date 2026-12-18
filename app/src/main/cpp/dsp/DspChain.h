#pragma once
// Fixed-order Saturn DSP signal chain:
//   1. Input Gain & ReplayGain
//   2. Clarity (phase alignment + harmonic exciter)
//   3. Sub Bass (octave-down sub-harmonic synth)
//   4. Spatial (M/S width + ITD crossfeed)
//   5. 20-Band Parametric EQ (64-bit double biquads)
//   6. Dynamics (3-band LR4 compander)
//   7. Convolver (partitioned FFT reverb)
//   8. Lookahead Limiter (true-peak brickwall, always last)
//   + Smoothed Output Gain

#include <atomic>

#include "ClarityDsp.h"
#include "ConvolverDsp.h"
#include "DynamicsDsp.h"
#include "LookaheadLimiter.h"
#include "ParametricEq.h"
#include "Smoothed.h"
#include "SpatialDsp.h"
#include "SubBassDsp.h"

namespace saturn {

class ParamStore;

class DspChain {
public:
    void prepare(double sampleRate, int maxFrames);
    void reset();

    // Sync targets from ParamStore (once per block) and process in-place stereo float32.
    void applyParams(const ParamStore& params);
    void process(float* interleavedStereo, int frames);

    // ReplayGain linear multiplier for the currently playing track (set by PlayerCore).
    void setReplayGainLinear(float gain);

    // Total processing latency in frames (accounts for active limiter + convolver).
    int totalLatencySamples() const;

    // Direct module access for EQ bands, IR loader, and meters.
    ClarityDsp& clarity() { return mClarity; }
    SubBassDsp& subBass() { return mSubBass; }
    SpatialDsp& spatial() { return mSpatial; }
    ParametricEq& eq() { return mEq; }
    DynamicsDsp& dynamics() { return mDynamics; }
    ConvolverDsp& convolver() { return mConvolver; }
    LookaheadLimiter& limiter() { return mLimiter; }

    const LookaheadLimiter& limiter() const { return mLimiter; }
    const ParametricEq& eq() const { return mEq; }
    const ConvolverDsp& convolver() const { return mConvolver; }

private:
    ClarityDsp mClarity;
    SubBassDsp mSubBass;
    SpatialDsp mSpatial;
    ParametricEq mEq;
    DynamicsDsp mDynamics;
    ConvolverDsp mConvolver;
    LookaheadLimiter mLimiter;

    std::atomic<float> mReplayGainLinear{1.0f};
    std::atomic<float> mOutputGainTarget{0.2f};
    std::atomic<bool> mBitPerfectBypass{false};

    LinearSmoothed mReplayGainSmooth;
    LinearSmoothed mOutputGainSmooth;
    double mSampleRate = 48000.0;
};

}  // namespace saturn
