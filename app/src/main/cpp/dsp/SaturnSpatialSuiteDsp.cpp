#include "SaturnSpatialSuiteDsp.h"

#include <algorithm>
#include <cmath>
#include <cstring>

namespace saturn {

void SaturnSpatialSuiteDsp::prepare(double sampleRate, int maxFrames) {
    mSampleRate = sampleRate > 1.0 ? sampleRate : 48000.0;
    mMaxFrames = maxFrames > 0 ? maxFrames : 512;
    mDryBuf.assign(static_cast<size_t>(mMaxFrames) * 2, 0.0f);

    mBassSplit.configure(mSampleRate, 150.0, true);
    mSpeakerProtectHp.configure(BiquadType::HighPass, mSampleRate, 140.0, 0.707, 0.0, true);

    mVBassOutHp.configure(BiquadType::HighPass, mSampleRate, 65.0, 0.707, 0.0, true);
    mSubOctLp.configure(BiquadType::LowPass, mSampleRate, 58.0, 0.707, 0.0, true);

    // Cross-path ring buffer (>= 2 ms)
    mCrossCap = std::max(128, static_cast<int>(mSampleRate * 0.004) + 16);
    mCrossBufL.assign(static_cast<size_t>(mCrossCap), 0.0f);
    mCrossBufR.assign(static_cast<size_t>(mCrossCap), 0.0f);
    mCrossWrite = 0;

    // Head-shadow LP (-6 dB/oct approx via gentle 1st/2nd order LP around 2.4 kHz)
    mShadowL.configure(BiquadType::LowPass, mSampleRate, 2400.0, 0.55, 0.0, true);
    mShadowR.configure(BiquadType::LowPass, mSampleRate, 2400.0, 0.55, 0.0, true);
    // Subtle frontal pinna cues (+1.5 dB @ 3 kHz, -2.0 dB @ 8 kHz)
    mPinnaPeak.configure(BiquadType::Peaking, mSampleRate, 3000.0, 1.8, 1.5, true);
    mPinnaNotch.configure(BiquadType::Peaking, mSampleRate, 8000.0, 2.8, -2.0, true);

    // Early reflection delay buffer (up to 70 ms for large hall scaling)
    mErCap = std::max(2048, static_cast<int>(mSampleRate * 0.080) + 16);
    mErBufL.assign(static_cast<size_t>(mErCap), 0.0f);
    mErBufR.assign(static_cast<size_t>(mErCap), 0.0f);
    mErWrite = 0;
    // 10 taps (floor, left/right side walls, ceiling, back wall) 3..28 ms, -12..-26 dB
    mErTapMs = {3.4, 5.1, 7.8, 10.3, 13.7, 16.5, 19.2, 22.1, 25.0, 27.9};
    mErGain  = {0.34f, 0.30f, 0.26f, 0.22f, 0.19f, 0.16f, 0.14f, 0.115f, 0.095f, 0.078f};
    mErPan   = {-0.7f, 0.7f, -0.35f, 0.35f, -0.9f, 0.9f, -0.2f, -0.55f, 0.55f, 0.2f};
    mErAbsorbL.configure(BiquadType::LowPass, mSampleRate, 7500.0, 0.65, 0.0, true);
    mErAbsorbR.configure(BiquadType::LowPass, mSampleRate, 7500.0, 0.65, 0.0, true);

    // Compact 4-line Hadamard FDN (prime ms lengths, scaled by sample rate)
    const double baseMs[4] = {17.3, 23.1, 29.7, 37.9};
    for (int i = 0; i < 4; ++i) {
        mFdnLen[static_cast<size_t>(i)] = std::max(64, static_cast<int>(mSampleRate * baseMs[i] * 0.001));
        mFdnBuf[static_cast<size_t>(i)].assign(static_cast<size_t>(mFdnLen[static_cast<size_t>(i)]), 0.0f);
        mFdnPos[static_cast<size_t>(i)] = 0;
        mFdnLpState[static_cast<size_t>(i)] = 0.0;
    }

    // Z-Treble filters
    mExciterHp.configure(BiquadType::HighPass, mSampleRate, 4000.0, 0.707, 0.0, true);
    mExciterLp.configure(BiquadType::LowPass, mSampleRate, 16000.0, 0.707, 0.0, true);
    mSibDetectBp.configure(BiquadType::BandPass, mSampleRate, 7200.0, 2.2, 0.0, true);
    mSibNotch.configure(BiquadType::Peaking, mSampleRate, 6800.0, 3.0, 0.0, true);

    mBypassFader.prepare(mSampleRate, 12.0);
    updateFilters(true);
    mBypassFader.reset(isBypassed());
    reset();
}

void SaturnSpatialSuiteDsp::reset() {
    mBassSplit.reset();
    mSpeakerProtectHp.reset();
    mVBassInLp.reset();
    mVBassOutLp.reset();
    mVBassOutHp.reset();
    mSubOctLp.reset();
    mSubPrevPos = false;
    mSubFlip = 1.0;
    mSubEnv = 0.0;
    std::fill(mCrossBufL.begin(), mCrossBufL.end(), 0.0f);
    std::fill(mCrossBufR.begin(), mCrossBufR.end(), 0.0f);
    mCrossWrite = 0;
    mShadowL.reset();
    mShadowR.reset();
    mPinnaPeak.reset();
    mPinnaNotch.reset();
    std::fill(mErBufL.begin(), mErBufL.end(), 0.0f);
    std::fill(mErBufR.begin(), mErBufR.end(), 0.0f);
    mErWrite = 0;
    mErAbsorbL.reset();
    mErAbsorbR.reset();
    for (int i = 0; i < 4; ++i) {
        std::fill(mFdnBuf[static_cast<size_t>(i)].begin(), mFdnBuf[static_cast<size_t>(i)].end(), 0.0f);
        mFdnPos[static_cast<size_t>(i)] = 0;
        mFdnLpState[static_cast<size_t>(i)] = 0.0;
    }
    mAirShelf.reset();
    mExciterHp.reset();
    mExciterLp.reset();
    mSibDetectBp.reset();
    mSibNotch.reset();
    mSibEnv = 0.0;
    mSibCtr = 0;
    mBoostLow.reset();
    mBoostHigh.reset();
    mBypassFader.reset(isBypassed());
}

void SaturnSpatialSuiteDsp::setTarget(SurroundTarget t) {
    mTarget.store(static_cast<int>(t), std::memory_order_relaxed);
    mConfigGen.fetch_add(1, std::memory_order_release);
}
void SaturnSpatialSuiteDsp::setSurroundVariant(SurroundVariant v) {
    mVariant.store(std::clamp(static_cast<int>(v), 0, static_cast<int>(SurroundVariant::Count) - 1), std::memory_order_relaxed);
    mConfigGen.fetch_add(1, std::memory_order_release);
}
void SaturnSpatialSuiteDsp::setDistance(float pct) { mDistance.store(std::clamp(pct, 0.0f, 100.0f), std::memory_order_relaxed); }
void SaturnSpatialSuiteDsp::setRoomSize(float pct) {
    mRoomSize.store(std::clamp(pct, 0.0f, 100.0f), std::memory_order_relaxed);
    mConfigGen.fetch_add(1, std::memory_order_release);
}
void SaturnSpatialSuiteDsp::setZBass(float pct) { mZBass.store(std::clamp(pct, 0.0f, 100.0f), std::memory_order_relaxed); }
void SaturnSpatialSuiteDsp::setZBassCutoffHz(float hz) {
    mZBassCutoff.store(std::clamp(hz, 40.0f, 150.0f), std::memory_order_relaxed);
    mConfigGen.fetch_add(1, std::memory_order_release);
}
void SaturnSpatialSuiteDsp::setZBassHarmonicBalance(float pct) { mZBassHarmBal.store(std::clamp(pct, 0.0f, 100.0f), std::memory_order_relaxed); }
void SaturnSpatialSuiteDsp::setZTreble(float pct) {
    mZTreble.store(std::clamp(pct, 0.0f, 100.0f), std::memory_order_relaxed);
    mConfigGen.fetch_add(1, std::memory_order_release);
}
void SaturnSpatialSuiteDsp::setZTrebleGuard(float pct) { mZTrebleGuard.store(std::clamp(pct, 0.0f, 100.0f), std::memory_order_relaxed); }
void SaturnSpatialSuiteDsp::setZSurround(float pct) { mZSurround.store(std::clamp(pct, 0.0f, 100.0f), std::memory_order_relaxed); }
void SaturnSpatialSuiteDsp::setZBoost(float pct) {
    mZBoost.store(std::clamp(pct, 0.0f, 100.0f), std::memory_order_relaxed);
    mConfigGen.fetch_add(1, std::memory_order_release);
}

void SaturnSpatialSuiteDsp::applyPreset(SpatialPreset preset) {
    const auto& d = getSpatialPresetDescriptor(preset);
    setZBass(d.zBass);
    setZTreble(d.zTreble);
    setZSurround(d.zSurround);
    setZBoost(d.zBoost);
    setSurroundVariant(d.variant);
}

void SaturnSpatialSuiteDsp::updateFilters(bool immediate) {
    const double cutoff = static_cast<double>(mZBassCutoff.load(std::memory_order_relaxed));
    mVBassInLp.configure(BiquadType::LowPass, mSampleRate, cutoff, 0.707, 0.0, immediate);
    // Keep synthesized harmonics centered in the audible small-driver warmth region (110..360 Hz)
    mVBassOutLp.configure(BiquadType::LowPass, mSampleRate, std::clamp(cutoff * 3.4, 240.0, 440.0), 0.707, 0.0, immediate);

    const double treb = static_cast<double>(mZTreble.load(std::memory_order_relaxed)) * 0.01;
    mAirShelf.configure(BiquadType::HighShelf, mSampleRate, 7500.0, 0.707, treb * 7.5, immediate);

    const double boost = static_cast<double>(mZBoost.load(std::memory_order_relaxed)) * 0.01;
    // Equal-loudness shaped boost (up to +5.5 dB low, +3.5 dB high + makeup gain)
    mBoostLow.configure(BiquadType::LowShelf, mSampleRate, 110.0, 0.707, boost * 4.5, immediate);
    mBoostHigh.configure(BiquadType::HighShelf, mSampleRate, 9000.0, 0.707, boost * 3.0, immediate);

    // FDN RT60: 0.15s .. 0.40s mapped from room size
    const double rt60 = 0.15 + 0.25 * (static_cast<double>(mRoomSize.load(std::memory_order_relaxed)) * 0.01);
    const double avgLen = static_cast<double>(mFdnLen[1]);
    mFdnGain = std::clamp(std::pow(10.0, (-3.0 * avgLen) / (rt60 * mSampleRate)), 0.15, 0.78);
}

float SaturnSpatialSuiteDsp::readDelay(const std::vector<float>& ring, int writePos, int delaySamples) const {
    const int cap = static_cast<int>(ring.size());
    int idx = writePos - delaySamples;
    while (idx < 0) idx += cap;
    return ring[static_cast<size_t>(idx % cap)];
}

float SaturnSpatialSuiteDsp::readDelayFrac(const std::vector<float>& ring, int writePos, double delaySamples) const {
    const int cap = static_cast<int>(ring.size());
    const int i0 = static_cast<int>(std::floor(delaySamples));
    const float frac = static_cast<float>(delaySamples - i0);
    int idx0 = writePos - i0;
    while (idx0 < 0) idx0 += cap;
    idx0 %= cap;
    const int idx1 = (idx0 == 0) ? (cap - 1) : (idx0 - 1);
    return ring[static_cast<size_t>(idx0)] * (1.0f - frac) + ring[static_cast<size_t>(idx1)] * frac;
}

void SaturnSpatialSuiteDsp::process(float* interleavedStereo, int frames) {
    if (!interleavedStereo || frames <= 0) return;
    int offset = 0;
    while (offset < frames) {
        const int chunk = std::min(frames - offset, mMaxFrames);
        processChunk(interleavedStereo + offset * 2, chunk);
        offset += chunk;
    }
}

void SaturnSpatialSuiteDsp::processChunk(float* buf, int frames) {
    const uint32_t gen = mConfigGen.load(std::memory_order_acquire);
    if (gen != mLastAppliedGen) {
        updateFilters(false);
        mLastAppliedGen = gen;
    }

    mBypassFader.setBypass(isBypassed());
    if (mBypassFader.isFullyBypassed()) return;

    const bool crossfading = !mBypassFader.isFullyActive();
    if (crossfading) {
        std::memcpy(mDryBuf.data(), buf, static_cast<size_t>(frames) * 2 * sizeof(float));
    }

    const bool speakerMode = (static_cast<SurroundTarget>(mTarget.load(std::memory_order_relaxed)) == SurroundTarget::Speaker);
    const auto variant = static_cast<SurroundVariant>(mVariant.load(std::memory_order_relaxed));
    const double bassAmt = static_cast<double>(mZBass.load(std::memory_order_relaxed)) * 0.01;
    const double harmBal = static_cast<double>(mZBassHarmBal.load(std::memory_order_relaxed)) * 0.01;
    const double trebAmt = static_cast<double>(mZTreble.load(std::memory_order_relaxed)) * 0.01;
    const double guardAmt = static_cast<double>(mZTrebleGuard.load(std::memory_order_relaxed)) * 0.01;
    const double surrAmt = static_cast<double>(mZSurround.load(std::memory_order_relaxed)) * 0.01;
    const double boostAmt = static_cast<double>(mZBoost.load(std::memory_order_relaxed)) * 0.01;
    const double distNorm = static_cast<double>(mDistance.load(std::memory_order_relaxed)) * 0.01;
    const double roomScale = 0.65 + 0.85 * (static_cast<double>(mRoomSize.load(std::memory_order_relaxed)) * 0.01);

    // Zero controls in headphone mode must be strictly unchanged (no crossover phase shift).
    if (!speakerMode && !crossfading &&
        bassAmt <= 0.005 && surrAmt <= 0.005 && trebAmt <= 0.005 && boostAmt <= 0.005) {
        return;
    }

    // Variant steering: Narrow (+-20 deg), Normal (+-30 deg), Wide (+-40 deg + bigger room)
    double itdMs = 0.27;
    double crossGain = 0.68; // ~-3.3 dB
    double erMix = 0.55;
    double widthMul = 1.15;
    if (variant == SurroundVariant::Narrow) {
        itdMs = 0.25;
        crossGain = 0.78;
        erMix = 0.35;
        widthMul = 1.04;
    } else if (variant == SurroundVariant::Wide) {
        itdMs = 0.30;
        crossGain = 0.60;
        erMix = 0.82;
        widthMul = 1.32;
    }
    const double itdSamples = itdMs * 0.001 * mSampleRate;
    const double boostLin = dbToLinearD(boostAmt * 5.0);
    const double sibCoeff = 1.0 - std::exp(-1.0 / (0.012 * mSampleRate));

    for (int i = 0; i < frames; ++i) {
        double inL = static_cast<double>(buf[2 * i]);
        double inR = static_cast<double>(buf[2 * i + 1]);

        // Bass management: split at 150 Hz (low stays centered & free of room phase issues)
        double loL, loR, hiL, hiR;
        mBassSplit.processStereoSample(inL, inR, loL, loR, hiL, hiR);
        const double bassMono = 0.5 * (loL + loR);

        // --- Z-Bass (virtual bass harmonics 2f-5f + optional sub-octave) ---
        double extraBass = 0.0;
        if (bassAmt > 0.005) {
            double vbl = bassMono, vbr = bassMono;
            mVBassInLp.processSampleStereo(vbl, vbr);

            // Track envelope for clean silence behavior
            const double pk = std::fabs(vbl);
            mSubEnv = flushDenormal(mSubEnv + (pk > mSubEnv ? 0.02 : 0.0008) * (pk - mSubEnv));

            // Full-wave rectifier + polynomial shaper -> strong 2f, 3f, 4f harmonics
            const double x = std::clamp(vbl * 2.4, -1.5, 1.5);
            const double rect = std::fabs(x);
            double harm = (rect - 0.5 * rect * rect) * 0.9 + 0.25 * (x * x * x - x);
            double hl = harm, hr = harm;
            mVBassOutHp.processSampleStereo(hl, hr);
            mVBassOutLp.processSampleStereo(hl, hr);

            // Optional octave-down sub-synth (disabled on speaker protection targets)
            double subOut = 0.0;
            if (!speakerMode && harmBal < 0.98) {
                const bool pos = vbl >= 0.0;
                if (pos && !mSubPrevPos) mSubFlip = -mSubFlip;
                mSubPrevPos = pos;
                double sl = mSubFlip * mSubEnv * 0.7, sr = 0.0;
                mSubOctLp.processSampleStereo(sl, sr);
                subOut = sl;
            }

            extraBass = (hl * harmBal + subOut * (1.0 - harmBal)) * bassAmt * 0.95;
        }

        double outLo = speakerMode ? 0.0 : bassMono;
        if (speakerMode) {
            double spL = bassMono, spR = 0.0;
            mSpeakerProtectHp.processSampleStereo(spL, spR);
            outLo = spL;
        }
        outLo += extraBass;

        // --- Z-Surround (Speaker Room Simulation on hi band >150 Hz) ---
        double sL = hiL;
        double sR = hiR;
        if (surrAmt > 0.005) {
            if (speakerMode) {
                // Speaker target: gentle M/S widening ONLY (skip cross paths to prevent comb notches!)
                const double m = 0.5 * (hiL + hiR);
                const double s = 0.5 * (hiL - hiR) * (1.0 + (widthMul - 1.0) * surrAmt * 0.85);
                sL = m + s;
                sR = m - s;
            } else {
                // Headphone target: direct + ITD cross paths + head-shadow + pinna + early reflections + FDN tail
                mCrossBufL[static_cast<size_t>(mCrossWrite)] = static_cast<float>(hiL);
                mCrossBufR[static_cast<size_t>(mCrossWrite)] = static_cast<float>(hiR);
                double delL = static_cast<double>(readDelayFrac(mCrossBufL, mCrossWrite, itdSamples));
                double delR = static_cast<double>(readDelayFrac(mCrossBufR, mCrossWrite, itdSamples));
                mCrossWrite = (mCrossWrite + 1) % mCrossCap;

                double tmp0 = 0.0;
                mShadowR.processSampleStereo(delL, tmp0);
                mShadowL.processSampleStereo(delR, tmp0);

                // Normalize direct+cross sum so mono sum loss stays strictly <= 3 dB
                const double crossWt = crossGain * surrAmt * 0.52;
                const double dirWt = 1.0 / (1.0 + crossWt * 0.55);
                double binL = (hiL + delR * crossWt) * dirWt;
                double binR = (hiR + delL * crossWt) * dirWt;
                mPinnaPeak.processSampleStereo(binL, binR);
                mPinnaNotch.processSampleStereo(binL, binR);

                // Early reflections (10 wall/floor/ceiling taps)
                const double monoHi = 0.5 * (hiL + hiR);
                mErBufL[static_cast<size_t>(mErWrite)] = static_cast<float>(hiL * 0.7 + monoHi * 0.3);
                mErBufR[static_cast<size_t>(mErWrite)] = static_cast<float>(hiR * 0.7 + monoHi * 0.3);
                double erL = 0.0, erR = 0.0;
                const double distScale = roomScale * (0.85 + 0.35 * distNorm);
                for (int t = 0; t < 10; ++t) {
                    const int dSamp = std::clamp(
                        static_cast<int>(mErTapMs[static_cast<size_t>(t)] * distScale * 0.001 * mSampleRate),
                        1, mErCap - 2);
                    const double tapL = static_cast<double>(readDelay(mErBufL, mErWrite, dSamp));
                    const double tapR = static_cast<double>(readDelay(mErBufR, mErWrite, dSamp));
                    const double g = static_cast<double>(mErGain[static_cast<size_t>(t)]);
                    const double pan = static_cast<double>(mErPan[static_cast<size_t>(t)]);
                    if (pan < 0.0) {
                        // Left-hemisphere wall/floor reflection (strong L, faint delayed R bleed)
                        erL += tapL * g;
                        erR += tapL * g * 0.22;
                    } else {
                        // Right-hemisphere wall/ceiling reflection (strong R, faint delayed L bleed)
                        erR += tapR * g;
                        erL += tapR * g * 0.22;
                    }
                }
                mErWrite = (mErWrite + 1) % mErCap;
                mErAbsorbL.processSampleStereo(erL, erR);

                // Compact 4-line Hadamard FDN diffuse tail (~-20..-24 dB)
                std::array<double, 4> y{};
                for (int k = 0; k < 4; ++k) {
                    const int p = mFdnPos[static_cast<size_t>(k)];
                    const double raw = static_cast<double>(mFdnBuf[static_cast<size_t>(k)][static_cast<size_t>(p)]);
                    // 1-pole wall absorption low-pass
                    double& st = mFdnLpState[static_cast<size_t>(k)];
                    st = flushDenormal(st + (1.0 - mFdnDamp) * (raw - st));
                    y[static_cast<size_t>(k)] = st;
                }
                // 4x4 Hadamard orthogonal mixing (* 0.5)
                const double s0 = y[0] + y[1], s1 = y[0] - y[1];
                const double s2 = y[2] + y[3], s3 = y[2] - y[3];
                const double h[4] = {0.5 * (s0 + s2), 0.5 * (s1 + s3), 0.5 * (s0 - s2), 0.5 * (s1 - s3)};
                const double fdnIn[4] = {hiL * 0.28 + erL, -hiR * 0.28 + erR, -erL * 0.75, erR * 0.75};
                for (int k = 0; k < 4; ++k) {
                    const int p = mFdnPos[static_cast<size_t>(k)];
                    mFdnBuf[static_cast<size_t>(k)][static_cast<size_t>(p)] =
                        static_cast<float>(flushDenormal(fdnIn[k] * 0.35 + h[k] * mFdnGain));
                    mFdnPos[static_cast<size_t>(k)] = (p + 1) % mFdnLen[static_cast<size_t>(k)];
                }
                const double tailL = (y[0] - y[1] + y[2]) * 0.16;
                const double tailR = (y[2] - y[3] - y[0]) * 0.16;

                // Blend stereo widening + binaural room
                const double m = 0.5 * (binL + binR);
                const double s = 0.5 * (binL - binR) * (1.0 + (widthMul - 1.0) * surrAmt * 0.65);
                sL = (m + s) + (erL * erMix * 1.65 + tailL) * surrAmt * 0.85;
                sR = (m - s) + (erR * erMix * 1.65 + tailR) * surrAmt * 0.85;
            }
        }

        double outL = outLo + sL;
        double outR = outLo + sR;

        // --- Z-Treble (air shelf + 4-16 kHz harmonic exciter + dynamic sibilance guard) ---
        if (trebAmt > 0.005) {
            mAirShelf.processSampleStereo(outL, outR);
            double exL = outL, exR = outR;
            mExciterHp.processSampleStereo(exL, exR);
            mExciterLp.processSampleStereo(exL, exR);
            // 2nd/3rd order soft harmonic mix
            const double drv = 2.2;
            const double satL = std::tanh(exL * drv) + 0.12 * exL * exL;
            const double satR = std::tanh(exR * drv) + 0.12 * exR * exR;
            outL += satL * trebAmt * 0.16;
            outR += satR * trebAmt * 0.16;

            if (guardAmt > 0.01) {
                double detL = outL, detR = outR;
                mSibDetectBp.processSampleStereo(detL, detR);
                const double sibPk = std::max(std::fabs(detL), std::fabs(detR));
                mSibEnv = flushDenormal(mSibEnv + sibCoeff * (sibPk - mSibEnv));
                if ((++mSibCtr & 31) == 0) {
                    const double cutDb = (mSibEnv > 0.06)
                        ? -std::clamp((mSibEnv - 0.06) * 32.0 * guardAmt, 0.0, 6.5)
                        : 0.0;
                    mSibNotch.configure(BiquadType::Peaking, mSampleRate, 6800.0, 3.0, cutDb, false);
                }
                mSibNotch.processSampleStereo(outL, outR);
            }
        }

        // --- Z-Boost (equal-loudness perceived loudness lift) ---
        if (boostAmt > 0.005) {
            mBoostLow.processSampleStereo(outL, outR);
            mBoostHigh.processSampleStereo(outL, outR);
            outL *= boostLin;
            outR *= boostLin;
        }

        if (crossfading) {
            const double wet = static_cast<double>(mBypassFader.nextWet());
            const double dry = 1.0 - wet;
            buf[2 * i] = static_cast<float>(outL * wet + mDryBuf[2 * i] * dry);
            buf[2 * i + 1] = static_cast<float>(outR * wet + mDryBuf[2 * i + 1] * dry);
        } else {
            buf[2 * i] = static_cast<float>(outL);
            buf[2 * i + 1] = static_cast<float>(outR);
        }
    }

    if (!sanitizeStereoBlock(buf, frames)) {
        reset();
    }
}

}  // namespace saturn
