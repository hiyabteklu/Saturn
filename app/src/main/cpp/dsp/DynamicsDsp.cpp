#include "DynamicsDsp.h"

#include <algorithm>
#include <cmath>
#include <cstring>

namespace saturn {

namespace {
constexpr double kLowXoverHz = 200.0;
constexpr double kHighXoverHz = 3500.0;
constexpr double kDownThresholdDb = -12.0;
constexpr double kUpThresholdDb = -30.0;
constexpr double kUpNoiseFloorDb = -62.0;  // do not boost pure background noise
}  // namespace

void DynamicsDsp::prepare(double sampleRate, int maxFrames) {
    mSampleRate = sampleRate > 1.0 ? sampleRate : 48000.0;
    mMaxFrames = maxFrames > 0 ? maxFrames : 512;
    mDryBuf.assign(static_cast<size_t>(mMaxFrames) * 2, 0.0f);

    mXoverLow.configure(mSampleRate, kLowXoverHz, true);
    mXoverHigh.configure(mSampleRate, kHighXoverHz, true);

    mAttackCoeff = 1.0 - std::exp(-1.0 / (0.005 * mSampleRate));   // 5 ms attack
    mRelFastCoeff = 1.0 - std::exp(-1.0 / (0.080 * mSampleRate));  // 80 ms release
    mRelSlowCoeff = 1.0 - std::exp(-1.0 / (0.200 * mSampleRate));  // 200 ms release

    mAmountSmooth.prepare(mSampleRate, 15.0);
    mLowGainSmooth.prepare(mSampleRate, 15.0);
    mMidGainSmooth.prepare(mSampleRate, 15.0);
    mHighGainSmooth.prepare(mSampleRate, 15.0);
    mBypassFader.prepare(mSampleRate, 10.0);

    mAmountSmooth.reset(mAmount.load(std::memory_order_relaxed));
    mLowGainSmooth.reset(dbToLinearD(mLowBalDb.load(std::memory_order_relaxed)));
    mMidGainSmooth.reset(dbToLinearD(mMidBalDb.load(std::memory_order_relaxed)));
    mHighGainSmooth.reset(dbToLinearD(mHighBalDb.load(std::memory_order_relaxed)));
    mBypassFader.reset(isBypassed());

    reset();
}

void DynamicsDsp::reset() {
    mXoverLow.reset();
    mXoverHigh.reset();
    for (auto& b : mBands) {
        b.rmsSq = 0.0;
        b.gain = 1.0;
    }
    mBypassFader.reset(isBypassed());
}

void DynamicsDsp::setAmount(float amount) {
    mAmount.store(std::clamp(amount, 0.0f, 1.0f), std::memory_order_relaxed);
}

void DynamicsDsp::setLowBalance(float db) {
    mLowBalDb.store(std::clamp(db, -6.0f, 6.0f), std::memory_order_relaxed);
}

void DynamicsDsp::setMidBalance(float db) {
    mMidBalDb.store(std::clamp(db, -6.0f, 6.0f), std::memory_order_relaxed);
}

void DynamicsDsp::setHighBalance(float db) {
    mHighBalDb.store(std::clamp(db, -6.0f, 6.0f), std::memory_order_relaxed);
}

void DynamicsDsp::setSpeed(float speed) {
    mSpeed.store(std::clamp(speed, 0.0f, 1.0f), std::memory_order_relaxed);
}

void DynamicsDsp::setSoloBand(int band) {
    mSoloBand.store(std::clamp(band, 0, 3), std::memory_order_relaxed);
}

double DynamicsDsp::computeBandGain(int bandIdx, double inL, double inR,
                                    double amount, double speed) {
    auto& b = mBands[static_cast<size_t>(bandIdx)];
    const double power = 0.5 * (inL * inL + inR * inR);

    // Program-dependent release: blends 80 ms .. 200 ms based on speed + level
    const double baseRel = mRelSlowCoeff + speed * (mRelFastCoeff - mRelSlowCoeff);
    const double coeff = (power > b.rmsSq) ? mAttackCoeff : baseRel;
    b.rmsSq += (power - b.rmsSq) * coeff;
    b.rmsSq = flushDenormal(b.rmsSq);

    const double rmsDb = (b.rmsSq > 1e-12) ? (10.0 * std::log10(b.rmsSq)) : -120.0;
    double deltaDb = 0.0;

    if (rmsDb > kDownThresholdDb) {
        // Downward compression above -12 dB (ratio scales gently with amount, up to ~3.5:1)
        const double over = rmsDb - kDownThresholdDb;
        const double slope = 0.65 * amount;
        deltaDb = -over * slope;
    } else if (rmsDb < kUpThresholdDb && rmsDb > kUpNoiseFloorDb) {
        // Upward compression below -30 dB, fading smoothly down to noise floor so silence stays quiet
        const double under = kUpThresholdDb - rmsDb;
        const double floorFade = std::clamp((rmsDb - kUpNoiseFloorDb) / 14.0, 0.0, 1.0);
        const double boost = std::min(8.0, under * 0.35 * amount) * floorFade;
        deltaDb = boost;
    }

    // Subtle makeup gain compensating downward limiting energy
    deltaDb += 1.5 * amount;

    const double targetGain = dbToLinearD(std::clamp(deltaDb, -14.0, 10.0));
    const double gCoeff = (targetGain < b.gain) ? mAttackCoeff : baseRel;
    b.gain += (targetGain - b.gain) * gCoeff;
    return b.gain;
}

void DynamicsDsp::process(float* interleavedStereo, int frames) {
    if (!interleavedStereo || frames <= 0) return;
    int offset = 0;
    while (offset < frames) {
        const int chunk = std::min(frames - offset, mMaxFrames);
        processChunk(interleavedStereo + offset * 2, chunk);
        offset += chunk;
    }
}

void DynamicsDsp::processChunk(float* buf, int frames) {
    const double amt = mAmount.load(std::memory_order_relaxed);
    const double speed = mSpeed.load(std::memory_order_relaxed);
    const int solo = mSoloBand.load(std::memory_order_relaxed);

    mAmountSmooth.setTarget(amt);
    mLowGainSmooth.setTarget(dbToLinearD(mLowBalDb.load(std::memory_order_relaxed)));
    mMidGainSmooth.setTarget(dbToLinearD(mMidBalDb.load(std::memory_order_relaxed)));
    mHighGainSmooth.setTarget(dbToLinearD(mHighBalDb.load(std::memory_order_relaxed)));

    mBypassFader.setBypass(isBypassed());
    if (mBypassFader.isFullyBypassed()) {
        mAmountSmooth.skip(frames);
        mLowGainSmooth.skip(frames);
        mMidGainSmooth.skip(frames);
        mHighGainSmooth.skip(frames);
        return;
    }

    const bool crossfading = !mBypassFader.isFullyActive();
    if (crossfading) {
        std::memcpy(mDryBuf.data(), buf, static_cast<size_t>(frames) * 2 * sizeof(float));
    }

    for (int i = 0; i < frames; ++i) {
        const double inL = static_cast<double>(buf[2 * i]);
        const double inR = static_cast<double>(buf[2 * i + 1]);

        const double curAmt = mAmountSmooth.next();
        const double balL = mLowGainSmooth.next();
        const double balM = mMidGainSmooth.next();
        const double balH = mHighGainSmooth.next();

        double lowL = 0.0, lowR = 0.0, restL = 0.0, restR = 0.0;
        mXoverLow.processStereoSample(inL, inR, lowL, lowR, restL, restR);

        double midL = 0.0, midR = 0.0, highL = 0.0, highR = 0.0;
        mXoverHigh.processStereoSample(restL, restR, midL, midR, highL, highR);

        const double gLow = computeBandGain(0, lowL, lowR, curAmt, speed) * balL;
        const double gMid = computeBandGain(1, midL, midR, curAmt, speed) * balM;
        const double gHigh = computeBandGain(2, highL, highR, curAmt, speed) * balH;

        double outL = 0.0, outR = 0.0;
        if (solo == 1) {
            outL = lowL * gLow; outR = lowR * gLow;
        } else if (solo == 2) {
            outL = midL * gMid; outR = midR * gMid;
        } else if (solo == 3) {
            outL = highL * gHigh; outR = highR * gHigh;
        } else {
            outL = lowL * gLow + midL * gMid + highL * gHigh;
            outR = lowR * gLow + midR * gMid + highR * gHigh;
        }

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

    mXoverLow.flushState();
    mXoverHigh.flushState();

    if (!sanitizeStereoBlock(buf, frames)) {
        reset();
    }
}

}  // namespace saturn
