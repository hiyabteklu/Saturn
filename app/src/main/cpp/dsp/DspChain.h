#pragma once
// Fixed-order Saturn DSP signal chain:
//   1. Input Gain & ReplayGain
//   2. Legacy Clarity, SubBass, Spatial (kept for full preset compatibility)
//   3. Signature Engines (docs/SIGNATURE_SOUND.md):
//      a. Saturn Crystal (transient restorer + harmonic exciter + Crystal+ cliff extension)
//      b. Saturn Spatial Suite (Z-Bass, Z-Surround, Z-Treble, Z-Boost)
//      c. Saturn Power (device correction, dynamic contour, 4-band dynamics, warmth, width)
//   4. 20-Band Parametric EQ (64-bit double biquads)
//   5. Dynamics (3-band LR4 compander) & AGC leveller
//   6. Convolver (partitioned FFT reverb) & ReverbDsp (8-line Hadamard FDN)
//   7. Loudness-matched A/B compensation, Balance, Mono sum, Output Gain
//   8. Lookahead Limiter (true-peak brickwall, always last)

#include <atomic>
#include <vector>

#include "AgcDsp.h"
#include "ClarityDsp.h"
#include "ConvolverDsp.h"
#include "DynamicsDsp.h"
#include "LookaheadLimiter.h"
#include "LoudnessMatcher.h"
#include "ParametricEq.h"
#include "ReverbDsp.h"
#include "SaturnCrystalDsp.h"
#include "SaturnPowerDsp.h"
#include "SaturnSpatialSuiteDsp.h"
#include "SignatureTables.h"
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

    // Request a lock-free DSP tail flush (consumed at start of next audio block).
    void requestReset() { mResetRequested.store(true, std::memory_order_release); }

    // One-tap Saturn Signature preset configurator for a given output class.
    static void applySignatureToParams(ParamStore& params, OutputClass cls);

    // S2: Curated "Saturn V" default sound for the given output class.
    // Turns heavy engines/AGC/AB loudness match OFF; enables EQ + subtle space on non-speaker outputs.
    static void applySaturnVToParams(ParamStore& params, OutputClass cls);

    // Master effects toggle helper (control thread only).
    // First enable seeds Saturn V defaults (heavy engines OFF, limiter -1.0 dBFS ON,
    // subtle space on earphones/headphones and off on phone speaker).
    // Subsequent OFF->ON restores the user's last edits.
    void toggleMasterEffects(ParamStore& params, bool enable, OutputClass cls);
    void markEffectsSeeded(bool seeded = true) { mEffectsSeeded = seeded; }
    bool effectsSeeded() const { return mEffectsSeeded; }

    // ReplayGain linear multiplier for the currently playing track (set by PlayerCore).
    void setReplayGainLinear(float gain);

    // Total processing latency in frames (accounts for active limiter + convolver).
    int totalLatencySamples() const;

    // Direct module access for EQ bands, IR loader, signature telemetry, and meters.
    ClarityDsp& clarity() { return mClarity; }
    SubBassDsp& subBass() { return mSubBass; }
    SpatialDsp& spatial() { return mSpatial; }
    SaturnCrystalDsp& crystal() { return mCrystal; }
    SaturnSpatialSuiteDsp& spatialSuite() { return mSpatialSuite; }
    SaturnPowerDsp& power() { return mPower; }
    ParametricEq& eq() { return mEq; }
    DynamicsDsp& dynamics() { return mDynamics; }
    AgcDsp& agc() { return mAgc; }
    ConvolverDsp& convolver() { return mConvolver; }
    ReverbDsp& reverb() { return mReverb; }
    LookaheadLimiter& limiter() { return mLimiter; }
    LoudnessMatcher& loudnessMatcher() { return mLoudnessMatcher; }

    const LookaheadLimiter& limiter() const { return mLimiter; }
    const ParametricEq& eq() const { return mEq; }
    const ConvolverDsp& convolver() const { return mConvolver; }
    const SaturnCrystalDsp& crystal() const { return mCrystal; }
    const SaturnPowerDsp& power() const { return mPower; }
    const SaturnSpatialSuiteDsp& spatialSuite() const { return mSpatialSuite; }
    const LoudnessMatcher& loudnessMatcher() const { return mLoudnessMatcher; }

private:
    ClarityDsp mClarity;
    SubBassDsp mSubBass;
    SpatialDsp mSpatial;
    SaturnCrystalDsp mCrystal;
    SaturnSpatialSuiteDsp mSpatialSuite;
    SaturnPowerDsp mPower;
    ParametricEq mEq;
    DynamicsDsp mDynamics;
    AgcDsp mAgc;
    ConvolverDsp mConvolver;
    ReverbDsp mReverb;
    LookaheadLimiter mLimiter;
    LoudnessMatcher mLoudnessMatcher;

    std::atomic<float> mReplayGainLinear{1.0f};
    std::atomic<float> mOutputGainTarget{1.0f};
    std::atomic<float> mBalanceTarget{0.0f};  // -1..+1
    std::atomic<bool> mMonoOutput{false};
    std::atomic<bool> mBitPerfectBypass{false};
    std::atomic<bool> mSignatureActive{false};
    std::atomic<bool> mAbBypass{false};
    std::atomic<bool> mAbLoudnessMatch{false};
    std::atomic<bool> mResetRequested{false};

    // Control-thread-only U10 snapshot for master effects toggle
    bool mEffectsSeeded = false;
    bool mHasSavedEffects = false;
    std::vector<float> mSavedEffectParams;

    LinearSmoothed mReplayGainSmooth;
    LinearSmoothed mOutputGainSmooth;
    LinearSmoothed mBalanceSmooth;
    LinearSmoothed mAbCompSmooth;
    std::vector<float> mAbPreBuf;
    int mMaxFrames = 512;
    double mSampleRate = 48000.0;
};

}  // namespace saturn
