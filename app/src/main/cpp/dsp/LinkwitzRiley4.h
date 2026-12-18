#pragma once
// 4th-order Linkwitz-Riley (LR4) crossover pair (cascaded 2nd-order Butterworth).
// All state in 64-bit double for flat magnitude sum and phase coherence.

#include "Biquad.h"

namespace saturn {

class LinkwitzRiley4 {
public:
    void configure(double sampleRate, double cutoffHz, bool immediate = false) {
        constexpr double kButterQ = 0.70710678118654752440;  // 1 / sqrt(2)
        mLp1.configure(BiquadType::LowPass, sampleRate, cutoffHz, kButterQ, 0.0, immediate);
        mLp2.configure(BiquadType::LowPass, sampleRate, cutoffHz, kButterQ, 0.0, immediate);
        mHp1.configure(BiquadType::HighPass, sampleRate, cutoffHz, kButterQ, 0.0, immediate);
        mHp2.configure(BiquadType::HighPass, sampleRate, cutoffHz, kButterQ, 0.0, immediate);
    }

    void reset() {
        mLp1.reset();
        mLp2.reset();
        mHp1.reset();
        mHp2.reset();
    }

    void flushState() {
        mLp1.flushState();
        mLp2.flushState();
        mHp1.flushState();
        mHp2.flushState();
    }

    // Split stereo sample (inL, inR) into low (loL, loR) and high (hiL, hiR).
    inline void processStereoSample(double inL, double inR,
                                    double& loL, double& loR,
                                    double& hiL, double& hiR) {
        loL = inL; loR = inR;
        mLp1.processSampleStereo(loL, loR);
        mLp2.processSampleStereo(loL, loR);

        hiL = inL; hiR = inR;
        mHp1.processSampleStereo(hiL, hiR);
        mHp2.processSampleStereo(hiL, hiR);
    }

private:
    Biquad mLp1, mLp2;
    Biquad mHp1, mHp2;
};

}  // namespace saturn
