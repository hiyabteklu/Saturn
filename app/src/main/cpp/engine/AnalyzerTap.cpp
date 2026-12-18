#include "AnalyzerTap.h"

#include <algorithm>
#include <cmath>
#include <cstring>

namespace saturn {

namespace {
constexpr double kTwoPi = 6.283185307179586476925286766559;
constexpr float kFloorDb = -90.0f;
}  // namespace

AnalyzerTap::AnalyzerTap()
    : mMonoRing(16384),
      mRingWindow(kFftSize, 0.0f),
      mHann(kFftSize, 0.0f),
      mWindowed(kFftSize, 0.0f),
      mSpecRe(kBins, 0.0f),
      mSpecIm(kBins, 0.0f) {
    mFft.prepare(kFftSize);
    for (int i = 0; i < kFftSize; ++i) {
        mHann[static_cast<size_t>(i)] =
            static_cast<float>(0.5 * (1.0 - std::cos(kTwoPi * i / (kFftSize - 1))));
    }
}

void AnalyzerTap::prepare(double sampleRate) {
    mSampleRate = sampleRate > 1.0 ? sampleRate : 48000.0;
    reset();
}

void AnalyzerTap::reset() {
    mMonoRing.reset();
    std::fill(mRingWindow.begin(), mRingWindow.end(), 0.0f);
    std::fill(mSmoothBins.begin(), mSmoothBins.end(), kFloorDb);
    mPeakL.store(0.0f, std::memory_order_relaxed);
    mPeakR.store(0.0f, std::memory_order_relaxed);
    mRmsL.store(0.0f, std::memory_order_relaxed);
    mRmsR.store(0.0f, std::memory_order_relaxed);
    mLimiterGrDb.store(0.0f, std::memory_order_relaxed);
}

void AnalyzerTap::pushStereo(const float* interleavedStereo, int frames, float limiterGrDb) {
    if (!interleavedStereo || frames <= 0) return;

    float blockPeakL = 0.0f;
    float blockPeakR = 0.0f;
    double sumSqL = 0.0;
    double sumSqR = 0.0;

    // Push mono downmix in small stack batches to avoid any allocation on audio thread.
    constexpr int kBatch = 128;
    float mono[kBatch];
    int idx = 0;
    while (idx < frames) {
        const int n = std::min(kBatch, frames - idx);
        for (int i = 0; i < n; ++i) {
            const float l = interleavedStereo[(idx + i) * 2];
            const float r = interleavedStereo[(idx + i) * 2 + 1];
            mono[i] = 0.5f * (l + r);
            const float al = std::fabs(l);
            const float ar = std::fabs(r);
            if (al > blockPeakL) blockPeakL = al;
            if (ar > blockPeakR) blockPeakR = ar;
            sumSqL += static_cast<double>(l) * static_cast<double>(l);
            sumSqR += static_cast<double>(r) * static_cast<double>(r);
        }
        mMonoRing.push(mono, static_cast<size_t>(n));
        idx += n;
    }

    // Peak hold (UI decays on read)
    float curPL = mPeakL.load(std::memory_order_relaxed);
    if (blockPeakL > curPL) mPeakL.store(blockPeakL, std::memory_order_relaxed);
    float curPR = mPeakR.load(std::memory_order_relaxed);
    if (blockPeakR > curPR) mPeakR.store(blockPeakR, std::memory_order_relaxed);

    const float rmsL = static_cast<float>(std::sqrt(sumSqL / static_cast<double>(frames)));
    const float rmsR = static_cast<float>(std::sqrt(sumSqR / static_cast<double>(frames)));
    mRmsL.store(rmsL, std::memory_order_relaxed);
    mRmsR.store(rmsR, std::memory_order_relaxed);
    mLimiterGrDb.store(limiterGrDb, std::memory_order_relaxed);
}

int AnalyzerTap::computeSpectrumDb(float* outBins, int numBins) {
    if (!outBins || numBins <= 0) return 0;

    // Drain available mono samples into rolling window
    float tmp[512];
    size_t got = 0;
    while ((got = mMonoRing.pop(tmp, 512)) > 0) {
        if (got >= static_cast<size_t>(kFftSize)) {
            std::memcpy(mRingWindow.data(), tmp + (got - kFftSize),
                        static_cast<size_t>(kFftSize) * sizeof(float));
        } else {
            const size_t keep = static_cast<size_t>(kFftSize) - got;
            std::memmove(mRingWindow.data(), mRingWindow.data() + got, keep * sizeof(float));
            std::memcpy(mRingWindow.data() + keep, tmp, got * sizeof(float));
        }
    }

    for (int i = 0; i < kFftSize; ++i) {
        mWindowed[static_cast<size_t>(i)] = mRingWindow[static_cast<size_t>(i)] * mHann[static_cast<size_t>(i)];
    }

    mFft.forwardReal(mWindowed.data(), mSpecRe.data(), mSpecIm.data());

    if (static_cast<int>(mSmoothBins.size()) != numBins) {
        mSmoothBins.assign(static_cast<size_t>(numBins), kFloorDb);
    }

    // Map FFT bins logarithmically from 20 Hz to min(20 kHz, Nyquist).
    const double minF = 20.0;
    const double maxF = std::min(20000.0, mSampleRate * 0.49);
    const double hzPerBin = mSampleRate / static_cast<double>(kFftSize);
    const float norm = 2.0f / static_cast<float>(kFftSize * 0.5);  // Hann coherent gain ~0.5

    for (int b = 0; b < numBins; ++b) {
        const double t0 = static_cast<double>(b) / static_cast<double>(numBins);
        const double t1 = static_cast<double>(b + 1) / static_cast<double>(numBins);
        const double f0 = minF * std::pow(maxF / minF, t0);
        const double f1 = minF * std::pow(maxF / minF, t1);

        int k0 = std::clamp(static_cast<int>(std::floor(f0 / hzPerBin)), 1, kBins - 1);
        int k1 = std::clamp(static_cast<int>(std::ceil(f1 / hzPerBin)), k0, kBins - 1);

        float maxMag = 0.0f;
        for (int k = k0; k <= k1; ++k) {
            const float re = mSpecRe[static_cast<size_t>(k)];
            const float im = mSpecIm[static_cast<size_t>(k)];
            const float mag = std::sqrt(re * re + im * im) * norm;
            if (mag > maxMag) maxMag = mag;
        }

        const float db = std::clamp(maxMag > 1e-6f ? (20.0f * std::log10(maxMag)) : kFloorDb,
                                    kFloorDb, 0.0f);
        // Fast attack, smooth visual decay for 60 fps analyzer
        float prev = mSmoothBins[static_cast<size_t>(b)];
        if (db > prev) {
            prev = db;
        } else {
            prev += (db - prev) * 0.28f;
        }
        mSmoothBins[static_cast<size_t>(b)] = prev;
        outBins[b] = prev;
    }

    return numBins;
}

AnalyzerLevels AnalyzerTap::readLevels() {
    AnalyzerLevels lv;
    lv.peakL = mPeakL.exchange(0.0f, std::memory_order_relaxed);
    lv.peakR = mPeakR.exchange(0.0f, std::memory_order_relaxed);
    lv.rmsL = mRmsL.load(std::memory_order_relaxed);
    lv.rmsR = mRmsR.load(std::memory_order_relaxed);
    lv.limiterGrDb = mLimiterGrDb.load(std::memory_order_relaxed);
    return lv;
}

}  // namespace saturn
