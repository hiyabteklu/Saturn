#pragma once
// High-quality polyphase windowed-sinc (Kaiser) stereo resampler.
// Coefficients computed in double precision for >= 120 dB stopband attenuation.
// Bypassed with zero overhead when inputRate == outputRate.

#include <cstddef>
#include <vector>

namespace saturn {

class Resampler {
public:
    Resampler() = default;

    // Configure sample rates. Precomputes Kaiser-sinc polyphase filter bank.
    // numPhases: interpolation phases (default 256 -> negligible phase jitter).
    // halfTaps: taps on each side of center per phase (default 32 -> 64-tap sinc).
    void prepare(double inRate, double outRate, int halfTaps = 32, int numPhases = 256);

    void reset();

    bool isBypassed() const { return mBypass; }
    double inRate() const { return mInRate; }
    double outRate() const { return mOutRate; }
    double ratio() const { return mRatio; }  // inRate / outRate

    // Streaming stereo float32 resample.
    // Consumes up to inFrames from inStereo, writes up to maxOutFrames to outStereo.
    // Updates inConsumed with number of input frames consumed.
    // Returns number of output frames written.
    int process(const float* inStereo, int inFrames, int& inConsumed,
                float* outStereo, int maxOutFrames);

    // Convenience one-shot helper for resampling a whole stereo buffer (e.g. Convolver IR).
    static std::vector<float> resampleBuffer(const float* inStereo, int inFrames,
                                             double inRate, double outRate);

    // Helper for computing exact output frame estimate.
    int estimateOutputFrames(int inFrames) const;

private:
    static double besselI0(double x);
    static double kaiserWindow(double n, double halfLen, double beta);

    double mInRate = 48000.0;
    double mOutRate = 48000.0;
    double mRatio = 1.0;  // inFrames per outFrame
    bool mBypass = true;

    int mHalfTaps = 32;
    int mTaps = 64;
    int mNumPhases = 256;

    // Flat polyphase table: (numPhases + 1) * mTaps doubles for linear interp between phases
    std::vector<double> mCoeffs;

    // History buffer storing interleaved stereo tail of previous input
    std::vector<float> mHistory;
    int mHistoryFill = 0;  // valid frames currently in mHistory
    double mPhasePos = 0.0;
};

}  // namespace saturn
