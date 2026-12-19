#include "AgcDsp.h"

#include <algorithm>
#include <cmath>

namespace saturn {

void AgcDsp::prepare(double sampleRate, int maxFrames) {
    mSampleRate = sampleRate > 1.0 ? sampleRate : 48000.0;
    mMaxFrames = maxFrames > 0 ? maxFrames : 512;
    mWinAlpha = 1.0 - std::exp(-1.0 / (0.400 * mSampleRate));  // 400 ms RMS window
    mAtkAlpha = 1.0 - std::exp(-1.0 / (0.600 * mSampleRate));  // 600 ms attack
    mRelAlpha = 1.0 - std::exp(-1.0 / (1.800 * mSampleRate));  // 1.8 s release
    mBypassFader.prepare(mSampleRate, 15.0);
    mBypassFader.reset(isBypassed());
    reset();
}

void AgcDsp::reset() {
    mRmsMs = 0.0;
    mCurGainLin = 1.0;
    mGainDb.store(0.0f, std::memory_order_relaxed);
    mBypassFader.reset(isBypassed());
}

void AgcDsp::setDepth(float pct) {
    mDepth.store(std::clamp(pct, 0.0f, 100.0f), std::memory_order_relaxed);
}

void AgcDsp::process(float* interleavedStereo, int frames) {
    if (!interleavedStereo || frames <= 0) return;
    mBypassFader.setBypass(isBypassed());
    if (mBypassFader.isFullyBypassed()) return;

    const double depth = static_cast<double>(mDepth.load(std::memory_order_relaxed)) * 0.01;
    constexpr double kTargetDb = -18.0;
    constexpr double kGateDb = -55.0;

    for (int i = 0; i < frames; ++i) {
        const double l = static_cast<double>(interleavedStereo[2 * i]);
        const double r = static_cast<double>(interleavedStereo[2 * i + 1]);
        const double e = 0.5 * (l * l + r * r);
        mRmsMs = flushDenormal(mRmsMs + mWinAlpha * (e - mRmsMs));

        const double rmsDb = 10.0 * std::log10(std::max(mRmsMs, 1e-12));
        double targetGainLin = 1.0;
        if (rmsDb > kGateDb) {
            const double neededDb = std::clamp((kTargetDb - rmsDb) * depth, -12.0, 12.0);
            targetGainLin = dbToLinearD(neededDb);
        }
        const double alpha = (targetGainLin < mCurGainLin) ? mAtkAlpha : mRelAlpha;
        mCurGainLin += alpha * (targetGainLin - mCurGainLin);

        const double wet = static_cast<double>(mBypassFader.nextWet());
        const double g = 1.0 + (mCurGainLin - 1.0) * wet;
        interleavedStereo[2 * i] = static_cast<float>(l * g);
        interleavedStereo[2 * i + 1] = static_cast<float>(r * g);
    }

    mGainDb.store(static_cast<float>(linearToDbD(mCurGainLin)), std::memory_order_relaxed);
}

}  // namespace saturn
