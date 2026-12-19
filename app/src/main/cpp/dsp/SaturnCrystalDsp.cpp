#include "SaturnCrystalDsp.h"

#include <algorithm>
#include <cmath>
#include <cstring>

namespace saturn {

void SaturnCrystalDsp::prepare(double sampleRate, int maxFrames) {
    mSampleRate = sampleRate > 1.0 ? sampleRate : 48000.0;
    mMaxFrames = maxFrames > 0 ? maxFrames : 512;
    mDryBuf.assign(static_cast<size_t>(mMaxFrames) * 2, 0.0f);

    mXoverLo.configure(mSampleRate, 250.0, true);
    mXoverHi.configure(mSampleRate, 3500.0, true);
    mFastCoeff = 1.0 - std::exp(-1.0 / (0.001 * mSampleRate));  // 1 ms
    mSlowCoeff = 1.0 - std::exp(-1.0 / (0.030 * mSampleRate));  // 30 ms

    mExcInBp.configure(BiquadType::BandPass, mSampleRate, 7000.0, 0.7, 0.0, true);
    mExcOutHp.configure(BiquadType::HighPass, mSampleRate, 5000.0, 0.707, 0.0, true);

    mFft.prepare(kFftSize);
    mWindow.resize(kFftSize);
    constexpr double kTwoPi = 6.28318530717958647692;
    for (int i = 0; i < kFftSize; ++i) {
        mWindow[static_cast<size_t>(i)] = static_cast<float>(0.5 * (1.0 - std::cos(kTwoPi * i / (kFftSize - 1))));
    }
    mFftRing.assign(kFftSize, 0.0f);
    mFftIn.assign(kFftSize, 0.0f);
    mFftRe.assign(kFftSize / 2 + 1, 0.0f);
    mFftIm.assign(kFftSize / 2 + 1, 0.0f);
    mFftWrite = 0;
    mFftHopCtr = 0;

    mExtSrcBp.configure(BiquadType::BandPass, mSampleRate, 8800.0, 0.9, 0.0, true);
    mExtOutHp.configure(BiquadType::HighPass, mSampleRate, 12500.0, 0.707, 0.0, true);
    mExtOutLp.configure(BiquadType::LowPass, mSampleRate, std::min(19800.0, mSampleRate * 0.46), 0.707, 0.0, true);

    mSibBp.configure(BiquadType::BandPass, mSampleRate, 7000.0, 2.2, 0.0, true);
    mSibNotch.configure(BiquadType::Peaking, mSampleRate, 6800.0, 3.0, 0.0, true);

    mAmountSmooth.prepare(mSampleRate, 18.0);
    mAmountSmooth.reset(mAmount.load(std::memory_order_relaxed) * 0.01);
    mBypassFader.prepare(mSampleRate, 12.0);
    mBypassFader.reset(isBypassed());
    reset();
}

void SaturnCrystalDsp::reset() {
    mXoverLo.reset();
    mXoverHi.reset();
    mFastEnv.fill(0.0);
    mSlowEnv.fill(0.0);
    mExcInBp.reset();
    mExcOutHp.reset();
    std::fill(mFftRing.begin(), mFftRing.end(), 0.0f);
    mFftWrite = 0;
    mFftHopCtr = 0;
    mExtSrcBp.reset();
    mExtOutHp.reset();
    mExtOutLp.reset();
    mExtSrcEnv = 0.0;
    mSibBp.reset();
    mSibNotch.reset();
    mSibEnv = 0.0;
    mSibCtr = 0;
    mCliffFactor.store(0.0f, std::memory_order_relaxed);
    mBypassFader.reset(isBypassed());
}

void SaturnCrystalDsp::setMode(CrystalMode mode, bool applyDefaults) {
    const int idx = std::clamp(static_cast<int>(mode), 0, static_cast<int>(CrystalMode::Count) - 1);
    mMode.store(idx, std::memory_order_relaxed);
    if (applyDefaults) {
        const auto& d = getCrystalModeDescriptor(static_cast<CrystalMode>(idx));
        mAttack.store(d.attack, std::memory_order_relaxed);
        mSustain.store(d.sustain, std::memory_order_relaxed);
        mAir.store(d.air, std::memory_order_relaxed);
        mExtension.store(d.enableExtension ? d.extension : 0.0f, std::memory_order_relaxed);
        mDeHarsh.store(d.deHarsh, std::memory_order_relaxed);
    }
}

void SaturnCrystalDsp::setAmount(float pct) { mAmount.store(std::clamp(pct, 0.0f, 100.0f), std::memory_order_relaxed); }
void SaturnCrystalDsp::setAttack(float pct) { mAttack.store(std::clamp(pct, 0.0f, 100.0f), std::memory_order_relaxed); }
void SaturnCrystalDsp::setSustain(float pct) { mSustain.store(std::clamp(pct, 0.0f, 100.0f), std::memory_order_relaxed); }
void SaturnCrystalDsp::setAir(float pct) { mAir.store(std::clamp(pct, 0.0f, 100.0f), std::memory_order_relaxed); }
void SaturnCrystalDsp::setExtension(float pct) { mExtension.store(std::clamp(pct, 0.0f, 100.0f), std::memory_order_relaxed); }
void SaturnCrystalDsp::setDeHarsh(float pct) { mDeHarsh.store(std::clamp(pct, 0.0f, 100.0f), std::memory_order_relaxed); }

void SaturnCrystalDsp::analyzeCliff() {
    if (mSampleRate < 40000.0) {
        mCliffFactor.store(0.0f, std::memory_order_relaxed);
        return;
    }
    for (int i = 0; i < kFftSize; ++i) {
        const int idx = (mFftWrite + i) % kFftSize;
        mFftIn[static_cast<size_t>(i)] = mFftRing[static_cast<size_t>(idx)] * mWindow[static_cast<size_t>(i)];
    }
    mFft.forwardReal(mFftIn.data(), mFftRe.data(), mFftIm.data());

    const double binHz = mSampleRate / kFftSize;
    const int loStart = std::clamp(static_cast<int>(10500.0 / binHz), 1, kFftSize / 2 - 2);
    const int loEnd = std::clamp(static_cast<int>(14800.0 / binHz), loStart + 1, kFftSize / 2 - 1);
    const int hiStart = std::clamp(static_cast<int>(16500.0 / binHz), 1, kFftSize / 2 - 2);
    const int hiEnd = std::clamp(static_cast<int>(21000.0 / binHz), hiStart + 1, kFftSize / 2);

    double loE = 0.0, hiE = 0.0;
    for (int k = loStart; k < loEnd; ++k) {
        loE += static_cast<double>(mFftRe[static_cast<size_t>(k)] * mFftRe[static_cast<size_t>(k)] +
                                   mFftIm[static_cast<size_t>(k)] * mFftIm[static_cast<size_t>(k)]);
    }
    for (int k = hiStart; k < hiEnd; ++k) {
        hiE += static_cast<double>(mFftRe[static_cast<size_t>(k)] * mFftRe[static_cast<size_t>(k)] +
                                   mFftIm[static_cast<size_t>(k)] * mFftIm[static_cast<size_t>(k)]);
    }
    loE /= std::max(1, loEnd - loStart);
    hiE /= std::max(1, hiEnd - hiStart);

    // Only react when 11-15 kHz has real signal energy
    float targetCliff = 0.0f;
    if (loE > 1e-6) {
        const double ratioDb = 10.0 * std::log10((hiE + 1e-12) / (loE + 1e-12));
        // If >16.5 kHz drops >18 dB below 10.5-14.8 kHz, treat as lossy low-pass cliff
        if (ratioDb < -18.0) {
            targetCliff = static_cast<float>(std::clamp((-18.0 - ratioDb) / 18.0, 0.0, 1.0));
        }
    }
    const float prev = mCliffFactor.load(std::memory_order_relaxed);
    mCliffFactor.store(prev + 0.15f * (targetCliff - prev), std::memory_order_relaxed);
}

void SaturnCrystalDsp::process(float* interleavedStereo, int frames) {
    if (!interleavedStereo || frames <= 0) return;
    int offset = 0;
    while (offset < frames) {
        const int chunk = std::min(frames - offset, mMaxFrames);
        processChunk(interleavedStereo + offset * 2, chunk);
        offset += chunk;
    }
}

void SaturnCrystalDsp::processChunk(float* buf, int frames) {
    mBypassFader.setBypass(isBypassed());
    if (mBypassFader.isFullyBypassed()) {
        mAmountSmooth.skip(frames);
        return;
    }

    std::memcpy(mDryBuf.data(), buf, static_cast<size_t>(frames) * 2 * sizeof(float));

    const double amtTarget = static_cast<double>(mAmount.load(std::memory_order_relaxed)) * 0.01;
    mAmountSmooth.setTarget(amtTarget);

    const double atkScale = static_cast<double>(mAttack.load(std::memory_order_relaxed)) * 0.01;
    const double susScale = (static_cast<double>(mSustain.load(std::memory_order_relaxed)) - 50.0) * 0.02; // -1..+1
    const double airMix = 0.05 + 0.20 * (static_cast<double>(mAir.load(std::memory_order_relaxed)) * 0.01); // 5..25%
    const double extAmt = static_cast<double>(mExtension.load(std::memory_order_relaxed)) * 0.01;
    const double guardAmt = static_cast<double>(mDeHarsh.load(std::memory_order_relaxed)) * 0.01;
    const bool plusActive = (static_cast<CrystalMode>(mMode.load(std::memory_order_relaxed)) == CrystalMode::CrystalPlus ||
                             static_cast<CrystalMode>(mMode.load(std::memory_order_relaxed)) == CrystalMode::Vocal) &&
                            extAmt > 0.01;
    const double sibCoeff = 1.0 - std::exp(-1.0 / (0.012 * mSampleRate));

    for (int i = 0; i < frames; ++i) {
        const double inL = static_cast<double>(buf[2 * i]);
        const double inR = static_cast<double>(buf[2 * i + 1]);

        if (plusActive) {
            mFftRing[static_cast<size_t>(mFftWrite)] = static_cast<float>(0.5 * (inL + inR));
            mFftWrite = (mFftWrite + 1) % kFftSize;
            if (++mFftHopCtr >= 256) {
                mFftHopCtr = 0;
                analyzeCliff();
            }
        }

        // 1. 3-band LR4 transient designer (1 ms vs 30 ms followers)
        double loL, loR, midHiL, midHiR, midL, midR, hiL, hiR;
        mXoverLo.processStereoSample(inL, inR, loL, loR, midHiL, midHiR);
        mXoverHi.processStereoSample(midHiL, midHiR, midL, midR, hiL, hiR);

        double* bL[3] = {&loL, &midL, &hiL};
        double* bR[3] = {&loR, &midR, &hiR};
        double outL = 0.0, outR = 0.0;

        for (int b = 0; b < 3; ++b) {
            const double pk = std::max(std::fabs(*bL[b]), std::fabs(*bR[b]));
            double& fEnv = mFastEnv[static_cast<size_t>(b)];
            double& sEnv = mSlowEnv[static_cast<size_t>(b)];
            fEnv = flushDenormal(fEnv + mFastCoeff * (pk - fEnv));
            sEnv = flushDenormal(sEnv + mSlowCoeff * (pk - sEnv));

            double gain = 1.0;
            if (sEnv > 1e-4) {
                const double ratio = fEnv / sEnv;
                if (ratio > 1.05) {
                    // Attack transient boost (0..+6 dB)
                    const double boostDb = std::clamp((ratio - 1.05) * 6.0 * atkScale, 0.0, 6.0);
                    gain = dbToLinearD(boostDb);
                } else if (susScale < 0.0) {
                    // Mild sustain trim
                    const double cutDb = std::clamp((1.0 - ratio) * 4.0 * susScale, -4.0, 0.0);
                    gain = dbToLinearD(cutDb);
                }
            }
            outL += (*bL[b]) * gain;
            outR += (*bR[b]) * gain;
        }

        // 2. Asymmetric soft-clip harmonic exciter (3.5-16 kHz, HP @ 5 kHz)
        double exL = outL, exR = outR;
        mExcInBp.processSampleStereo(exL, exR);
        exL = std::tanh(exL * 2.4) + 0.16 * exL * exL;
        exR = std::tanh(exR * 2.4) + 0.16 * exR * exR;
        mExcOutHp.processSampleStereo(exL, exR);
        outL += exL * airMix;
        outR += exR * airMix;

        // 3. Lossy-content extension (regenerates 12.5-20 kHz ONLY when spectral cliff detected)
        if (plusActive) {
            const double cliff = static_cast<double>(mCliffFactor.load(std::memory_order_relaxed));
            if (cliff > 0.05) {
                double srcL = outL, srcR = outR;
                mExtSrcBp.processSampleStereo(srcL, srcR);
                const double pk = std::max(std::fabs(srcL), std::fabs(srcR));
                mExtSrcEnv = flushDenormal(mExtSrcEnv + 0.005 * (pk - mExtSrcEnv));
                // Full-wave + cubic nonlinearity creates upper harmonics (12-20 kHz from 6-12 kHz)
                double genL = std::fabs(srcL) - 0.5 * srcL * srcL;
                double genR = std::fabs(srcR) - 0.5 * srcR * srcR;
                mExtOutHp.processSampleStereo(genL, genR);
                mExtOutLp.processSampleStereo(genL, genR);
                const double extGain = cliff * extAmt * 0.42;
                outL += genL * extGain;
                outR += genR * extGain;
            }
        }

        // 4. De-harsh dynamic sibilance guard
        if (guardAmt > 0.01) {
            double dL = outL, dR = outR;
            mSibBp.processSampleStereo(dL, dR);
            const double sp = std::max(std::fabs(dL), std::fabs(dR));
            mSibEnv = flushDenormal(mSibEnv + sibCoeff * (sp - mSibEnv));
            if ((++mSibCtr & 31) == 0) {
                const double cutDb = (mSibEnv > 0.055)
                    ? -std::clamp((mSibEnv - 0.055) * 34.0 * guardAmt, 0.0, 6.0)
                    : 0.0;
                mSibNotch.configure(BiquadType::Peaking, mSampleRate, 6800.0, 3.0, cutDb, false);
            }
            mSibNotch.processSampleStereo(outL, outR);
        }

        const double wet = mAmountSmooth.next() * static_cast<double>(mBypassFader.nextWet());
        const double dry = 1.0 - wet;
        buf[2 * i] = static_cast<float>(outL * wet + mDryBuf[2 * i] * dry);
        buf[2 * i + 1] = static_cast<float>(outR * wet + mDryBuf[2 * i + 1] * dry);
    }

    if (!sanitizeStereoBlock(buf, frames)) {
        reset();
    }
}

}  // namespace saturn
