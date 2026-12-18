#include "LookaheadLimiter.h"

#include <algorithm>
#include <cmath>

namespace saturn {

namespace {
inline float cubicHermite(float y0, float y1, float y2, float y3, float t) {
    const float c0 = y1;
    const float c1 = 0.5f * (y2 - y0);
    const float c2 = y0 - 2.5f * y1 + 2.0f * y2 - 0.5f * y3;
    const float c3 = 0.5f * (y3 - y0) + 1.5f * (y1 - y2);
    return ((c3 * t + c2) * t + c1) * t + c0;
}
}  // namespace

void LookaheadLimiter::prepare(double sampleRate, int maxFrames) {
    mSampleRate = sampleRate > 1.0 ? sampleRate : 48000.0;
    mMaxFrames = maxFrames > 0 ? maxFrames : 512;
    mLookahead = std::max(16, static_cast<int>(std::llround(0.005 * mSampleRate)));

    mDelayL.assign(static_cast<size_t>(mLookahead), 0.0f);
    mDelayR.assign(static_cast<size_t>(mLookahead), 0.0f);
    mPeakHistory.assign(static_cast<size_t>(mLookahead), 0.0f);

    mCeilingSmooth.prepare(mSampleRate, 15.0);
    mCeilingSmooth.reset(dbToLinearD(static_cast<double>(mCeilingDb.load(std::memory_order_relaxed))));
    reset();
}

void LookaheadLimiter::reset() {
    std::fill(mDelayL.begin(), mDelayL.end(), 0.0f);
    std::fill(mDelayR.begin(), mDelayR.end(), 0.0f);
    std::fill(mPeakHistory.begin(), mPeakHistory.end(), 0.0f);
    std::fill(std::begin(mHistL), std::end(mHistL), 0.0f);
    std::fill(std::begin(mHistR), std::end(mHistR), 0.0f);
    mWritePos = 0;
    mEnvelope = 1.0;
    mHoldEnv = 1.0;
    mHoldCounter = 0;
    mGainReductionDb.store(0.0f, std::memory_order_relaxed);
}

void LookaheadLimiter::setCeilingDb(float db) {
    mCeilingDb.store(std::clamp(db, -6.0f, 0.0f), std::memory_order_relaxed);
}

void LookaheadLimiter::setReleaseMs(float ms) {
    mReleaseMs.store(std::clamp(ms, 50.0f, 300.0f), std::memory_order_relaxed);
}

float LookaheadLimiter::estimateTruePeak4x(float x0, float x1, float x2, float x3) const {
    float peak = std::max(std::fabs(x1), std::fabs(x2));
    peak = std::max(peak, std::fabs(cubicHermite(x0, x1, x2, x3, 0.25f)));
    peak = std::max(peak, std::fabs(cubicHermite(x0, x1, x2, x3, 0.50f)));
    peak = std::max(peak, std::fabs(cubicHermite(x0, x1, x2, x3, 0.75f)));
    return peak;
}

void LookaheadLimiter::process(float* interleavedStereo, int frames) {
    if (!interleavedStereo || frames <= 0) return;

    if (isBypassed()) {
        mGainReductionDb.store(0.0f, std::memory_order_relaxed);
        return;
    }

    const double targetCeil = dbToLinearD(static_cast<double>(mCeilingDb.load(std::memory_order_relaxed)));
    mCeilingSmooth.setTarget(targetCeil);

    const double baseRelMs = static_cast<double>(mReleaseMs.load(std::memory_order_relaxed));
    const double fastRelCoeff = 1.0 - std::exp(-1.0 / (std::max(0.050, baseRelMs * 0.5) * mSampleRate));
    const double slowRelCoeff = 1.0 - std::exp(-1.0 / (std::min(0.300, baseRelMs * 1.5) * mSampleRate));
    const double attackCoeff = 1.0 - std::exp(-1.0 / (std::max(1.0, static_cast<double>(mLookahead) * 0.25)));

    double minGainThisBlock = 1.0;

    for (int i = 0; i < frames; ++i) {
        const float inL = interleavedStereo[2 * i];
        const float inR = interleavedStereo[2 * i + 1];
        const double ceilLin = mCeilingSmooth.next();
        const float ceilF = static_cast<float>(ceilLin);

        // Shift 4-sample interpolation window
        mHistL[0] = mHistL[1]; mHistL[1] = mHistL[2]; mHistL[2] = mHistL[3]; mHistL[3] = inL;
        mHistR[0] = mHistR[1]; mHistR[1] = mHistR[2]; mHistR[2] = mHistR[3]; mHistR[3] = inR;

        const float peakL = estimateTruePeak4x(mHistL[0], mHistL[1], mHistL[2], mHistL[3]);
        const float peakR = estimateTruePeak4x(mHistR[0], mHistR[1], mHistR[2], mHistR[3]);
        const float samplePeak = std::max({std::fabs(inL), std::fabs(inR), peakL, peakR});

        // Read delayed sample (5 ms behind)
        const float delL = mDelayL[static_cast<size_t>(mWritePos)];
        const float delR = mDelayR[static_cast<size_t>(mWritePos)];

        // Store incoming sample & detected peak into circular lookahead buffer
        mDelayL[static_cast<size_t>(mWritePos)] = inL;
        mDelayR[static_cast<size_t>(mWritePos)] = inR;
        mPeakHistory[static_cast<size_t>(mWritePos)] = samplePeak;
        if (++mWritePos >= mLookahead) mWritePos = 0;

        // Compute required gain reduction from peak window
        const double desiredGain = (samplePeak > ceilF && samplePeak > 1e-12f)
                                       ? (ceilLin / static_cast<double>(samplePeak))
                                       : 1.0;

        // Immediate tracking of deepest peak over the lookahead window
        if (desiredGain < mHoldEnv) {
            mHoldEnv = desiredGain;
            mHoldCounter = mLookahead;
        } else if (mHoldCounter > 0) {
            --mHoldCounter;
        } else {
            // Program-dependent release: deeper limiting releases more gently
            const double depth = std::clamp(1.0 - mHoldEnv, 0.0, 1.0);
            const double relCoeff = fastRelCoeff * (1.0 - depth) + slowRelCoeff * depth;
            mHoldEnv += (1.0 - mHoldEnv) * relCoeff;
            if (mHoldEnv > 0.99999) mHoldEnv = 1.0;
        }

        // Smooth attack so gain reaches target exactly by the time the delayed peak arrives
        if (mHoldEnv < mEnvelope) {
            mEnvelope += (mHoldEnv - mEnvelope) * attackCoeff;
        } else {
            mEnvelope = mHoldEnv;
        }

        // Guarantee brickwall ceiling for the delayed sample itself
        const float delPeak = std::max(std::fabs(delL), std::fabs(delR));
        double applyGain = mEnvelope;
        if (delPeak * applyGain > ceilLin && delPeak > 1e-12f) {
            applyGain = ceilLin / static_cast<double>(delPeak);
            mEnvelope = applyGain;
            mHoldEnv = std::min(mHoldEnv, applyGain);
            mHoldCounter = mLookahead / 2;
        }

        float outL = static_cast<float>(delL * applyGain);
        float outR = static_cast<float>(delR * applyGain);
        // Final strict clamp against floating-point rounding overshoot
        outL = std::clamp(outL, -ceilF, ceilF);
        outR = std::clamp(outR, -ceilF, ceilF);

        interleavedStereo[2 * i] = outL;
        interleavedStereo[2 * i + 1] = outR;

        if (applyGain < minGainThisBlock) minGainThisBlock = applyGain;
    }

    mEnvelope = flushDenormal(mEnvelope);
    mGainReductionDb.store(static_cast<float>(linearToDbD(minGainThisBlock)),
                           std::memory_order_relaxed);

    if (!sanitizeStereoBlock(interleavedStereo, frames)) {
        reset();
    }
}

}  // namespace saturn
