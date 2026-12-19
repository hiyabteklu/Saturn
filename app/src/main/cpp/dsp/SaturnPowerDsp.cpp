#include "SaturnPowerDsp.h"

#include <algorithm>
#include <cmath>
#include <cstring>

namespace saturn {

double SaturnPowerDsp::tubeShape(double x) {
    // Gentle asymmetric even-harmonic soft saturation (2nd + mild 3rd order)
    const double driven = std::clamp(x * 1.6, -2.5, 2.5);
    const double y = std::tanh(driven) + 0.14 * driven * driven * std::exp(-0.4 * driven * driven);
    return y * 0.62;
}

void SaturnPowerDsp::prepare(double sampleRate, int maxFrames) {
    mSampleRate = sampleRate > 1.0 ? sampleRate : 48000.0;
    mMaxFrames = maxFrames > 0 ? maxFrames : 512;
    mDryBuf.assign(static_cast<size_t>(mMaxFrames) * 2, 0.0f);

    mKWeightShelf.configure(BiquadType::HighShelf, mSampleRate, 1682.0, 0.707, 4.0, true);
    mKWeightHp.configure(BiquadType::HighPass, mSampleRate, 38.0, 0.5, 0.0, true);
    mLoudAlpha = 1.0 - std::exp(-1.0 / (0.300 * mSampleRate));

    mXover1.configure(mSampleRate, 120.0, true);
    mXover2.configure(mSampleRate, 800.0, true);
    mXover3.configure(mSampleRate, 4000.0, true);

    mDynAttack = 1.0 - std::exp(-1.0 / (0.005 * mSampleRate));
    mDynRelFast = 1.0 - std::exp(-1.0 / (0.080 * mSampleRate));
    mDynRelSlow = 1.0 - std::exp(-1.0 / (0.250 * mSampleRate));

    mWarmthHp.configure(BiquadType::HighPass, mSampleRate, 80.0, 0.707, 0.0, true);
    mWarmthLp.configure(BiquadType::LowPass, mSampleRate, 2000.0, 0.707, 0.0, true);
    mWarmthDc.configure(BiquadType::HighPass, mSampleRate, 20.0, 0.707, 0.0, true);

    mSideHp.configure(BiquadType::HighPass, mSampleRate, 200.0, 0.707, 0.0, true);
    mSideLp.configure(BiquadType::LowPass, mSampleRate, 200.0, 0.707, 0.0, true);

    mAmountSmooth.prepare(mSampleRate, 18.0);
    mBypassFader.prepare(mSampleRate, 12.0);

    updateCorrectionFilters(true);
    updateToneFilters(true);
    mContourLow.configure(BiquadType::LowShelf, mSampleRate, 120.0, 0.707, 0.0, true);
    mContourHigh.configure(BiquadType::HighShelf, mSampleRate, 8000.0, 0.707, 0.0, true);

    mAmountSmooth.reset(mAmount.load(std::memory_order_relaxed) * 0.01);
    mBypassFader.reset(isBypassed());
    reset();
}

void SaturnPowerDsp::reset() {
    for (auto& f : mCorrFilters) f.reset();
    mKWeightShelf.reset();
    mKWeightHp.reset();
    mContourLow.reset();
    mContourHigh.reset();
    mXover1.reset();
    mXover2.reset();
    mXover3.reset();
    mBandEnv.fill(0.0);
    mWarmthHp.reset();
    mWarmthLp.reset();
    mWarmthDc.reset();
    mPrevWarmL = 0.0;
    mPrevWarmR = 0.0;
    mSideHp.reset();
    mSideLp.reset();
    mBassShelf.reset();
    mPresenceShelf.reset();
    mLoudMs = 0.01;
    mContourUpdateCtr = 0;
    mBypassFader.reset(isBypassed());
}

void SaturnPowerDsp::setOutputClass(OutputClass cls) {
    const int idx = std::clamp(static_cast<int>(cls), 0, static_cast<int>(OutputClass::Count) - 1);
    if (idx != mOutputClass.load(std::memory_order_relaxed)) {
        mOutputClass.store(idx, std::memory_order_relaxed);
        mConfigGen.fetch_add(1, std::memory_order_release);
    }
}

void SaturnPowerDsp::setMode(PowerMode mode, bool applyDefaults) {
    const int idx = std::clamp(static_cast<int>(mode), 0, static_cast<int>(PowerMode::Count) - 1);
    mMode.store(idx, std::memory_order_relaxed);
    if (applyDefaults) {
        const auto& d = getPowerModeDescriptor(static_cast<PowerMode>(idx));
        mContour.store(d.contour, std::memory_order_relaxed);
        mDynamics.store(d.dynamics, std::memory_order_relaxed);
        mWarmth.store(d.warmth, std::memory_order_relaxed);
        mWidth.store(d.width, std::memory_order_relaxed);
        mPresenceDb.store(d.presenceDb, std::memory_order_relaxed);
        mBassDb.store(d.bassDb, std::memory_order_relaxed);
    }
    mConfigGen.fetch_add(1, std::memory_order_release);
}

void SaturnPowerDsp::setAmount(float pct0to100) {
    mAmount.store(std::clamp(pct0to100, 0.0f, 100.0f), std::memory_order_relaxed);
}
void SaturnPowerDsp::setContour(float pct0to100) {
    mContour.store(std::clamp(pct0to100, 0.0f, 100.0f), std::memory_order_relaxed);
}
void SaturnPowerDsp::setDynamics(float pct0to100) {
    mDynamics.store(std::clamp(pct0to100, 0.0f, 100.0f), std::memory_order_relaxed);
}
void SaturnPowerDsp::setWarmth(float pct0to100) {
    mWarmth.store(std::clamp(pct0to100, 0.0f, 100.0f), std::memory_order_relaxed);
}
void SaturnPowerDsp::setWidth(float pct0to100) {
    mWidth.store(std::clamp(pct0to100, 0.0f, 100.0f), std::memory_order_relaxed);
}
void SaturnPowerDsp::setPresenceDb(float db) {
    const float c = std::clamp(db, -6.0f, 6.0f);
    if (std::fabs(c - mPresenceDb.load(std::memory_order_relaxed)) > 1e-4f) {
        mPresenceDb.store(c, std::memory_order_relaxed);
        mConfigGen.fetch_add(1, std::memory_order_release);
    }
}
void SaturnPowerDsp::setBassDb(float db) {
    const float c = std::clamp(db, -6.0f, 6.0f);
    if (std::fabs(c - mBassDb.load(std::memory_order_relaxed)) > 1e-4f) {
        mBassDb.store(c, std::memory_order_relaxed);
        mConfigGen.fetch_add(1, std::memory_order_release);
    }
}

void SaturnPowerDsp::updateCorrectionFilters(bool immediate) {
    const auto& prof = getOutputClassProfile(static_cast<OutputClass>(mOutputClass.load(std::memory_order_relaxed)));
    mCorrPreampLin = dbToLinear(prof.correctionPreampDb);
    for (int i = 0; i < 6; ++i) {
        if (i < prof.numCorrectionBands) {
            const auto& b = prof.correctionBands[static_cast<size_t>(i)];
            mCorrFilters[static_cast<size_t>(i)].configure(BiquadType::Peaking, mSampleRate, b.freqHz, b.q, b.gainDb, immediate);
        } else {
            mCorrFilters[static_cast<size_t>(i)].configure(BiquadType::Bypass, mSampleRate, 1000.0, 1.0, 0.0, immediate);
        }
    }
}

void SaturnPowerDsp::updateToneFilters(bool immediate) {
    const double bass = static_cast<double>(mBassDb.load(std::memory_order_relaxed));
    const double pres = static_cast<double>(mPresenceDb.load(std::memory_order_relaxed));
    mBassShelf.configure(BiquadType::LowShelf, mSampleRate, 95.0, 0.707, bass, immediate);
    mPresenceShelf.configure(BiquadType::HighShelf, mSampleRate, 3200.0, 0.707, pres, immediate);
}

void SaturnPowerDsp::process(float* interleavedStereo, int frames) {
    if (!interleavedStereo || frames <= 0) return;
    int offset = 0;
    while (offset < frames) {
        const int chunk = std::min(frames - offset, mMaxFrames);
        processChunk(interleavedStereo + offset * 2, chunk);
        offset += chunk;
    }
}

void SaturnPowerDsp::processChunk(float* buf, int frames) {
    const uint32_t gen = mConfigGen.load(std::memory_order_acquire);
    if (gen != mLastAppliedGen) {
        updateCorrectionFilters(false);
        updateToneFilters(false);
        mLastAppliedGen = gen;
    }

    mBypassFader.setBypass(isBypassed());
    if (mBypassFader.isFullyBypassed()) {
        mAmountSmooth.skip(frames);
        return;
    }

    std::memcpy(mDryBuf.data(), buf, static_cast<size_t>(frames) * 2 * sizeof(float));

    const double amtTarget = static_cast<double>(mAmount.load(std::memory_order_relaxed)) * 0.01;
    mAmountSmooth.setTarget(amtTarget);

    const double contourScale = static_cast<double>(mContour.load(std::memory_order_relaxed)) * 0.01;
    const double dynScale = static_cast<double>(mDynamics.load(std::memory_order_relaxed)) * 0.01;
    const double warmthWet = static_cast<double>(mWarmth.load(std::memory_order_relaxed)) * 0.003; // 0..30%
    const double widthGain = 0.2 + static_cast<double>(mWidth.load(std::memory_order_relaxed)) * 0.016; // 0.2..1.8

    for (int i = 0; i < frames; ++i) {
        double l = static_cast<double>(buf[2 * i]) * static_cast<double>(mCorrPreampLin);
        double r = static_cast<double>(buf[2 * i + 1]) * static_cast<double>(mCorrPreampLin);

        // 1. Output correction bands
        for (int b = 0; b < 6; ++b) {
            mCorrFilters[static_cast<size_t>(b)].processSampleStereo(l, r);
        }

        // 2. Dynamic loudness contour (K-weighted RMS detector -> inverse equal-loudness shelves)
        double kl = l, kr = r;
        mKWeightShelf.processSampleStereo(kl, kr);
        mKWeightHp.processSampleStereo(kl, kr);
        const double e = 0.5 * (kl * kl + kr * kr);
        mLoudMs += mLoudAlpha * (e - mLoudMs);
        if ((++mContourUpdateCtr & 63) == 0) {
            const double db = 10.0 * std::log10(std::max(mLoudMs, 1e-10));
            // Below -10 dBFS, grow low shelf (0..+9 dB) and high shelf (0..+6 dB)
            const double deficit = std::clamp((-8.0 - db) / 28.0, 0.0, 1.0);
            const double lowBoost = deficit * 9.0 * contourScale;
            const double highBoost = deficit * 6.0 * contourScale;
            mContourLow.configure(BiquadType::LowShelf, mSampleRate, 120.0, 0.707, lowBoost, false);
            mContourHigh.configure(BiquadType::HighShelf, mSampleRate, 8000.0, 0.707, highBoost, false);
            mLastContourLowDb.store(static_cast<float>(lowBoost), std::memory_order_relaxed);
        }
        mContourLow.processSampleStereo(l, r);
        mContourHigh.processSampleStereo(l, r);

        // 3. 4-band LR4 dynamics (120 / 800 / 4000 Hz)
        if (dynScale > 0.005) {
            double b0L, b0R, hi1L, hi1R;
            double b1L, b1R, hi2L, hi2R;
            double b2L, b2R, b3L, b3R;
            mXover1.processStereoSample(l, r, b0L, b0R, hi1L, hi1R);
            mXover2.processStereoSample(hi1L, hi1R, b1L, b1R, hi2L, hi2R);
            mXover3.processStereoSample(hi2L, hi2R, b2L, b2R, b3L, b3R);

            double* bLs[4] = {&b0L, &b1L, &b2L, &b3L};
            double* bRs[4] = {&b0R, &b1R, &b2R, &b3R};
            const double targets[4] = {0.14, 0.16, 0.13, 0.10};

            double sumL = 0.0, sumR = 0.0;
            for (int b = 0; b < 4; ++b) {
                const double pk = std::max(std::fabs(*bLs[b]), std::fabs(*bRs[b]));
                double& env = mBandEnv[static_cast<size_t>(b)];
                const double relCoeff = (env > targets[b] * 1.5) ? mDynRelFast : mDynRelSlow;
                const double coeff = (pk > env) ? mDynAttack : relCoeff;
                env = flushDenormal(env + coeff * (pk - env));

                double gain = 1.0;
                if (env > 0.002) {
                    const double envDb = linearToDbD(env);
                    const double tgtDb = linearToDbD(targets[b]);
                    const double diffDb = envDb - tgtDb;
                    // Downward above target, gentle upward below target
                    const double slope = (diffDb > 0.0) ? -0.45 * dynScale : -0.32 * dynScale;
                    const double adjDb = std::clamp(diffDb * slope, -9.0, 7.5);
                    gain = dbToLinearD(adjDb);
                }
                sumL += (*bLs[b]) * gain;
                sumR += (*bRs[b]) * gain;
            }
            l = sumL;
            r = sumR;
        }

        // 4. Warmth: x2 oversampled even-harmonic saturation on 80 Hz-2 kHz, DC-blocked
        if (warmthWet > 0.001) {
            double wl = l, wr = r;
            mWarmthHp.processSampleStereo(wl, wr);
            mWarmthLp.processSampleStereo(wl, wr);

            // Simple 2x upsample (linear midpoint), shape both phases, average downsample
            const double midL = 0.5 * (mPrevWarmL + wl);
            const double midR = 0.5 * (mPrevWarmR + wr);
            double satL = 0.5 * (tubeShape(midL) + tubeShape(wl));
            double satR = 0.5 * (tubeShape(midR) + tubeShape(wr));
            mPrevWarmL = wl;
            mPrevWarmR = wr;
            mWarmthDc.processSampleStereo(satL, satR);

            l = l * (1.0 - warmthWet) + (l - wl + satL) * warmthWet;
            r = r * (1.0 - warmthWet) + (r - wr + satR) * warmthWet;
        }

        // 5. Tone shelves
        mBassShelf.processSampleStereo(l, r);
        mPresenceShelf.processSampleStereo(l, r);

        // 6. Mid/Side width with Side HP @ 200 Hz (bass strictly centered)
        double m = 0.5 * (l + r);
        double s = 0.5 * (l - r);
        double sLowL = s, sLowR = 0.0;
        double sHiL = s, sHiR = 0.0;
        mSideLp.processSampleStereo(sLowL, sLowR);
        mSideHp.processSampleStereo(sHiL, sHiR);
        s = sLowL + sHiL * widthGain;
        l = m + s;
        r = m - s;

        // Soft clip makeup feeding final limiter
        l = std::tanh(l * 0.92) / 0.92;
        r = std::tanh(r * 0.92) / 0.92;

        const double wet = mAmountSmooth.next() * static_cast<double>(mBypassFader.nextWet());
        const double dry = 1.0 - wet;
        buf[2 * i] = static_cast<float>(l * wet + mDryBuf[2 * i] * dry);
        buf[2 * i + 1] = static_cast<float>(r * wet + mDryBuf[2 * i + 1] * dry);
    }

    if (!sanitizeStereoBlock(buf, frames)) {
        reset();
    }
}

}  // namespace saturn
