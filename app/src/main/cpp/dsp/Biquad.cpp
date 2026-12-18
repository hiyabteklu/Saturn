#include "Biquad.h"

#include <algorithm>
#include <cmath>

#include "DspModule.h"

namespace saturn {

namespace {
constexpr double kTwoPi = 6.283185307179586476925286766559;
constexpr double kSqrt2 = 1.4142135623730950488016887242097;
}  // namespace

BiquadCoeffs BiquadCoeffs::compute(BiquadType type, double sampleRate, double freqHz,
                                   double q, double gainDb) {
    if (type == BiquadType::Bypass || sampleRate <= 1.0) {
        return BiquadCoeffs::identity();
    }

    const double nyquist = sampleRate * 0.5;
    const double fc = std::clamp(freqHz, 5.0, nyquist * 0.99);
    const double safeQ = std::clamp(q, 0.05, 40.0);
    const double safeGain = std::clamp(gainDb, -36.0, 36.0);

    const double w0 = kTwoPi * fc / sampleRate;
    const double cosW0 = std::cos(w0);
    const double sinW0 = std::sin(w0);
    const double alpha = sinW0 / (2.0 * safeQ);
    const double A = std::pow(10.0, safeGain / 40.0);  // sqrt(10^(dB/20))

    double b0 = 1.0, b1 = 0.0, b2 = 0.0;
    double a0 = 1.0, a1 = 0.0, a2 = 0.0;

    switch (type) {
        case BiquadType::Peaking: {
            if (std::fabs(safeGain) < 1e-6) return BiquadCoeffs::identity();
            b0 = 1.0 + alpha * A;
            b1 = -2.0 * cosW0;
            b2 = 1.0 - alpha * A;
            a0 = 1.0 + alpha / A;
            a1 = -2.0 * cosW0;
            a2 = 1.0 - alpha / A;
            break;
        }
        case BiquadType::LowShelf: {
            if (std::fabs(safeGain) < 1e-6) return BiquadCoeffs::identity();
            // S-slope derived from Q for smooth continuous control
            const double twoSqrtAAlpha = 2.0 * std::sqrt(A) * (sinW0 / (2.0 * (safeQ / kSqrt2)));
            b0 = A * ((A + 1.0) - (A - 1.0) * cosW0 + twoSqrtAAlpha);
            b1 = 2.0 * A * ((A - 1.0) - (A + 1.0) * cosW0);
            b2 = A * ((A + 1.0) - (A - 1.0) * cosW0 - twoSqrtAAlpha);
            a0 = (A + 1.0) + (A - 1.0) * cosW0 + twoSqrtAAlpha;
            a1 = -2.0 * ((A - 1.0) + (A + 1.0) * cosW0);
            a2 = (A + 1.0) + (A - 1.0) * cosW0 - twoSqrtAAlpha;
            break;
        }
        case BiquadType::HighShelf: {
            if (std::fabs(safeGain) < 1e-6) return BiquadCoeffs::identity();
            const double twoSqrtAAlpha = 2.0 * std::sqrt(A) * (sinW0 / (2.0 * (safeQ / kSqrt2)));
            b0 = A * ((A + 1.0) + (A - 1.0) * cosW0 + twoSqrtAAlpha);
            b1 = -2.0 * A * ((A - 1.0) + (A + 1.0) * cosW0);
            b2 = A * ((A + 1.0) + (A - 1.0) * cosW0 - twoSqrtAAlpha);
            a0 = (A + 1.0) - (A - 1.0) * cosW0 + twoSqrtAAlpha;
            a1 = 2.0 * ((A - 1.0) - (A + 1.0) * cosW0);
            a2 = (A + 1.0) - (A - 1.0) * cosW0 - twoSqrtAAlpha;
            break;
        }
        case BiquadType::LowPass: {
            b0 = (1.0 - cosW0) * 0.5;
            b1 = 1.0 - cosW0;
            b2 = (1.0 - cosW0) * 0.5;
            a0 = 1.0 + alpha;
            a1 = -2.0 * cosW0;
            a2 = 1.0 - alpha;
            break;
        }
        case BiquadType::HighPass: {
            b0 = (1.0 + cosW0) * 0.5;
            b1 = -(1.0 + cosW0);
            b2 = (1.0 + cosW0) * 0.5;
            a0 = 1.0 + alpha;
            a1 = -2.0 * cosW0;
            a2 = 1.0 - alpha;
            break;
        }
        case BiquadType::Notch: {
            b0 = 1.0;
            b1 = -2.0 * cosW0;
            b2 = 1.0;
            a0 = 1.0 + alpha;
            a1 = -2.0 * cosW0;
            a2 = 1.0 - alpha;
            break;
        }
        case BiquadType::BandPass: {
            b0 = alpha;
            b1 = 0.0;
            b2 = -alpha;
            a0 = 1.0 + alpha;
            a1 = -2.0 * cosW0;
            a2 = 1.0 - alpha;
            break;
        }
        case BiquadType::AllPass: {
            b0 = 1.0 - alpha;
            b1 = -2.0 * cosW0;
            b2 = 1.0 + alpha;
            a0 = 1.0 + alpha;
            a1 = -2.0 * cosW0;
            a2 = 1.0 - alpha;
            break;
        }
        case BiquadType::Bypass:
        default:
            return BiquadCoeffs::identity();
    }

    const double invA0 = 1.0 / a0;
    BiquadCoeffs c;
    c.b0 = b0 * invA0;
    c.b1 = b1 * invA0;
    c.b2 = b2 * invA0;
    c.a1 = a1 * invA0;
    c.a2 = a2 * invA0;
    return c;
}

void Biquad::processStereo(float* interleavedStereo, int frames) {
    if (frames <= 0) return;

    if (!mDirty) {
        const double b0 = mCur.b0, b1 = mCur.b1, b2 = mCur.b2;
        const double a1 = mCur.a1, a2 = mCur.a2;
        // Fast path if identity
        if (b0 == 1.0 && b1 == 0.0 && b2 == 0.0 && a1 == 0.0 && a2 == 0.0) {
            return;
        }
        double l1 = s1L, l2 = s2L, r1 = s1R, r2 = s2R;
        for (int i = 0; i < frames; ++i) {
            const double xL = static_cast<double>(interleavedStereo[2 * i]);
            const double yL = b0 * xL + l1;
            l1 = b1 * xL - a1 * yL + l2;
            l2 = b2 * xL - a2 * yL;
            interleavedStereo[2 * i] = static_cast<float>(yL);

            const double xR = static_cast<double>(interleavedStereo[2 * i + 1]);
            const double yR = b0 * xR + r1;
            r1 = b1 * xR - a1 * yR + r2;
            r2 = b2 * xR - a2 * yR;
            interleavedStereo[2 * i + 1] = static_cast<float>(yR);
        }
        s1L = flushDenormal(l1);
        s2L = flushDenormal(l2);
        s1R = flushDenormal(r1);
        s2R = flushDenormal(r2);
        return;
    }

    // Interpolate coefficients linearly across this block (avoids zipper noise).
    const double invN = 1.0 / static_cast<double>(frames);
    const double db0 = (mTarget.b0 - mCur.b0) * invN;
    const double db1 = (mTarget.b1 - mCur.b1) * invN;
    const double db2 = (mTarget.b2 - mCur.b2) * invN;
    const double da1 = (mTarget.a1 - mCur.a1) * invN;
    const double da2 = (mTarget.a2 - mCur.a2) * invN;

    double b0 = mCur.b0, b1 = mCur.b1, b2 = mCur.b2;
    double a1 = mCur.a1, a2 = mCur.a2;
    double l1 = s1L, l2 = s2L, r1 = s1R, r2 = s2R;

    for (int i = 0; i < frames; ++i) {
        b0 += db0; b1 += db1; b2 += db2;
        a1 += da1; a2 += da2;

        const double xL = static_cast<double>(interleavedStereo[2 * i]);
        const double yL = b0 * xL + l1;
        l1 = b1 * xL - a1 * yL + l2;
        l2 = b2 * xL - a2 * yL;
        interleavedStereo[2 * i] = static_cast<float>(yL);

        const double xR = static_cast<double>(interleavedStereo[2 * i + 1]);
        const double yR = b0 * xR + r1;
        r1 = b1 * xR - a1 * yR + r2;
        r2 = b2 * xR - a2 * yR;
        interleavedStereo[2 * i + 1] = static_cast<float>(yR);
    }

    mCur = mTarget;
    mDirty = false;
    s1L = flushDenormal(l1);
    s2L = flushDenormal(l2);
    s1R = flushDenormal(r1);
    s2R = flushDenormal(r2);
}

void Biquad::flushState() {
    s1L = flushDenormal(s1L);
    s2L = flushDenormal(s2L);
    s1R = flushDenormal(s1R);
    s2R = flushDenormal(s2R);
}

double Biquad::magnitudeDb(double freqHz, double sampleRate) const {
    if (sampleRate <= 1.0) return 0.0;
    const double w = kTwoPi * std::clamp(freqHz, 1.0, sampleRate * 0.4999) / sampleRate;
    const double cosW = std::cos(w);
    const double sinW = std::sin(w);
    const double cos2W = std::cos(2.0 * w);
    const double sin2W = std::sin(2.0 * w);

    const double numRe = mTarget.b0 + mTarget.b1 * cosW + mTarget.b2 * cos2W;
    const double numIm = -(mTarget.b1 * sinW + mTarget.b2 * sin2W);
    const double denRe = 1.0 + mTarget.a1 * cosW + mTarget.a2 * cos2W;
    const double denIm = -(mTarget.a1 * sinW + mTarget.a2 * sin2W);

    const double numSq = numRe * numRe + numIm * numIm;
    const double denSq = denRe * denRe + denIm * denIm;
    if (denSq < 1e-24) return 0.0;
    const double mag = std::sqrt(std::max(1e-24, numSq / denSq));
    return 20.0 * std::log10(mag);
}

}  // namespace saturn
