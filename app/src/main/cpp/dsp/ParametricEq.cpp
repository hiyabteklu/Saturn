#include "ParametricEq.h"

#include <algorithm>
#include <cmath>
#include <cstring>

namespace saturn {

namespace {
// Extra 10 parametric bands spaced between/above ISO graphic centers, flat by default.
constexpr std::array<float, 10> kExtraFreqs = {
    45.0f, 90.0f, 180.0f, 355.0f, 710.0f,
    1400.0f, 2800.0f, 5600.0f, 11200.0f, 18000.0f
};
}  // namespace

ParametricEq::ParametricEq() {
    resetBandsFlat();
}

void ParametricEq::resetBandsFlat() {
    for (int i = 0; i < kNumGraphicBands; ++i) {
        auto& b = mBandParams[static_cast<size_t>(i)];
        b.type.store(static_cast<int>(BiquadType::Peaking), std::memory_order_relaxed);
        b.freqHz.store(kIsoFreqs[static_cast<size_t>(i)], std::memory_order_relaxed);
        b.gainDb.store(0.0f, std::memory_order_relaxed);
        b.q.store(1.414f, std::memory_order_relaxed);
        b.enabled.store(true, std::memory_order_relaxed);
    }
    for (int i = 0; i < 10; ++i) {
        auto& b = mBandParams[static_cast<size_t>(kNumGraphicBands + i)];
        b.type.store(static_cast<int>(BiquadType::Peaking), std::memory_order_relaxed);
        b.freqHz.store(kExtraFreqs[static_cast<size_t>(i)], std::memory_order_relaxed);
        b.gainDb.store(0.0f, std::memory_order_relaxed);
        b.q.store(2.0f, std::memory_order_relaxed);
        b.enabled.store(true, std::memory_order_relaxed);
    }
    mConfigGen.fetch_add(1, std::memory_order_release);
}

void ParametricEq::prepare(double sampleRate, int maxFrames) {
    mSampleRate = sampleRate > 1.0 ? sampleRate : 48000.0;
    mMaxFrames = maxFrames > 0 ? maxFrames : 512;
    mDryBuf.assign(static_cast<size_t>(mMaxFrames) * 2, 0.0f);

    mPreampSmooth.prepare(mSampleRate, 15.0);
    mBypassFader.prepare(mSampleRate, 10.0);
    mBypassFader.reset(isBypassed());

    updateCoeffsFromAtomics(true);
    mPreampSmooth.reset(dbToLinearD(static_cast<double>(mEffectivePreampDb.load(std::memory_order_relaxed))));
    reset();
}

void ParametricEq::reset() {
    for (auto& f : mFilters) {
        f.reset();
    }
    mBypassFader.reset(isBypassed());
}

void ParametricEq::setBand(int index, BiquadType type, float freqHz, float gainDb, float q, bool enabled) {
    if (index < 0 || index >= kNumBands) return;
    const float maxAbs = std::clamp(mMaxGainDb.load(std::memory_order_relaxed), 15.0f, 24.0f);
    auto& b = mBandParams[static_cast<size_t>(index)];
    b.type.store(static_cast<int>(type), std::memory_order_relaxed);
    b.freqHz.store(std::clamp(freqHz, 15.0f, 24000.0f), std::memory_order_relaxed);
    b.gainDb.store(std::clamp(gainDb, -maxAbs, maxAbs), std::memory_order_relaxed);
    b.q.store(std::clamp(q, 0.1f, 20.0f), std::memory_order_relaxed);
    b.enabled.store(enabled, std::memory_order_relaxed);
    mConfigGen.fetch_add(1, std::memory_order_release);
}

EqBandConfig ParametricEq::getBand(int index) const {
    EqBandConfig cfg;
    if (index < 0 || index >= kNumBands) return cfg;
    const auto& b = mBandParams[static_cast<size_t>(index)];
    cfg.type = static_cast<BiquadType>(b.type.load(std::memory_order_relaxed));
    cfg.freqHz = b.freqHz.load(std::memory_order_relaxed);
    cfg.gainDb = b.gainDb.load(std::memory_order_relaxed);
    cfg.q = b.q.load(std::memory_order_relaxed);
    cfg.enabled = b.enabled.load(std::memory_order_relaxed);
    return cfg;
}

void ParametricEq::setGraphicBand(int index10, float gainDb) {
    if (index10 < 0 || index10 >= kNumGraphicBands) return;
    const BiquadType type = (index10 == 0) ? BiquadType::LowShelf
                            : (index10 == kNumGraphicBands - 1) ? BiquadType::HighShelf
                            : BiquadType::Peaking;
    const float q = (type == BiquadType::Peaking) ? 1.414f : 0.707f;
    setBand(index10, type, kIsoFreqs[static_cast<size_t>(index10)], gainDb, q, true);
}

float ParametricEq::getGraphicBand(int index10) const {
    if (index10 < 0 || index10 >= kNumGraphicBands) return 0.0f;
    return mBandParams[static_cast<size_t>(index10)].gainDb.load(std::memory_order_relaxed);
}

void ParametricEq::setPreampDb(float db) {
    const float clamped = std::clamp(db, -24.0f, 12.0f);
    if (std::fabs(clamped - mPreampDb.load(std::memory_order_relaxed)) > 1e-5f) {
        mPreampDb.store(clamped, std::memory_order_relaxed);
        mConfigGen.fetch_add(1, std::memory_order_release);
    }
}

void ParametricEq::setAutoPreamp(bool enabled) {
    if (enabled != mAutoPreamp.load(std::memory_order_relaxed)) {
        mAutoPreamp.store(enabled, std::memory_order_relaxed);
        mConfigGen.fetch_add(1, std::memory_order_release);
    }
}

void ParametricEq::setMaxGainDb(float maxAbsDb) {
    const float clamped = std::clamp(maxAbsDb, 15.0f, 24.0f);
    if (std::fabs(clamped - mMaxGainDb.load(std::memory_order_relaxed)) > 1e-5f) {
        mMaxGainDb.store(clamped, std::memory_order_relaxed);
        mConfigGen.fetch_add(1, std::memory_order_release);
    }
}

float ParametricEq::computeMaxPositiveBoostDb() const {
    // Sample 64 log-spaced frequencies from 20 Hz to min(20 kHz, 0.48 * sr).
    const double minF = 20.0;
    const double maxF = std::min(20000.0, mSampleRate * 0.48);
    const double ratio = std::pow(maxF / minF, 1.0 / 63.0);
    double maxDb = 0.0;
    double f = minF;
    for (int i = 0; i < 64; ++i) {
        double sumDb = 0.0;
        for (int b = 0; b < kNumBands; ++b) {
            sumDb += mFilters[static_cast<size_t>(b)].magnitudeDb(f, mSampleRate);
        }
        if (sumDb > maxDb) maxDb = sumDb;
        f *= ratio;
    }
    return static_cast<float>(maxDb);
}

void ParametricEq::updateCoeffsFromAtomics(bool immediate) {
    const float maxAbs = std::clamp(mMaxGainDb.load(std::memory_order_relaxed), 15.0f, 24.0f);
    for (int i = 0; i < kNumBands; ++i) {
        const auto& p = mBandParams[static_cast<size_t>(i)];
        const bool enabled = p.enabled.load(std::memory_order_relaxed);
        const BiquadType type = enabled ? static_cast<BiquadType>(p.type.load(std::memory_order_relaxed))
                                        : BiquadType::Bypass;
        const double freq = static_cast<double>(p.freqHz.load(std::memory_order_relaxed));
        const double gain = static_cast<double>(std::clamp(p.gainDb.load(std::memory_order_relaxed), -maxAbs, maxAbs));
        const double q = static_cast<double>(p.q.load(std::memory_order_relaxed));
        mFilters[static_cast<size_t>(i)].configure(type, mSampleRate, freq, q, gain, immediate);
    }

    float effPreamp = mPreampDb.load(std::memory_order_relaxed);
    if (mAutoPreamp.load(std::memory_order_relaxed)) {
        const float maxBoost = computeMaxPositiveBoostDb();
        effPreamp -= std::min(0.4f * std::max(0.0f, maxBoost), 4.0f);
    }
    effPreamp = std::clamp(effPreamp, -36.0f, 12.0f);
    mEffectivePreampDb.store(effPreamp, std::memory_order_relaxed);
    mPreampSmooth.setTarget(dbToLinearD(static_cast<double>(effPreamp)));
}

void ParametricEq::process(float* interleavedStereo, int frames) {
    if (!interleavedStereo || frames <= 0) return;

    int offset = 0;
    while (offset < frames) {
        const int chunk = std::min(frames - offset, mMaxFrames);
        processChunk(interleavedStereo + offset * 2, chunk);
        offset += chunk;
    }
}

void ParametricEq::processChunk(float* buf, int frames) {
    const uint32_t gen = mConfigGen.load(std::memory_order_acquire);
    if (gen != mLastAppliedGen) {
        updateCoeffsFromAtomics(false);
        mLastAppliedGen = gen;
    }

    mBypassFader.setBypass(isBypassed());
    if (mBypassFader.isFullyBypassed()) {
        mPreampSmooth.skip(frames);
        return;
    }

    const bool crossfading = !mBypassFader.isFullyActive();
    if (crossfading) {
        std::memcpy(mDryBuf.data(), buf, static_cast<size_t>(frames) * 2 * sizeof(float));
    }

    // Check if strictly identity (0 dB preamp, no smoothing, all bands flat) -> fast transparent pass.
    if (!crossfading && !mPreampSmooth.isSmoothing() &&
        std::fabs(mPreampSmooth.current() - 1.0) < 1e-7) {
        bool allIdentity = true;
        for (int b = 0; b < kNumBands; ++b) {
            const auto& c = mFilters[static_cast<size_t>(b)].currentCoeffs();
            const auto& t = mFilters[static_cast<size_t>(b)].targetCoeffs();
            if (!(c.b0 == 1.0 && c.b1 == 0.0 && c.b2 == 0.0 && c.a1 == 0.0 && c.a2 == 0.0 &&
                  t.b0 == 1.0 && t.b1 == 0.0 && t.b2 == 0.0 && t.a1 == 0.0 && t.a2 == 0.0)) {
                allIdentity = false;
                break;
            }
        }
        if (allIdentity) return;
    }

    // Apply smoothed preamp
    for (int i = 0; i < frames; ++i) {
        const float g = mPreampSmooth.nextF();
        buf[2 * i] *= g;
        buf[2 * i + 1] *= g;
    }

    // Cascade all 20 biquads
    for (int b = 0; b < kNumBands; ++b) {
        mFilters[static_cast<size_t>(b)].processStereo(buf, frames);
    }

    if (crossfading) {
        for (int i = 0; i < frames; ++i) {
            const float wet = mBypassFader.nextWet();
            const float dry = 1.0f - wet;
            buf[2 * i] = buf[2 * i] * wet + mDryBuf[2 * i] * dry;
            buf[2 * i + 1] = buf[2 * i + 1] * wet + mDryBuf[2 * i + 1] * dry;
        }
    }

    if (!sanitizeStereoBlock(buf, frames)) {
        reset();
    }
}

float ParametricEq::magnitudeDb(float freqHz) const {
    const double sr = mSampleRate > 1.0 ? mSampleRate : 48000.0;
    double sumDb = static_cast<double>(mEffectivePreampDb.load(std::memory_order_relaxed));
    const float maxAbs = std::clamp(mMaxGainDb.load(std::memory_order_relaxed), 15.0f, 24.0f);
    for (int i = 0; i < kNumBands; ++i) {
        const auto& p = mBandParams[static_cast<size_t>(i)];
        if (!p.enabled.load(std::memory_order_relaxed)) continue;
        const auto type = static_cast<BiquadType>(p.type.load(std::memory_order_relaxed));
        if (type == BiquadType::Bypass) continue;
        const double gain = std::clamp(static_cast<double>(p.gainDb.load(std::memory_order_relaxed)),
                                       static_cast<double>(-maxAbs), static_cast<double>(maxAbs));
        const BiquadCoeffs c = BiquadCoeffs::compute(
            type, sr, static_cast<double>(p.freqHz.load(std::memory_order_relaxed)),
            static_cast<double>(p.q.load(std::memory_order_relaxed)), gain);
        Biquad tmp;
        tmp.setCoeffsImmediate(c);
        sumDb += tmp.magnitudeDb(static_cast<double>(freqHz), sr);
    }
    return static_cast<float>(sumDb);
}

void ParametricEq::getResponseCurve(const float* freqsHz, float* outDb, int count) const {
    if (!freqsHz || !outDb || count <= 0) return;
    for (int i = 0; i < count; ++i) {
        outDb[i] = magnitudeDb(freqsHz[i]);
    }
}

}  // namespace saturn
