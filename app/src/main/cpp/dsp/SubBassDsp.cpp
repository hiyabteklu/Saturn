#include "SubBassDsp.h"

#include <algorithm>
#include <cmath>
#include <cstring>

namespace saturn {

namespace {
constexpr double kButterQ = 0.70710678118654752440;
constexpr double kHysteresis = 0.002;     // ~ -54 dBFS deadband prevents noise triggering
constexpr double kSilenceGate = 0.0015;   // envelope floor to ensure zero rumble on silence
}  // namespace

void SubBassDsp::prepare(double sampleRate, int maxFrames) {
    mSampleRate = sampleRate > 1.0 ? sampleRate : 48000.0;
    mMaxFrames = maxFrames > 0 ? maxFrames : 512;
    mDryBuf.assign(static_cast<size_t>(mMaxFrames) * 2, 0.0f);

    mEnvAttackCoeff = 1.0 - std::exp(-1.0 / (0.008 * mSampleRate));   // 8 ms attack
    mEnvReleaseCoeff = 1.0 - std::exp(-1.0 / (0.090 * mSampleRate));  // 90 ms release

    mMixSmooth.prepare(mSampleRate, 15.0);
    mMixSmooth.reset(mMix.load(std::memory_order_relaxed));
    mBypassFader.prepare(mSampleRate, 10.0);
    mBypassFader.reset(isBypassed());

    mLastInCutoff = -1.0f;
    mLastOutCutoff = -1.0f;
    updateFilters(true);
    reset();
}

void SubBassDsp::reset() {
    mInLp1.reset(); mInLp2.reset();
    mOutLp1.reset(); mOutLp2.reset();
    mOutHp.reset();
    mPrevPos = false;
    mFlipFlop = 1.0;
    mBassEnv = 0.0;
    mBypassFader.reset(isBypassed());
}

void SubBassDsp::setMix(float mix) {
    mMix.store(std::clamp(mix, 0.0f, 1.0f), std::memory_order_relaxed);
}

void SubBassDsp::setInputCutoffHz(float hz) {
    mInputCutoffHz.store(std::clamp(hz, 40.0f, 150.0f), std::memory_order_relaxed);
}

void SubBassDsp::setOutputCutoffHz(float hz) {
    mOutputCutoffHz.store(std::clamp(hz, 25.0f, 70.0f), std::memory_order_relaxed);
}

void SubBassDsp::updateFilters(bool immediate) {
    const float inHz = mInputCutoffHz.load(std::memory_order_relaxed);
    const float outHz = mOutputCutoffHz.load(std::memory_order_relaxed);
    if (immediate || std::fabs(inHz - mLastInCutoff) > 0.1f) {
        mInLp1.configure(BiquadType::LowPass, mSampleRate, static_cast<double>(inHz), kButterQ, 0.0, immediate);
        mInLp2.configure(BiquadType::LowPass, mSampleRate, static_cast<double>(inHz), kButterQ, 0.0, immediate);
        mLastInCutoff = inHz;
    }
    if (immediate || std::fabs(outHz - mLastOutCutoff) > 0.1f) {
        mOutLp1.configure(BiquadType::LowPass, mSampleRate, static_cast<double>(outHz), kButterQ, 0.0, immediate);
        mOutLp2.configure(BiquadType::LowPass, mSampleRate, static_cast<double>(outHz), kButterQ, 0.0, immediate);
        mOutHp.configure(BiquadType::HighPass, mSampleRate, 18.0, kButterQ, 0.0, immediate);
        mLastOutCutoff = outHz;
    }
}

void SubBassDsp::process(float* interleavedStereo, int frames) {
    if (!interleavedStereo || frames <= 0) return;
    int offset = 0;
    while (offset < frames) {
        const int chunk = std::min(frames - offset, mMaxFrames);
        processChunk(interleavedStereo + offset * 2, chunk);
        offset += chunk;
    }
}

void SubBassDsp::processChunk(float* buf, int frames) {
    updateFilters(false);
    mMixSmooth.setTarget(mMix.load(std::memory_order_relaxed));

    mBypassFader.setBypass(isBypassed());
    if (mBypassFader.isFullyBypassed()) {
        mMixSmooth.skip(frames);
        return;
    }

    const bool crossfading = !mBypassFader.isFullyActive();
    if (crossfading) {
        std::memcpy(mDryBuf.data(), buf, static_cast<size_t>(frames) * 2 * sizeof(float));
    }

    for (int i = 0; i < frames; ++i) {
        const double inL = static_cast<double>(buf[2 * i]);
        const double inR = static_cast<double>(buf[2 * i + 1]);
        const double mono = 0.5 * (inL + inR);

        // Extract low-bass fundamental
        double bass = mInLp1.processSampleMono(mono);
        bass = mInLp2.processSampleMono(bass);

        // Track envelope (fast attack, smooth release)
        const double absBass = std::fabs(bass);
        const double envCoeff = (absBass > mBassEnv) ? mEnvAttackCoeff : mEnvReleaseCoeff;
        mBassEnv += (absBass - mBassEnv) * envCoeff;

        // Hysteresis zero-crossing flip-flop (divides frequency by 2 -> exact octave down)
        if (!mPrevPos && bass > kHysteresis) {
            mPrevPos = true;
            mFlipFlop = -mFlipFlop;
        } else if (mPrevPos && bass < -kHysteresis) {
            mPrevPos = false;
        }

        // Gate strictly during silence so it never rumbles
        const double gateEnv = (mBassEnv > kSilenceGate) ? (mBassEnv - kSilenceGate) : 0.0;
        double subRaw = mFlipFlop * gateEnv;

        // Heavy soft compression so the sub bed feels tight and controlled
        subRaw = std::tanh(subRaw * 6.0) * std::min(1.0, gateEnv * 3.5);

        // Smooth square-like sub into a clean deep fundamental sine
        double sub = mOutLp1.processSampleMono(subRaw);
        sub = mOutLp2.processSampleMono(sub);
        sub = mOutHp.processSampleMono(sub);

        const double mixVal = mMixSmooth.next();
        const double blend = mixVal * 0.75;  // conservative scaling prevents runaway low-end
        const double outL = inL + sub * blend;
        const double outR = inR + sub * blend;

        if (crossfading) {
            const float wet = mBypassFader.nextWet();
            const float dry = 1.0f - wet;
            buf[2 * i] = static_cast<float>(outL) * wet + mDryBuf[2 * i] * dry;
            buf[2 * i + 1] = static_cast<float>(outR) * wet + mDryBuf[2 * i + 1] * dry;
        } else {
            buf[2 * i] = static_cast<float>(outL);
            buf[2 * i + 1] = static_cast<float>(outR);
        }
    }

    mBassEnv = flushDenormal(mBassEnv);
    mInLp1.flushState(); mInLp2.flushState();
    mOutLp1.flushState(); mOutLp2.flushState();
    mOutHp.flushState();

    if (!sanitizeStereoBlock(buf, frames)) {
        reset();
    }
}

}  // namespace saturn
