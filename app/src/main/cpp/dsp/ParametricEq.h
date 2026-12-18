#pragma once
// 20-band Parametric / 10-band Graphic EQ with 64-bit double Biquad filters,
// preamp, optional auto-preamp headroom protection, and click-free bypass.

#include <array>
#include <atomic>
#include <vector>

#include "Biquad.h"
#include "DspModule.h"
#include "Smoothed.h"

namespace saturn {

struct EqBandConfig {
    BiquadType type = BiquadType::Peaking;
    float freqHz = 1000.0f;
    float gainDb = 0.0f;
    float q = 1.414f;
    bool enabled = true;
};

class ParametricEq : public DspModule {
public:
    static constexpr int kNumBands = 20;
    static constexpr int kNumGraphicBands = 10;
    static constexpr std::array<float, kNumGraphicBands> kIsoFreqs = {
        31.0f, 62.0f, 125.0f, 250.0f, 500.0f,
        1000.0f, 2000.0f, 4000.0f, 8000.0f, 16000.0f
    };

    ParametricEq();

    void prepare(double sampleRate, int maxFrames) override;
    void process(float* interleavedStereo, int frames) override;
    void reset() override;
    const char* name() const override { return "ParametricEq"; }

    // Band parameter setters (thread-safe via atomic dirty flags/snapshots).
    void setBand(int index, BiquadType type, float freqHz, float gainDb, float q, bool enabled = true);
    EqBandConfig getBand(int index) const;

    // Convenience 10-band graphic EQ mapped onto bands 0..9 (ISO centers).
    void setGraphicBand(int index10, float gainDb);
    float getGraphicBand(int index10) const;

    // Preamp in dB (-24..+12) and configurable max per-band boost/cut (15..24 dB).
    void setPreampDb(float db);
    float preampDb() const { return mPreampDb.load(std::memory_order_relaxed); }

    void setAutoPreamp(bool enabled);
    bool autoPreamp() const { return mAutoPreamp.load(std::memory_order_relaxed); }

    void setMaxGainDb(float maxAbsDb);
    float maxGainDb() const { return mMaxGainDb.load(std::memory_order_relaxed); }

    // Returns effective preamp gain in dB (including auto-preamp reduction if enabled).
    float effectivePreampDb() const { return mEffectivePreampDb.load(std::memory_order_relaxed); }

    // Compute total EQ magnitude response (dB, including effective preamp) at freqHz.
    float magnitudeDb(float freqHz) const;
    void getResponseCurve(const float* freqsHz, float* outDb, int count) const;

    void resetBandsFlat();

private:
    struct AtomicBand {
        std::atomic<int> type{static_cast<int>(BiquadType::Peaking)};
        std::atomic<float> freqHz{1000.0f};
        std::atomic<float> gainDb{0.0f};
        std::atomic<float> q{1.414f};
        std::atomic<bool> enabled{true};
    };

    void updateCoeffsFromAtomics(bool immediate);
    void processChunk(float* interleavedStereo, int frames);
    float computeMaxPositiveBoostDb() const;

    std::array<AtomicBand, kNumBands> mBandParams;
    std::array<Biquad, kNumBands> mFilters;

    std::atomic<float> mPreampDb{0.0f};
    std::atomic<bool> mAutoPreamp{false};
    std::atomic<float> mMaxGainDb{15.0f};
    std::atomic<float> mEffectivePreampDb{0.0f};
    std::atomic<uint32_t> mConfigGen{1};
    uint32_t mLastAppliedGen = 0;

    LinearSmoothed mPreampSmooth;
    BypassFader mBypassFader;
    std::vector<float> mDryBuf;
};

}  // namespace saturn
