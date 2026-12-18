#include "SpatialDsp.h"

#include <algorithm>
#include <cmath>
#include <cstring>

namespace saturn {

namespace {
constexpr double kButterQ = 0.70710678118654752440;
constexpr double kSideSplitHz = 200.0;
constexpr double kCrossfeedShelfHz = 700.0;
}  // namespace

void SpatialDsp::prepare(double sampleRate, int maxFrames) {
    mSampleRate = sampleRate > 1.0 ? sampleRate : 48000.0;
    mMaxFrames = maxFrames > 0 ? maxFrames : 512;

    mDelayCap = std::max(64, static_cast<int>(std::ceil(0.002 * mSampleRate)) + 8);
    mDelayL.assign(static_cast<size_t>(mDelayCap), 0.0f);
    mDelayR.assign(static_cast<size_t>(mDelayCap), 0.0f);
    mDryBuf.assign(static_cast<size_t>(mMaxFrames) * 2, 0.0f);

    mSideHp.configure(BiquadType::HighPass, mSampleRate, kSideSplitHz, kButterQ, 0.0, true);
    mSideLp.configure(BiquadType::LowPass, mSampleRate, kSideSplitHz, kButterQ, 0.0, true);
    mShadowL.configure(BiquadType::HighShelf, mSampleRate, kCrossfeedShelfHz, 0.707, -4.5, true);
    mShadowR.configure(BiquadType::HighShelf, mSampleRate, kCrossfeedShelfHz, 0.707, -4.5, true);
    mAirShelf.configure(BiquadType::HighShelf, mSampleRate, 4500.0, 0.707, 0.0, true);

    mWidthSmooth.prepare(mSampleRate, 15.0);
    mCrossSmooth.prepare(mSampleRate, 15.0);
    mDistSmooth.prepare(mSampleRate, 20.0);
    mBypassFader.prepare(mSampleRate, 10.0);

    mWidthSmooth.reset(mWidth.load(std::memory_order_relaxed));
    mCrossSmooth.reset(mCrossfeed.load(std::memory_order_relaxed));
    mDistSmooth.reset(mDistance.load(std::memory_order_relaxed));
    mBypassFader.reset(isBypassed());

    reset();
}

void SpatialDsp::reset() {
    mSideHp.reset();
    mSideLp.reset();
    mShadowL.reset();
    mShadowR.reset();
    mAirShelf.reset();
    std::fill(mDelayL.begin(), mDelayL.end(), 0.0f);
    std::fill(mDelayR.begin(), mDelayR.end(), 0.0f);
    mWritePos = 0;
    mBypassFader.reset(isBypassed());
}

void SpatialDsp::setWidth(float width) {
    mWidth.store(std::clamp(width, 0.0f, 2.0f), std::memory_order_relaxed);
}

void SpatialDsp::setCrossfeed(float amount) {
    mCrossfeed.store(std::clamp(amount, 0.0f, 1.0f), std::memory_order_relaxed);
}

void SpatialDsp::setDistance(float amount) {
    mDistance.store(std::clamp(amount, 0.0f, 1.0f), std::memory_order_relaxed);
}

float SpatialDsp::readDelayFrac(const std::vector<float>& ring, int writePos, double delaySamples) const {
    const double clamped = std::clamp(delaySamples, 0.0, static_cast<double>(mDelayCap - 2));
    double readPos = static_cast<double>(writePos) - clamped;
    while (readPos < 0.0) readPos += static_cast<double>(mDelayCap);
    const int i0 = static_cast<int>(readPos) % mDelayCap;
    const int i1 = (i0 + 1) % mDelayCap;
    const float frac = static_cast<float>(readPos - std::floor(readPos));
    return ring[static_cast<size_t>(i0)] +
           frac * (ring[static_cast<size_t>(i1)] - ring[static_cast<size_t>(i0)]);
}

void SpatialDsp::process(float* interleavedStereo, int frames) {
    if (!interleavedStereo || frames <= 0) return;
    int offset = 0;
    while (offset < frames) {
        const int chunk = std::min(frames - offset, mMaxFrames);
        processChunk(interleavedStereo + offset * 2, chunk);
        offset += chunk;
    }
}

void SpatialDsp::processChunk(float* buf, int frames) {
    const float w = mWidth.load(std::memory_order_relaxed);
    const float cf = mCrossfeed.load(std::memory_order_relaxed);
    const float dist = mDistance.load(std::memory_order_relaxed);

    mWidthSmooth.setTarget(w);
    mCrossSmooth.setTarget(cf);
    mDistSmooth.setTarget(dist);

    // Subtle distance air absorption shelf (0 to -3.0 dB at 4.5 kHz)
    mAirShelf.configure(BiquadType::HighShelf, mSampleRate, 4500.0, 0.707, -3.0 * dist * cf, false);

    mBypassFader.setBypass(isBypassed());
    if (mBypassFader.isFullyBypassed()) {
        mWidthSmooth.skip(frames);
        mCrossSmooth.skip(frames);
        mDistSmooth.skip(frames);
        return;
    }

    const bool crossfading = !mBypassFader.isFullyActive();
    if (crossfading) {
        std::memcpy(mDryBuf.data(), buf, static_cast<size_t>(frames) * 2 * sizeof(float));
    }

    // Fast transparent path when width=1.0, crossfeed=0.0, and not smoothing
    if (!crossfading && !mWidthSmooth.isSmoothing() && !mCrossSmooth.isSmoothing() &&
        std::fabs(mWidthSmooth.current() - 1.0) < 1e-6 &&
        std::fabs(mCrossSmooth.current()) < 1e-6) {
        return;
    }

    for (int i = 0; i < frames; ++i) {
        const double inL = static_cast<double>(buf[2 * i]);
        const double inR = static_cast<double>(buf[2 * i + 1]);

        const double widthVal = mWidthSmooth.next();
        const double cfVal = mCrossSmooth.next();
        const double distVal = mDistSmooth.next();

        // 1. Mid/Side transform with Side bass preserved unboosted (< 200 Hz never exceeds 1.0x)
        const double mid = 0.5 * (inL + inR);
        const double side = 0.5 * (inL - inR);

        const double sideHi = mSideHp.processSampleMono(side);
        const double sideLo = mSideLp.processSampleMono(side);
        // Low side scales down to 0 when narrowing toward mono, never boosts above 1.0 when widening
        const double lowWidth = std::min(1.0, widthVal);
        const double outSide = sideLo * lowWidth + sideHi * widthVal;

        double l = mid + outSide;
        double r = mid - outSide;

        // 2. Headphone crossfeed with ITD delay (0.3 .. 0.6 ms) & head-shadow shelf
        mDelayL[static_cast<size_t>(mWritePos)] = static_cast<float>(l);
        mDelayR[static_cast<size_t>(mWritePos)] = static_cast<float>(r);

        const double itdMs = 0.3 + 0.3 * distVal;
        const double itdSamples = itdMs * 0.001 * mSampleRate;

        const double delayedL = static_cast<double>(readDelayFrac(mDelayL, mWritePos, itdSamples));
        const double delayedR = static_cast<double>(readDelayFrac(mDelayR, mWritePos, itdSamples));
        if (++mWritePos >= mDelayCap) mWritePos = 0;

        const double bleedFromR = mShadowL.processSampleMono(delayedR);
        const double bleedFromL = mShadowR.processSampleMono(delayedL);

        const double cfGain = cfVal * 0.35;
        const double dryGain = 1.0 / (1.0 + cfGain * 0.7);
        double outL = (l + bleedFromR * cfGain) * dryGain;
        double outR = (r + bleedFromL * cfGain) * dryGain;

        mAirShelf.processSampleStereo(outL, outR);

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

    mSideHp.flushState();
    mSideLp.flushState();
    mShadowL.flushState();
    mShadowR.flushState();
    mAirShelf.flushState();

    if (!sanitizeStereoBlock(buf, frames)) {
        reset();
    }
}

}  // namespace saturn
