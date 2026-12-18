#pragma once
// RBJ Audio EQ Cookbook Biquad filter with 64-bit double state variables
// and per-block coefficient interpolation to eliminate zipper noise.

#include <cmath>

namespace saturn {

enum class BiquadType : int {
    Bypass = 0,
    Peaking = 1,
    LowShelf = 2,
    HighShelf = 3,
    LowPass = 4,
    HighPass = 5,
    Notch = 6,
    BandPass = 7,
    AllPass = 8
};

struct BiquadCoeffs {
    double b0 = 1.0, b1 = 0.0, b2 = 0.0;
    double a1 = 0.0, a2 = 0.0;

    static BiquadCoeffs identity() { return BiquadCoeffs{}; }

    static BiquadCoeffs compute(BiquadType type, double sampleRate, double freqHz,
                                double q, double gainDb);

    bool approxEqual(const BiquadCoeffs& o, double eps = 1e-12) const {
        return std::fabs(b0 - o.b0) < eps && std::fabs(b1 - o.b1) < eps &&
               std::fabs(b2 - o.b2) < eps && std::fabs(a1 - o.a1) < eps &&
               std::fabs(a2 - o.a2) < eps;
    }
};

class Biquad {
public:
    void setCoeffsImmediate(const BiquadCoeffs& c) {
        mCur = c;
        mTarget = c;
        mDirty = false;
    }

    void setCoeffs(const BiquadCoeffs& c) {
        if (!c.approxEqual(mTarget)) {
            mTarget = c;
            mDirty = true;
        }
    }

    void configure(BiquadType type, double sampleRate, double freqHz, double q, double gainDb,
                   bool immediate = false) {
        const BiquadCoeffs c = BiquadCoeffs::compute(type, sampleRate, freqHz, q, gainDb);
        if (immediate) {
            setCoeffsImmediate(c);
        } else {
            setCoeffs(c);
        }
    }

    void reset() {
        s1L = s2L = s1R = s2R = 0.0;
    }

    // Single-sample stereo processing (no interpolation).
    inline void processSampleStereo(double& l, double& r) {
        const double outL = mCur.b0 * l + s1L;
        s1L = mCur.b1 * l - mCur.a1 * outL + s2L;
        s2L = mCur.b2 * l - mCur.a2 * outL;

        const double outR = mCur.b0 * r + s1R;
        s1R = mCur.b1 * r - mCur.a1 * outR + s2R;
        s2R = mCur.b2 * r - mCur.a2 * outR;

        l = outL;
        r = outR;
    }

    // Single-sample mono processing (uses L state).
    inline double processSampleMono(double x) {
        const double y = mCur.b0 * x + s1L;
        s1L = mCur.b1 * x - mCur.a1 * y + s2L;
        s2L = mCur.b2 * x - mCur.a2 * y;
        return y;
    }

    // In-place stereo block processing with per-sample coefficient interpolation when changed.
    void processStereo(float* interleavedStereo, int frames);

    // Flush tiny denormals in state registers (call once per block).
    void flushState();

    // Magnitude response in dB at freqHz for the target coefficients.
    double magnitudeDb(double freqHz, double sampleRate) const;

    const BiquadCoeffs& currentCoeffs() const { return mCur; }
    const BiquadCoeffs& targetCoeffs() const { return mTarget; }

private:
    BiquadCoeffs mCur;
    BiquadCoeffs mTarget;
    bool mDirty = false;
    double s1L = 0.0, s2L = 0.0;
    double s1R = 0.0, s2R = 0.0;
};

}  // namespace saturn
