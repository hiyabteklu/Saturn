#pragma once
// ReverbDsp: 8-line Hadamard FDN algorithmic reverb (docs/PARITY_PLAN.md §3.3 & EFFECT_MODES.md §5).
// Modes: Room, Hall, Stage, Stadium, Plate, Cathedral.
// Independent of ConvolverDsp; zero allocations after prepare(); dry path bit-exact at level=0.

#include <array>
#include <atomic>
#include <vector>

#include "DspModule.h"
#include "SignatureTables.h"
#include "Smoothed.h"

namespace saturn {

class ReverbDsp : public DspModule {
public:
    void prepare(double sampleRate, int maxFrames) override;
    void process(float* interleavedStereo, int frames) override;
    void reset() override;
    const char* name() const override { return "ReverbDsp"; }

    void setMode(ReverbMode mode);
    void setLevel(float pct0to100);  // wet/dry 0..100
    void setDepth(float pct0to100);  // decay trim 0..100 (50 = nominal RT60)

    ReverbMode mode() const { return static_cast<ReverbMode>(mMode.load(std::memory_order_relaxed)); }

private:
    void updateCoeffs();
    void processChunk(float* buf, int frames);

    struct Allpass {
        std::vector<float> buf;
        int pos = 0;
        float g = 0.5f;
        inline float process(float x) {
            const float d = buf[static_cast<size_t>(pos)];
            const float y = -g * x + d;
            buf[static_cast<size_t>(pos)] = x + g * y;
            pos = (pos + 1) % static_cast<int>(buf.size());
            return y;
        }
        void clear() { std::fill(buf.begin(), buf.end(), 0.0f); pos = 0; }
    };

    std::atomic<int> mMode{static_cast<int>(ReverbMode::Room)};
    std::atomic<float> mLevel{25.0f};
    std::atomic<float> mDepth{50.0f};
    std::atomic<uint32_t> mConfigGen{1};
    uint32_t mLastAppliedGen = 0;

    std::vector<float> mPreDelayBuf;
    int mPreDelayWrite = 0;
    int mPreDelaySamples = 0;

    std::array<Allpass, 4> mDiffL, mDiffR;
    std::array<std::vector<float>, 8> mLines;
    std::array<int, 8> mLineLen{};
    std::array<int, 8> mLinePos{};
    std::array<double, 8> mLpState{};
    std::array<double, 8> mLineGain{};
    double mDampCoeff = 0.5;
    double mModPhase = 0.0;

    LinearSmoothed mWetSmooth;
    BypassFader mBypassFader;
};

}  // namespace saturn
