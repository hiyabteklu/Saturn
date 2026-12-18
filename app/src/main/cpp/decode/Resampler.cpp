#include "Resampler.h"

#include <algorithm>
#include <cmath>
#include <cstring>

namespace saturn {

namespace {
constexpr double kPi = 3.1415926535897932384626433832795;

double sinc(double x) {
    if (std::fabs(x) < 1e-12) return 1.0;
    const double px = kPi * x;
    return std::sin(px) / px;
}
}  // namespace

double Resampler::besselI0(double x) {
    // Series expansion accurate to < 1e-15 across typical Kaiser beta range (0..18).
    const double y = (x * 0.5) * (x * 0.5);
    double sum = 1.0;
    double term = 1.0;
    for (int k = 1; k < 50; ++k) {
        term *= y / (static_cast<double>(k) * static_cast<double>(k));
        sum += term;
        if (term < sum * 1e-16) break;
    }
    return sum;
}

double Resampler::kaiserWindow(double n, double halfLen, double beta) {
    const double r = n / halfLen;
    if (std::fabs(r) >= 1.0) return 0.0;
    return besselI0(beta * std::sqrt(1.0 - r * r)) / besselI0(beta);
}

void Resampler::prepare(double inRate, double outRate, int halfTaps, int numPhases) {
    mInRate = inRate > 1.0 ? inRate : 48000.0;
    mOutRate = outRate > 1.0 ? outRate : 48000.0;
    mRatio = mInRate / mOutRate;
    mBypass = std::fabs(mInRate - mOutRate) < 1e-3;

    if (mBypass) {
        mHalfTaps = 0;
        mTaps = 0;
        mNumPhases = 0;
        mCoeffs.clear();
        mHistory.clear();
        reset();
        return;
    }

    // Scale taps slightly when downsampling aggressively so stopband stays >= 120 dB.
    const double cutoffScale = (mRatio > 1.0) ? (1.0 / mRatio) : 1.0;
    const int minHalf = static_cast<int>(std::ceil(halfTaps / std::max(0.125, cutoffScale)));
    mHalfTaps = std::clamp(std::max(halfTaps, minHalf), 16, 128);
    mTaps = mHalfTaps * 2;
    mNumPhases = std::clamp(numPhases, 64, 512);

    // Kaiser beta ~12.5 gives >120 dB stopband attenuation (with slight margin for interpolation).
    const double beta = 12.5;
    // Slight cutoff guard band below Nyquist to suppress transition-band aliasing.
    const double fc = 0.90 * cutoffScale;

    mCoeffs.assign(static_cast<size_t>(mNumPhases + 1) * static_cast<size_t>(mTaps), 0.0);
    const double halfLen = static_cast<double>(mHalfTaps);

    for (int p = 0; p <= mNumPhases; ++p) {
        const double frac = static_cast<double>(p) / static_cast<double>(mNumPhases);
        double* row = mCoeffs.data() + static_cast<size_t>(p) * static_cast<size_t>(mTaps);
        double sum = 0.0;
        for (int t = 0; t < mTaps; ++t) {
            const double x = static_cast<double>(t - mHalfTaps) - frac + 1.0;
            const double w = kaiserWindow(x, halfLen, beta);
            const double h = fc * sinc(fc * x) * w;
            row[t] = h;
            sum += h;
        }
        // Normalize DC gain of every phase to exactly 1.0
        if (std::fabs(sum) > 1e-12) {
            const double invSum = 1.0 / sum;
            for (int t = 0; t < mTaps; ++t) row[t] *= invSum;
        }
    }

    mHistory.assign(static_cast<size_t>(mTaps) * 2, 0.0f);
    reset();
}

void Resampler::reset() {
    if (!mHistory.empty()) {
        std::fill(mHistory.begin(), mHistory.end(), 0.0f);
    }
    mHistoryFill = 0;
    mPhasePos = 0.0;
}

int Resampler::estimateOutputFrames(int inFrames) const {
    if (inFrames <= 0) return 0;
    if (mBypass) return inFrames;
    return static_cast<int>(std::ceil(static_cast<double>(inFrames) / mRatio)) + mTaps;
}

int Resampler::process(const float* inStereo, int inFrames, int& inConsumed,
                       float* outStereo, int maxOutFrames) {
    inConsumed = 0;
    if (!outStereo || maxOutFrames <= 0) return 0;
    if (mBypass) {
        const int n = std::min(std::max(0, inFrames), maxOutFrames);
        if (n > 0 && inStereo) {
            std::memcpy(outStereo, inStereo, static_cast<size_t>(n) * 2 * sizeof(float));
        }
        inConsumed = n;
        return n;
    }

    if (!inStereo || inFrames <= 0) return 0;

    // Virtual combined stream = mHistory[0..mTaps-1] followed by inStereo[0..inFrames-1].
    // Center sample for phasePos = k is at index k in virtual stream; needs indices
    // [k - mHalfTaps + 1 .. k + mHalfTaps]. So wait until totalAvail > floor(pos) + mHalfTaps.
    const int histLen = mTaps;
    const int totalLen = histLen + inFrames;
    const double maxCenter = static_cast<double>(totalLen - mHalfTaps - 1);

    int outWritten = 0;
    double pos = static_cast<double>(mHalfTaps) + mPhasePos;

    while (outWritten < maxOutFrames && pos <= maxCenter) {
        const int idx = static_cast<int>(std::floor(pos));
        const double frac = pos - static_cast<double>(idx);
        const double phaseF = frac * static_cast<double>(mNumPhases);
        const int p0 = std::clamp(static_cast<int>(phaseF), 0, mNumPhases - 1);
        const double alpha = phaseF - static_cast<double>(p0);

        const double* c0 = mCoeffs.data() + static_cast<size_t>(p0) * static_cast<size_t>(mTaps);
        const double* c1 = c0 + mTaps;

        double accL = 0.0;
        double accR = 0.0;
        const int base = idx - mHalfTaps + 1;

        for (int t = 0; t < mTaps; ++t) {
            const int sIdx = base + t;
            const double w = c0[t] + alpha * (c1[t] - c0[t]);
            float sL = 0.0f;
            float sR = 0.0f;
            if (sIdx < histLen) {
                sL = mHistory[static_cast<size_t>(sIdx) * 2];
                sR = mHistory[static_cast<size_t>(sIdx) * 2 + 1];
            } else {
                const int inIdx = sIdx - histLen;
                sL = inStereo[inIdx * 2];
                sR = inStereo[inIdx * 2 + 1];
            }
            accL += static_cast<double>(sL) * w;
            accR += static_cast<double>(sR) * w;
        }

        outStereo[outWritten * 2] = static_cast<float>(accL);
        outStereo[outWritten * 2 + 1] = static_cast<float>(accR);
        ++outWritten;
        pos += mRatio;
    }

    // Determine how many input frames we can consume while preserving the tail needed for next call.
    const int keepStart = std::max(0, static_cast<int>(std::floor(pos)) - mHalfTaps);
    const int consumedVirtual = std::min(inFrames, keepStart);
    // Actually we always slide the history window by `inFrames` if all input fits or consumed <= inFrames.
    const int slide = (outWritten < maxOutFrames) ? inFrames
                                                  : std::clamp(keepStart, 0, inFrames);

    // Shift history left by `slide` frames and append from inStereo.
    if (slide >= histLen) {
        const int srcStart = slide - histLen;
        std::memcpy(mHistory.data(), inStereo + srcStart * 2,
                    static_cast<size_t>(histLen) * 2 * sizeof(float));
    } else if (slide > 0) {
        const int keep = histLen - slide;
        std::memmove(mHistory.data(), mHistory.data() + slide * 2,
                     static_cast<size_t>(keep) * 2 * sizeof(float));
        std::memcpy(mHistory.data() + keep * 2, inStereo,
                    static_cast<size_t>(slide) * 2 * sizeof(float));
    }

    mPhasePos = (pos - static_cast<double>(mHalfTaps)) - static_cast<double>(slide);
    (void)consumedVirtual;
    inConsumed = slide;
    return outWritten;
}

std::vector<float> Resampler::resampleBuffer(const float* inStereo, int inFrames,
                                             double inRate, double outRate) {
    if (!inStereo || inFrames <= 0) return {};
    if (std::fabs(inRate - outRate) < 1e-3) {
        return std::vector<float>(inStereo, inStereo + static_cast<size_t>(inFrames) * 2);
    }

    Resampler rs;
    rs.prepare(inRate, outRate, 32, 256);

    // Feed input plus trailing zero pad to flush filter group delay cleanly.
    const int padFrames = rs.mHalfTaps * 2;
    std::vector<float> padded(static_cast<size_t>(inFrames + padFrames) * 2, 0.0f);
    std::memcpy(padded.data(), inStereo, static_cast<size_t>(inFrames) * 2 * sizeof(float));

    const int expectedOut = static_cast<int>(std::llround(static_cast<double>(inFrames) * outRate / inRate));
    std::vector<float> out(static_cast<size_t>(rs.estimateOutputFrames(inFrames + padFrames)) * 2, 0.0f);

    int inOff = 0;
    int outOff = 0;
    const int totalIn = inFrames + padFrames;
    while (inOff < totalIn && outOff < static_cast<int>(out.size() / 2)) {
        int consumed = 0;
        const int wrote = rs.process(padded.data() + inOff * 2, totalIn - inOff, consumed,
                                     out.data() + outOff * 2,
                                     static_cast<int>(out.size() / 2) - outOff);
        outOff += wrote;
        if (consumed == 0 && wrote == 0) break;
        inOff += consumed;
    }

    // Trim initial filter delay (~mHalfTaps / ratio) and match expected output length.
    const int delayOut = std::clamp(static_cast<int>(std::llround(static_cast<double>(rs.mHalfTaps) / rs.mRatio)),
                                    0, outOff);
    const int avail = std::max(0, outOff - delayOut);
    const int finalFrames = std::min(expectedOut > 0 ? expectedOut : avail, avail);
    std::vector<float> result(static_cast<size_t>(finalFrames) * 2, 0.0f);
    if (finalFrames > 0) {
        std::memcpy(result.data(), out.data() + delayOut * 2,
                    static_cast<size_t>(finalFrames) * 2 * sizeof(float));
    }
    return result;
}

}  // namespace saturn
