#include "DspChain.h"

#include <algorithm>
#include <cmath>

#include "../engine/ParamStore.h"

namespace saturn {

void DspChain::prepare(double sampleRate, int maxFrames) {
    mSampleRate = sampleRate > 1.0 ? sampleRate : 48000.0;
    const int mf = maxFrames > 0 ? maxFrames : 512;

    mClarity.prepare(mSampleRate, mf);
    mSubBass.prepare(mSampleRate, mf);
    mSpatial.prepare(mSampleRate, mf);
    mEq.prepare(mSampleRate, mf);
    mDynamics.prepare(mSampleRate, mf);
    mConvolver.prepare(mSampleRate, mf);
    mLimiter.prepare(mSampleRate, mf);

    mReplayGainSmooth.prepare(mSampleRate, 20.0);
    mReplayGainSmooth.reset(1.0);
    mOutputGainSmooth.prepare(mSampleRate, 15.0);
    mOutputGainSmooth.reset(mOutputGainTarget.load(std::memory_order_relaxed));
}

void DspChain::reset() {
    mClarity.reset();
    mSubBass.reset();
    mSpatial.reset();
    mEq.reset();
    mDynamics.reset();
    mConvolver.reset();
    mLimiter.reset();
}

void DspChain::setReplayGainLinear(float gain) {
    mReplayGainLinear.store(std::clamp(gain, 0.01f, 8.0f), std::memory_order_relaxed);
}

int DspChain::totalLatencySamples() const {
    return mClarity.latencySamples() +
           mSubBass.latencySamples() +
           mSpatial.latencySamples() +
           mEq.latencySamples() +
           mDynamics.latencySamples() +
           mConvolver.latencySamples() +
           mLimiter.latencySamples();
}

void DspChain::applyParams(const ParamStore& p) {
    const bool masterOn = p.getBool(ParamId::EnhancementEnabled);
    const bool bitPerfect = p.getBool(ParamId::BitPerfectMode);
    const bool fxActive = masterOn && !bitPerfect;

    mBitPerfectBypass.store(bitPerfect && !masterOn, std::memory_order_relaxed);
    mOutputGainTarget.store(p.get(ParamId::OutputGain), std::memory_order_relaxed);

    // 2. Clarity
    mClarity.setBypass(!(fxActive && p.getBool(ParamId::ClarityEnabled)));
    mClarity.setProcess(p.get(ParamId::ClarityProcess));
    mClarity.setClarity(p.get(ParamId::ClarityAmount));
    mClarity.setLowDelayMs(p.get(ParamId::ClarityLowDelayMs));

    // 3. Sub Bass
    mSubBass.setBypass(!(fxActive && p.getBool(ParamId::SubBassEnabled)));
    mSubBass.setMix(p.get(ParamId::SubBassMix));
    mSubBass.setInputCutoffHz(p.get(ParamId::SubBassInputHz));
    mSubBass.setOutputCutoffHz(p.get(ParamId::SubBassOutputHz));

    // 4. Spatial
    mSpatial.setBypass(!(fxActive && p.getBool(ParamId::SpatialEnabled)));
    mSpatial.setWidth(p.get(ParamId::SpatialWidth));
    mSpatial.setCrossfeed(p.get(ParamId::SpatialCrossfeed));
    mSpatial.setDistance(p.get(ParamId::SpatialDistance));

    // 5. 20-Band Parametric EQ
    mEq.setBypass(!(fxActive && p.getBool(ParamId::EqEnabled)));
    mEq.setMaxGainDb(p.get(ParamId::EqMaxGainDb));
    mEq.setPreampDb(p.get(ParamId::EqPreampDb));
    mEq.setAutoPreamp(p.getBool(ParamId::EqAutoPreamp));

    // 6. Dynamics (3-band LR4 compander)
    mDynamics.setBypass(!(fxActive && p.getBool(ParamId::DynamicsEnabled)));
    mDynamics.setAmount(p.get(ParamId::DynamicsAmount));
    mDynamics.setLowBalance(p.get(ParamId::DynamicsLowDb));
    mDynamics.setMidBalance(p.get(ParamId::DynamicsMidDb));
    mDynamics.setHighBalance(p.get(ParamId::DynamicsHighDb));
    mDynamics.setSpeed(p.get(ParamId::DynamicsSpeed));
    mDynamics.setSoloBand(static_cast<int>(std::llround(p.get(ParamId::DynamicsSolo))));

    // 7. Convolver
    mConvolver.setBypass(!(fxActive && p.getBool(ParamId::ConvolverEnabled)));
    mConvolver.setWetMix(p.get(ParamId::ConvolverWet));
    mConvolver.setPreDelayMs(p.get(ParamId::ConvolverPreDelayMs));

    // 8. Limiter (always active unless explicitly disabled or pure bit-perfect bypass)
    const bool limOn = !mBitPerfectBypass.load(std::memory_order_relaxed) && p.getBool(ParamId::LimiterEnabled);
    mLimiter.setBypass(!limOn);
    mLimiter.setCeilingDb(p.get(ParamId::LimiterCeilingDb));
    mLimiter.setReleaseMs(p.get(ParamId::LimiterReleaseMs));
}

void DspChain::process(float* interleavedStereo, int frames) {
    if (!interleavedStereo || frames <= 0) return;

    // 1. Input Gain / ReplayGain (skip when 1.0 & settled for strict bit-transparency)
    mReplayGainSmooth.setTarget(mReplayGainLinear.load(std::memory_order_relaxed));
    if (mReplayGainSmooth.isSmoothing() || std::fabs(mReplayGainSmooth.current() - 1.0) > 1e-7) {
        for (int i = 0; i < frames; ++i) {
            const float rg = mReplayGainSmooth.nextF();
            interleavedStereo[2 * i] *= rg;
            interleavedStereo[2 * i + 1] *= rg;
        }
    }

    // 2..7. Processing stages in exact ROADMAP order
    mClarity.process(interleavedStereo, frames);
    mSubBass.process(interleavedStereo, frames);
    mSpatial.process(interleavedStereo, frames);
    mEq.process(interleavedStereo, frames);
    mDynamics.process(interleavedStereo, frames);
    mConvolver.process(interleavedStereo, frames);

    // Output volume (applied before limiter when active or smoothly at unity in bit-perfect mode)
    const float outTarget = mBitPerfectBypass.load(std::memory_order_relaxed)
                                ? 1.0f
                                : mOutputGainTarget.load(std::memory_order_relaxed);
    mOutputGainSmooth.setTarget(outTarget);
    if (mOutputGainSmooth.isSmoothing() || std::fabs(mOutputGainSmooth.current() - 1.0) > 1e-7) {
        for (int i = 0; i < frames; ++i) {
            const float g = mOutputGainSmooth.nextF();
            interleavedStereo[2 * i] *= g;
            interleavedStereo[2 * i + 1] *= g;
        }
    }

    // 8. Lookahead Limiter — always last before DAC!
    mLimiter.process(interleavedStereo, frames);

    sanitizeStereoBlock(interleavedStereo, frames);
}

}  // namespace saturn
