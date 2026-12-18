#pragma once
// SpatialDsp: M/S stereo width (0-200%) with Side high-passed at 200 Hz
// (keeps bass strictly centered/mono-compatible) + headphone crossfeed with
// ITD delay (0.3-0.6 ms) and head-shadow shelf filtering + distance control.
// Bypass-transparent.

#include <atomic>
#include <vector>

#include "Biquad.h"
#include "DspModule.h"
#include "Smoothed.h"

namespace saturn {

class SpatialDsp : public DspModule {
public:
    void prepare(double sampleRate, int maxFrames) override;
    void process(float* interleavedStereo, int frames) override;
    void reset() override;
    const char* name() const override { return "SpatialDsp"; }

    // M/S stereo width (0.0 = mono, 1.0 = natural, 2.0 = wide). Default 1.0.
    void setWidth(float width);
    float width() const { return mWidth.load(std::memory_order_relaxed); }

    // Crossfeed amount (0.0 .. 1.0, default 0.0).
    void setCrossfeed(float amount);
    float crossfeed() const { return mCrossfeed.load(std::memory_order_relaxed); }

    // Perceived distance (0.0 .. 1.0, adjusts ITD 0.3..0.6 ms and air shelf). Default 0.3.
    void setDistance(float amount);
    float distance() const { return mDistance.load(std::memory_order_relaxed); }

private:
    void processChunk(float* buf, int frames);
    float readDelayFrac(const std::vector<float>& ring, int writePos, double delaySamples) const;

    std::atomic<float> mWidth{1.0f};
    std::atomic<float> mCrossfeed{0.0f};
    std::atomic<float> mDistance{0.3f};

    Biquad mSideHp;         // 200 Hz HP on Side keeps bass tight & mono-compatible
    Biquad mSideLp;         // 200 Hz LP on Side passes untouched (1.0x)
    Biquad mShadowL;        // head-shadow high shelf for R->L crossfeed
    Biquad mShadowR;        // head-shadow high shelf for L->R crossfeed
    Biquad mAirShelf;       // gentle distance high shelf

    int mDelayCap = 128;
    int mWritePos = 0;
    std::vector<float> mDelayL;
    std::vector<float> mDelayR;

    LinearSmoothed mWidthSmooth;
    LinearSmoothed mCrossSmooth;
    LinearSmoothed mDistSmooth;
    BypassFader mBypassFader;
    std::vector<float> mDryBuf;
};

}  // namespace saturn
