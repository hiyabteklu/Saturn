#include "ClarityDsp.h"

#include <algorithm>
#include <cmath>
#include <cstring>

namespace saturn {

namespace {
constexpr double kButterQ = 0.70710678118654752440;
constexpr double kLowXoverHz = 150.0;
constexpr double kHighXoverHz = 2500.0;
constexpr double kExciterHpInHz = 3500.0;
constexpr double kExciterHpOutHz = 5000.0;
constexpr double kMaxDelayMs = 4.0;
constexpr double kMaxExciterMix = 0.20;  // 0-20% wet mix per spec

// Asymmetric soft clipper producing both even and odd musical harmonics.
inline double asymmetricExciter(double x) {
    const double driven = x * 2.2 + 0.15 * x * x;
    return std::tanh(driven);
}
}  // namespace

void ClarityDsp::prepare(double sampleRate, int maxFrames) {
    mSampleRate = sampleRate > 1.0 ? sampleRate : 48000.0;
    mMaxFrames = maxFrames > 0 ? maxFrames : 512;

    mDelayCap = std::max(64, static_cast<int>(std::ceil(kMaxDelayMs * 0.001 * mSampleRate)) + 8);
    mDelayLowL.assign(static_cast<size_t>(mDelayCap), 0.0f);
    mDelayLowR.assign(static_cast<size_t>(mDelayCap), 0.0f);
    mDelayMidL.assign(static_cast<size_t>(mDelayCap), 0.0f);
    mDelayMidR.assign(static_cast<size_t>(mDelayCap), 0.0f);
    mDryBuf.assign(static_cast<size_t>(mMaxFrames) * 2, 0.0f);

    mXoverLow.configure(mSampleRate, kLowXoverHz, true);
    mXoverHigh.configure(mSampleRate, kHighXoverHz, true);
    mExciterHpIn.configure(BiquadType::HighPass, mSampleRate, kExciterHpInHz, kButterQ, 0.0, true);
    mExciterHpOut.configure(BiquadType::HighPass, mSampleRate, kExciterHpOutHz, kButterQ, 0.0, true);

    mProcessSmooth.prepare(mSampleRate, 15.0);
    mClaritySmooth.prepare(mSampleRate, 15.0);
    mLowDelaySamplesSmooth.prepare(mSampleRate, 25.0);
    mMidDelaySamplesSmooth.prepare(mSampleRate, 25.0);
    mBypassFader.prepare(mSampleRate, 10.0);

    mProcessSmooth.reset(mProcessAmount.load(std::memory_order_relaxed));
    mClaritySmooth.reset(mClarityAmount.load(std::memory_order_relaxed));
    const double lowMs = mLowDelayMs.load(std::memory_order_relaxed);
    mLowDelaySamplesSmooth.reset(lowMs * 0.001 * mSampleRate);
    mMidDelaySamplesSmooth.reset((lowMs / 3.0) * 0.001 * mSampleRate);
    mBypassFader.reset(isBypassed());

    reset();
}

void ClarityDsp::reset() {
    mXoverLow.reset();
    mXoverHigh.reset();
    mExciterHpIn.reset();
    mExciterHpOut.reset();
    std::fill(mDelayLowL.begin(), mDelayLowL.end(), 0.0f);
    std::fill(mDelayLowR.begin(), mDelayLowR.end(), 0.0f);
    std::fill(mDelayMidL.begin(), mDelayMidL.end(), 0.0f);
    std::fill(mDelayMidR.begin(), mDelayMidR.end(), 0.0f);
    mWritePos = 0;
    mBypassFader.reset(isBypassed());
}

void ClarityDsp::setProcess(float amount) {
    mProcessAmount.store(std::clamp(amount, 0.0f, 1.0f), std::memory_order_relaxed);
}

void ClarityDsp::setClarity(float amount) {
    mClarityAmount.store(std::clamp(amount, 0.0f, 1.0f), std::memory_order_relaxed);
}

void ClarityDsp::setLowDelayMs(float ms) {
    mLowDelayMs.store(std::clamp(ms, 0.0f, 2.5f), std::memory_order_relaxed);
}

float ClarityDsp::readDelayFrac(const std::vector<float>& ring, int writePos, double delaySamples) const {
    const double clamped = std::clamp(delaySamples, 0.0, static_cast<double>(mDelayCap - 2));
    double readPos = static_cast<double>(writePos) - clamped;
    while (readPos < 0.0) readPos += static_cast<double>(mDelayCap);
    const int i0 = static_cast<int>(readPos) % mDelayCap;
    const int i1 = (i0 + 1) % mDelayCap;
    const float frac = static_cast<float>(readPos - std::floor(readPos));
    return ring[static_cast<size_t>(i0)] +
           frac * (ring[static_cast<size_t>(i1)] - ring[static_cast<size_t>(i0)]);
}

void ClarityDsp::process(float* interleavedStereo, int frames) {
    if (!interleavedStereo || frames <= 0) return;
    int offset = 0;
    while (offset < frames) {
        const int chunk = std::min(frames - offset, mMaxFrames);
        processChunk(interleavedStereo + offset * 2, chunk);
        offset += chunk;
    }
}

void ClarityDsp::processChunk(float* buf, int frames) {
    const double targetProc = mProcessAmount.load(std::memory_order_relaxed);
    const double targetClar = mClarityAmount.load(std::memory_order_relaxed);
    const double targetLowMs = mLowDelayMs.load(std::memory_order_relaxed);

    mProcessSmooth.setTarget(targetProc);
    mClaritySmooth.setTarget(targetClar);
    mLowDelaySamplesSmooth.setTarget(targetLowMs * 0.001 * mSampleRate * targetProc);
    mMidDelaySamplesSmooth.setTarget((targetLowMs / 3.0) * 0.001 * mSampleRate * targetProc);

    mBypassFader.setBypass(isBypassed());
    if (mBypassFader.isFullyBypassed()) {
        mProcessSmooth.skip(frames);
        mClaritySmooth.skip(frames);
        mLowDelaySamplesSmooth.skip(frames);
        mMidDelaySamplesSmooth.skip(frames);
        return;
    }

    const bool crossfading = !mBypassFader.isFullyActive();
    if (crossfading) {
        std::memcpy(mDryBuf.data(), buf, static_cast<size_t>(frames) * 2 * sizeof(float));
    }

    for (int i = 0; i < frames; ++i) {
        const double inL = static_cast<double>(buf[2 * i]);
        const double inR = static_cast<double>(buf[2 * i + 1]);

        const double proc = mProcessSmooth.next();
        const double clar = mClaritySmooth.next();
        const double lowDelay = mLowDelaySamplesSmooth.next();
        const double midDelay = mMidDelaySamplesSmooth.next();

        // 1. 3-band LR4 phase-coherent split
        double lowL = 0.0, lowR = 0.0, restL = 0.0, restR = 0.0;
        mXoverLow.processStereoSample(inL, inR, lowL, lowR, restL, restR);

        double midL = 0.0, midR = 0.0, highL = 0.0, highR = 0.0;
        mXoverHigh.processStereoSample(restL, restR, midL, midR, highL, highR);

        // Write Low & Mid to delay lines
        mDelayLowL[static_cast<size_t>(mWritePos)] = static_cast<float>(lowL);
        mDelayLowR[static_cast<size_t>(mWritePos)] = static_cast<float>(lowR);
        mDelayMidL[static_cast<size_t>(mWritePos)] = static_cast<float>(midL);
        mDelayMidR[static_cast<size_t>(mWritePos)] = static_cast<float>(midR);

        const double dLowL = static_cast<double>(readDelayFrac(mDelayLowL, mWritePos, lowDelay));
        const double dLowR = static_cast<double>(readDelayFrac(mDelayLowR, mWritePos, lowDelay));
        const double dMidL = static_cast<double>(readDelayFrac(mDelayMidL, mWritePos, midDelay));
        const double dMidR = static_cast<double>(readDelayFrac(mDelayMidR, mWritePos, midDelay));

        if (++mWritePos >= mDelayCap) mWritePos = 0;

        // Gentle high-band clarity tilt scaled by Process amount (+0..+2.5 dB feel)
        const double highBoost = 1.0 + 0.30 * proc;
        double outL = dLowL + dMidL + highL * highBoost;
        double outR = dLowR + dMidR + highR * highBoost;

        // 2. Parallel Harmonic Exciter (HP 3.5 kHz -> asymmetric tanh -> HP 5 kHz)
        double exL = inL;
        double exR = inR;
        mExciterHpIn.processSampleStereo(exL, exR);
        exL = asymmetricExciter(exL);
        exR = asymmetricExciter(exR);
        mExciterHpOut.processSampleStereo(exL, exR);

        const double exMix = clar * kMaxExciterMix;
        outL += exL * exMix;
        outR += exR * exMix;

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
    mExciterHpIn.flushState();
    mExciterHpOut.flushState();

    if (!sanitizeStereoBlock(buf, frames)) {
        reset();
    }
}

}  // namespace saturn
