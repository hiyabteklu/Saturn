#include "DspChain.h"

#include <algorithm>
#include <cmath>
#include <cstring>

#include "../engine/ParamStore.h"

namespace saturn {

void DspChain::prepare(double sampleRate, int maxFrames) {
    mSampleRate = sampleRate > 1.0 ? sampleRate : 48000.0;
    mMaxFrames = maxFrames > 0 ? maxFrames : 512;

    mClarity.prepare(mSampleRate, mMaxFrames);
    mSubBass.prepare(mSampleRate, mMaxFrames);
    mSpatial.prepare(mSampleRate, mMaxFrames);
    mCrystal.prepare(mSampleRate, mMaxFrames);
    mSpatialSuite.prepare(mSampleRate, mMaxFrames);
    mPower.prepare(mSampleRate, mMaxFrames);
    mEq.prepare(mSampleRate, mMaxFrames);
    mDynamics.prepare(mSampleRate, mMaxFrames);
    mAgc.prepare(mSampleRate, mMaxFrames);
    mConvolver.prepare(mSampleRate, mMaxFrames);
    mReverb.prepare(mSampleRate, mMaxFrames);
    mLimiter.prepare(mSampleRate, mMaxFrames);
    mLoudnessMatcher.prepare(mSampleRate);

    mAbPreBuf.assign(static_cast<size_t>(mMaxFrames) * 2, 0.0f);

    mReplayGainSmooth.prepare(mSampleRate, 20.0);
    mReplayGainSmooth.reset(1.0);
    mOutputGainSmooth.prepare(mSampleRate, 15.0);
    mOutputGainSmooth.reset(mOutputGainTarget.load(std::memory_order_relaxed));
    mBalanceSmooth.prepare(mSampleRate, 15.0);
    mBalanceSmooth.reset(0.0);
    mAbCompSmooth.prepare(mSampleRate, 20.0);
    mAbCompSmooth.reset(1.0);
}

void DspChain::reset() {
    mClarity.reset();
    mSubBass.reset();
    mSpatial.reset();
    mCrystal.reset();
    mSpatialSuite.reset();
    mPower.reset();
    mEq.reset();
    mDynamics.reset();
    mAgc.reset();
    mConvolver.reset();
    mReverb.reset();
    mLimiter.reset();
    mLoudnessMatcher.reset();
    mAbCompSmooth.reset(1.0);
}

void DspChain::setReplayGainLinear(float gain) {
    mReplayGainLinear.store(std::clamp(gain, 0.01f, 8.0f), std::memory_order_relaxed);
}

int DspChain::totalLatencySamples() const {
    return mClarity.latencySamples() +
           mSubBass.latencySamples() +
           mSpatial.latencySamples() +
           mCrystal.latencySamples() +
           mSpatialSuite.latencySamples() +
           mPower.latencySamples() +
           mEq.latencySamples() +
           mDynamics.latencySamples() +
           mAgc.latencySamples() +
           mConvolver.latencySamples() +
           mReverb.latencySamples() +
           mLimiter.latencySamples();
}

void DspChain::applySignatureToParams(ParamStore& p, OutputClass cls) {
    const auto& prof = getOutputClassProfile(cls);
    const auto& pm = getPowerModeDescriptor(prof.powerMode);
    const auto& cm = getCrystalModeDescriptor(prof.crystalMode);

    p.set(ParamId::EnhancementEnabled, 1.0f);
    p.set(ParamId::BitPerfectMode, 0.0f);
    p.set(ParamId::OutputClass, static_cast<float>(static_cast<int>(prof.id)));
    p.set(ParamId::AbBypassSignature, 0.0f);

    p.set(ParamId::PowerEnabled, prof.powerOn ? 1.0f : 0.0f);
    p.set(ParamId::PowerMode, static_cast<float>(static_cast<int>(prof.powerMode)));
    p.set(ParamId::PowerAmount, prof.powerAmount);
    p.set(ParamId::PowerContour, pm.contour);
    p.set(ParamId::PowerDynamics, pm.dynamics);
    p.set(ParamId::PowerWarmth, pm.warmth);
    p.set(ParamId::PowerWidth, pm.width);
    p.set(ParamId::PowerPresenceDb, pm.presenceDb);
    p.set(ParamId::PowerBassDb, pm.bassDb);

    p.set(ParamId::SpatialSuiteEnabled, prof.spatialOn ? 1.0f : 0.0f);
    p.set(ParamId::SurroundVariant, static_cast<float>(static_cast<int>(prof.surroundVariant)));
    p.set(ParamId::ZBass, prof.zBass);
    p.set(ParamId::ZTreble, prof.zTreble);
    p.set(ParamId::ZSurround, prof.zSurround);
    p.set(ParamId::ZBoost, prof.zBoost);

    p.set(ParamId::CrystalEnabled, prof.crystalOn ? 1.0f : 0.0f);
    p.set(ParamId::CrystalMode, static_cast<float>(static_cast<int>(prof.crystalMode)));
    p.set(ParamId::CrystalAmount, prof.crystalAmount);
    p.set(ParamId::CrystalAttack, cm.attack);
    p.set(ParamId::CrystalSustain, cm.sustain);
    p.set(ParamId::CrystalAir, cm.air);
    p.set(ParamId::CrystalExtension, cm.extension);
    p.set(ParamId::CrystalDeharsh, cm.deHarsh);

    p.set(ParamId::LimiterEnabled, 1.0f);
    p.set(ParamId::LimiterCeilingDb, prof.limiterCeilingDb);
}

void DspChain::applySaturnVToParams(ParamStore& p, OutputClass cls) {
    const bool isPhoneSpeaker = (cls == OutputClass::PhoneSpeaker);

    p.set(ParamId::EnhancementEnabled, 1.0f);
    p.set(ParamId::BitPerfectMode, 0.0f);
    p.set(ParamId::OutputClass, static_cast<float>(static_cast<int>(cls)));
    p.set(ParamId::AbBypassSignature, 0.0f);
    p.set(ParamId::AbLoudnessMatch, 0.0f);

    // Heavy engines and levellers default OFF so Saturn matches reference loudness cleanly.
    p.set(ParamId::PowerEnabled, 0.0f);
    p.set(ParamId::CrystalEnabled, 0.0f);
    p.set(ParamId::ClarityEnabled, 0.0f);
    p.set(ParamId::SubBassEnabled, 0.0f);
    p.set(ParamId::SpatialEnabled, 0.0f);
    p.set(ParamId::DynamicsEnabled, 0.0f);
    p.set(ParamId::AgcEnabled, 0.0f);
    p.set(ParamId::ConvolverEnabled, 0.0f);

    // Subtle space only on earphones/headphones/BT/DAC; strictly off on phone speaker.
    p.set(ParamId::SpatialSuiteEnabled, isPhoneSpeaker ? 0.0f : 1.0f);
    p.set(ParamId::SurroundVariant, static_cast<float>(static_cast<int>(SurroundVariant::Normal)));
    p.set(ParamId::SurroundDistance, 50.0f);
    p.set(ParamId::SurroundRoom, 45.0f);
    p.set(ParamId::ZBass, 0.0f);
    p.set(ParamId::ZTreble, 0.0f);
    p.set(ParamId::ZBoost, 0.0f);
    p.set(ParamId::ZSurround, isPhoneSpeaker ? 0.0f : 16.0f);

    p.set(ParamId::ReverbEnabled, isPhoneSpeaker ? 0.0f : 1.0f);
    p.set(ParamId::ReverbMode, static_cast<float>(static_cast<int>(ReverbMode::Room)));
    p.set(ParamId::ReverbLevel, isPhoneSpeaker ? 0.0f : 10.0f);
    p.set(ParamId::ReverbDepth, 40.0f);

    // EQ + soft auto-preamp + safety limiter (-1.0 dBFS, 120 ms release) always last.
    p.set(ParamId::EqEnabled, 1.0f);
    p.set(ParamId::EqAutoPreamp, 1.0f);
    p.set(ParamId::EqPreampDb, 0.0f);
    p.set(ParamId::LimiterEnabled, 1.0f);
    p.set(ParamId::LimiterCeilingDb, -1.0f);
    p.set(ParamId::LimiterReleaseMs, 120.0f);
}

void DspChain::toggleMasterEffects(ParamStore& p, bool enable, OutputClass cls) {
    const int n = ParamStore::kCount;
    if (mSavedEffectParams.size() != static_cast<size_t>(n)) {
        mSavedEffectParams.assign(static_cast<size_t>(n), 0.0f);
    }

    auto isUserPreserved = [](int idx) {
        return idx == static_cast<int>(ParamId::EnhancementEnabled) ||
               idx == static_cast<int>(ParamId::OutputGain) ||
               idx == static_cast<int>(ParamId::ReplayGainMode) ||
               idx == static_cast<int>(ParamId::ReplayGainPreampDb) ||
               idx == static_cast<int>(ParamId::ReplayGainFallbackDb) ||
               idx == static_cast<int>(ParamId::ReplayGainPreventClip) ||
               idx == static_cast<int>(ParamId::CrossfadeSeconds) ||
               idx == static_cast<int>(ParamId::PlaybackSpeed) ||
               idx == static_cast<int>(ParamId::Balance) ||
               idx == static_cast<int>(ParamId::MonoOutput);
    };

    if (!enable) {
        if (mEffectsSeeded) {
            for (int i = 0; i < n; ++i) {
                mSavedEffectParams[static_cast<size_t>(i)] = p.getByIndex(i);
            }
            mHasSavedEffects = true;
        }
        p.set(ParamId::EnhancementEnabled, 0.0f);
        return;
    }

    if (!mEffectsSeeded) {
        // First time master effects are turned ON: seed clean Saturn V defaults
        // (AGC, Dynamics, Power, Crystal, Clarity, SubBass, A/B loudness match all OFF;
        // subtle space only off phone speaker; limiter -1.0 dBFS always ON; gain untouched).
        applySaturnVToParams(p, cls);
        mEffectsSeeded = true;
        for (int i = 0; i < n; ++i) {
            mSavedEffectParams[static_cast<size_t>(i)] = p.getByIndex(i);
        }
        mHasSavedEffects = true;
    } else if (mHasSavedEffects) {
        // Restore the user's last edited effect state cleanly.
        for (int i = 0; i < n; ++i) {
            if (!isUserPreserved(i)) {
                p.setByIndex(i, mSavedEffectParams[static_cast<size_t>(i)]);
            }
        }
        p.set(ParamId::EnhancementEnabled, 1.0f);
    } else {
        p.set(ParamId::EnhancementEnabled, 1.0f);
    }
}

void DspChain::applyParams(const ParamStore& p) {
    const bool masterOn = p.getBool(ParamId::EnhancementEnabled);
    const bool bitPerfect = p.getBool(ParamId::BitPerfectMode);
    const bool fxActive = masterOn && !bitPerfect;
    const bool abBypass = p.getBool(ParamId::AbBypassSignature);
    const bool abMatch = p.getBool(ParamId::AbLoudnessMatch);

    const int outIdx = std::clamp(static_cast<int>(std::llround(p.get(ParamId::OutputClass))),
                                  0, static_cast<int>(OutputClass::Count) - 1);
    const auto outCls = static_cast<OutputClass>(outIdx);
    const auto& outProf = getOutputClassProfile(outCls);

    mBitPerfectBypass.store(bitPerfect && !masterOn, std::memory_order_relaxed);
    mAbBypass.store(abBypass, std::memory_order_relaxed);
    mAbLoudnessMatch.store(abMatch, std::memory_order_relaxed);
    mOutputGainTarget.store(p.get(ParamId::OutputGain), std::memory_order_relaxed);
    mBalanceTarget.store(std::clamp(p.get(ParamId::Balance) * 0.01f, -1.0f, 1.0f),
                         std::memory_order_relaxed);
    mMonoOutput.store(p.getBool(ParamId::MonoOutput), std::memory_order_relaxed);

    // Legacy FX stages
    mClarity.setBypass(!(fxActive && p.getBool(ParamId::ClarityEnabled)));
    mClarity.setProcess(p.get(ParamId::ClarityProcess));
    mClarity.setClarity(p.get(ParamId::ClarityAmount));
    mClarity.setLowDelayMs(p.get(ParamId::ClarityLowDelayMs));

    mSubBass.setBypass(!(fxActive && p.getBool(ParamId::SubBassEnabled)));
    mSubBass.setMix(p.get(ParamId::SubBassMix));
    mSubBass.setInputCutoffHz(p.get(ParamId::SubBassInputHz));
    mSubBass.setOutputCutoffHz(p.get(ParamId::SubBassOutputHz));

    mSpatial.setBypass(!(fxActive && p.getBool(ParamId::SpatialEnabled)));
    mSpatial.setWidth(p.get(ParamId::SpatialWidth));
    mSpatial.setCrossfeed(p.get(ParamId::SpatialCrossfeed));
    mSpatial.setDistance(p.get(ParamId::SpatialDistance));

    // Signature Engine A: Saturn Crystal
    const bool sigAllow = fxActive && !abBypass;
    const bool cryOn = p.getBool(ParamId::CrystalEnabled);
    mCrystal.setBypass(!(sigAllow && cryOn));
    const int cryMode = std::clamp(static_cast<int>(std::llround(p.get(ParamId::CrystalMode))),
                                   0, static_cast<int>(CrystalMode::Count) - 1);
    mCrystal.setMode(static_cast<CrystalMode>(cryMode), false);
    mCrystal.setAmount(p.get(ParamId::CrystalAmount));
    mCrystal.setAttack(p.get(ParamId::CrystalAttack));
    mCrystal.setSustain(p.get(ParamId::CrystalSustain));
    mCrystal.setAir(p.get(ParamId::CrystalAir));
    mCrystal.setExtension(p.get(ParamId::CrystalExtension));
    mCrystal.setDeHarsh(p.get(ParamId::CrystalDeharsh));

    // Signature Engine B: Saturn Spatial Suite
    const bool spOn = p.getBool(ParamId::SpatialSuiteEnabled);
    mSpatialSuite.setBypass(!(sigAllow && spOn));
    mSpatialSuite.setTarget(outProf.speakerTarget ? SurroundTarget::Speaker : SurroundTarget::Headphone);
    const int svIdx = std::clamp(static_cast<int>(std::llround(p.get(ParamId::SurroundVariant))),
                                 0, static_cast<int>(SurroundVariant::Count) - 1);
    mSpatialSuite.setSurroundVariant(static_cast<SurroundVariant>(svIdx));
    mSpatialSuite.setDistance(p.get(ParamId::SurroundDistance));
    mSpatialSuite.setRoomSize(p.get(ParamId::SurroundRoom));
    mSpatialSuite.setZBass(p.get(ParamId::ZBass));
    mSpatialSuite.setZBassCutoffHz(p.get(ParamId::ZBassCutoffHz));
    mSpatialSuite.setZBassHarmonicBalance(p.get(ParamId::ZBassHarmBal));
    mSpatialSuite.setZTreble(p.get(ParamId::ZTreble));
    mSpatialSuite.setZTrebleGuard(p.get(ParamId::ZTrebleGuard));
    mSpatialSuite.setZSurround(p.get(ParamId::ZSurround));
    mSpatialSuite.setZBoost(p.get(ParamId::ZBoost));

    // Signature Engine C: Saturn Power
    const bool powOn = p.getBool(ParamId::PowerEnabled);
    mPower.setBypass(!(sigAllow && powOn));
    mPower.setOutputClass(outCls);
    const int pmIdx = std::clamp(static_cast<int>(std::llround(p.get(ParamId::PowerMode))),
                                 0, static_cast<int>(PowerMode::Count) - 1);
    mPower.setMode(static_cast<PowerMode>(pmIdx), false);
    mPower.setAmount(p.get(ParamId::PowerAmount));
    mPower.setContour(p.get(ParamId::PowerContour));
    mPower.setDynamics(p.get(ParamId::PowerDynamics));
    mPower.setWarmth(p.get(ParamId::PowerWarmth));
    mPower.setWidth(p.get(ParamId::PowerWidth));
    mPower.setPresenceDb(p.get(ParamId::PowerPresenceDb));
    mPower.setBassDb(p.get(ParamId::PowerBassDb));

    mSignatureActive.store(fxActive && (cryOn || spOn || powOn), std::memory_order_relaxed);

    // 20-Band Parametric EQ
    mEq.setBypass(!(fxActive && p.getBool(ParamId::EqEnabled)));
    mEq.setMaxGainDb(p.get(ParamId::EqMaxGainDb));
    mEq.setPreampDb(p.get(ParamId::EqPreampDb));
    mEq.setAutoPreamp(p.getBool(ParamId::EqAutoPreamp));

    // Dynamics (3-band LR4 compander)
    mDynamics.setBypass(!(fxActive && p.getBool(ParamId::DynamicsEnabled)));
    mDynamics.setAmount(p.get(ParamId::DynamicsAmount));
    mDynamics.setLowBalance(p.get(ParamId::DynamicsLowDb));
    mDynamics.setMidBalance(p.get(ParamId::DynamicsMidDb));
    mDynamics.setHighBalance(p.get(ParamId::DynamicsHighDb));
    mDynamics.setSpeed(p.get(ParamId::DynamicsSpeed));
    mDynamics.setSoloBand(static_cast<int>(std::llround(p.get(ParamId::DynamicsSolo))));

    // AGC leveller
    mAgc.setBypass(!(fxActive && p.getBool(ParamId::AgcEnabled)));
    mAgc.setDepth(p.get(ParamId::AgcDepth));

    // Convolver & Reverb
    mConvolver.setBypass(!(fxActive && p.getBool(ParamId::ConvolverEnabled)));
    mConvolver.setWetMix(p.get(ParamId::ConvolverWet));
    mConvolver.setPreDelayMs(p.get(ParamId::ConvolverPreDelayMs));

    mReverb.setBypass(!(fxActive && p.getBool(ParamId::ReverbEnabled)));
    const int rvIdx = std::clamp(static_cast<int>(std::llround(p.get(ParamId::ReverbMode))),
                                 0, static_cast<int>(ReverbMode::Count) - 1);
    mReverb.setMode(static_cast<ReverbMode>(rvIdx));
    mReverb.setLevel(p.get(ParamId::ReverbLevel));
    mReverb.setDepth(p.get(ParamId::ReverbDepth));

    // Limiter (always last unless pure bit-perfect bypass)
    const bool limOn = !mBitPerfectBypass.load(std::memory_order_relaxed) && p.getBool(ParamId::LimiterEnabled);
    mLimiter.setBypass(!limOn);
    mLimiter.setCeilingDb(p.get(ParamId::LimiterCeilingDb));
    mLimiter.setReleaseMs(p.get(ParamId::LimiterReleaseMs));
}

void DspChain::process(float* interleavedStereo, int frames) {
    if (!interleavedStereo || frames <= 0) return;

    if (mResetRequested.exchange(false, std::memory_order_acq_rel)) {
        reset();
    }

    // 1. Input Gain / ReplayGain (skip when 1.0 & settled for strict bit-transparency)
    mReplayGainSmooth.setTarget(mReplayGainLinear.load(std::memory_order_relaxed));
    if (mReplayGainSmooth.isSmoothing() || std::fabs(mReplayGainSmooth.current() - 1.0) > 1e-7) {
        for (int i = 0; i < frames; ++i) {
            const float rg = mReplayGainSmooth.nextF();
            interleavedStereo[2 * i] *= rg;
            interleavedStereo[2 * i + 1] *= rg;
        }
    }

    // Legacy enhancement stages
    mClarity.process(interleavedStereo, frames);
    mSubBass.process(interleavedStereo, frames);
    mSpatial.process(interleavedStereo, frames);

    // Measure pre-Signature loudness when any Signature engine is enabled and not bypassed
    const bool sigAny = mSignatureActive.load(std::memory_order_relaxed);
    const bool abBypass = mAbBypass.load(std::memory_order_relaxed);
    const bool abMatch = mAbLoudnessMatch.load(std::memory_order_relaxed);
    const bool measureAb = sigAny && !abBypass && frames <= mMaxFrames && !mAbPreBuf.empty();

    if (measureAb) {
        std::memcpy(mAbPreBuf.data(), interleavedStereo, static_cast<size_t>(frames) * 2 * sizeof(float));
        for (int i = 0; i < frames; ++i) {
            mLoudnessMatcher.feedPre(mAbPreBuf[2 * i], mAbPreBuf[2 * i + 1]);
        }
    }

    // Signature chain: Crystal -> Spatial Suite -> Power
    mCrystal.process(interleavedStereo, frames);
    mSpatialSuite.process(interleavedStereo, frames);
    mPower.process(interleavedStereo, frames);

    if (measureAb) {
        for (int i = 0; i < frames; ++i) {
            mLoudnessMatcher.feedPost(interleavedStereo[2 * i], interleavedStereo[2 * i + 1]);
        }
        mLoudnessMatcher.updateEstimate();
    }

    // Loudness-matched A/B compensation gain (matches Signature loudness to bypassed dry level)
    const float abTarget = (sigAny && !abBypass && abMatch)
                               ? mLoudnessMatcher.compensationLinear()
                               : 1.0f;
    mAbCompSmooth.setTarget(abTarget);
    if (mAbCompSmooth.isSmoothing() || std::fabs(mAbCompSmooth.current() - 1.0) > 1e-6) {
        for (int i = 0; i < frames; ++i) {
            const float cg = mAbCompSmooth.nextF();
            interleavedStereo[2 * i] *= cg;
            interleavedStereo[2 * i + 1] *= cg;
        }
    }

    // EQ -> Dynamics -> AGC -> Convolver -> Reverb
    mEq.process(interleavedStereo, frames);
    mDynamics.process(interleavedStereo, frames);
    mAgc.process(interleavedStereo, frames);
    mConvolver.process(interleavedStereo, frames);
    mReverb.process(interleavedStereo, frames);

    // Balance (-1 left .. +1 right) and optional mono sum (skipped in bit-perfect bypass)
    const bool bpBypass = mBitPerfectBypass.load(std::memory_order_relaxed);
    mBalanceSmooth.setTarget(bpBypass ? 0.0f : mBalanceTarget.load(std::memory_order_relaxed));
    if (mBalanceSmooth.isSmoothing() || std::fabs(mBalanceSmooth.current()) > 1e-6) {
        for (int i = 0; i < frames; ++i) {
            const float b = mBalanceSmooth.nextF();
            const float gL = b > 0.0f ? (1.0f - b) : 1.0f;
            const float gR = b < 0.0f ? (1.0f + b) : 1.0f;
            interleavedStereo[2 * i] *= gL;
            interleavedStereo[2 * i + 1] *= gR;
        }
    }
    if (!bpBypass && mMonoOutput.load(std::memory_order_relaxed)) {
        for (int i = 0; i < frames; ++i) {
            const float m = 0.5f * (interleavedStereo[2 * i] + interleavedStereo[2 * i + 1]);
            interleavedStereo[2 * i] = m;
            interleavedStereo[2 * i + 1] = m;
        }
    }

    // Output volume (applied before limiter when active or smoothly at unity in bit-perfect mode)
    const float outTarget = bpBypass ? 1.0f : mOutputGainTarget.load(std::memory_order_relaxed);
    mOutputGainSmooth.setTarget(outTarget);
    if (mOutputGainSmooth.isSmoothing() || std::fabs(mOutputGainSmooth.current() - 1.0) > 1e-7) {
        for (int i = 0; i < frames; ++i) {
            const float g = mOutputGainSmooth.nextF();
            interleavedStereo[2 * i] *= g;
            interleavedStereo[2 * i + 1] *= g;
        }
    }

    // Lookahead Limiter — always last before DAC!
    mLimiter.process(interleavedStereo, frames);

    sanitizeStereoBlock(interleavedStereo, frames);
}

}  // namespace saturn
