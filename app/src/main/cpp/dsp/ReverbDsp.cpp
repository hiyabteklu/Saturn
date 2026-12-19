#include "ReverbDsp.h"

#include <algorithm>
#include <cmath>

namespace saturn {

void ReverbDsp::prepare(double sampleRate, int maxFrames) {
    mSampleRate = sampleRate > 1.0 ? sampleRate : 48000.0;
    mMaxFrames = maxFrames > 0 ? maxFrames : 512;

    const int maxPre = std::max(256, static_cast<int>(mSampleRate * 0.080));
    mPreDelayBuf.assign(static_cast<size_t>(maxPre), 0.0f);
    mPreDelayWrite = 0;

    const double apMs[4] = {2.3, 3.7, 5.9, 8.3};
    for (int i = 0; i < 4; ++i) {
        const int n = std::max(16, static_cast<int>(mSampleRate * apMs[i] * 0.001));
        mDiffL[static_cast<size_t>(i)].buf.assign(static_cast<size_t>(n), 0.0f);
        mDiffR[static_cast<size_t>(i)].buf.assign(static_cast<size_t>(n + 7), 0.0f);
        mDiffL[static_cast<size_t>(i)].g = 0.55f;
        mDiffR[static_cast<size_t>(i)].g = 0.55f;
    }

    // 8 mutually-prime delay lengths for rich density (scaled for 48 kHz)
    const int basePrimes[8] = {1087, 1283, 1493, 1699, 1933, 2179, 2411, 2687};
    const double srScale = mSampleRate / 48000.0;
    for (int i = 0; i < 8; ++i) {
        mLineLen[static_cast<size_t>(i)] = std::max(64, static_cast<int>(basePrimes[i] * srScale));
        mLines[static_cast<size_t>(i)].assign(static_cast<size_t>(mLineLen[static_cast<size_t>(i)]), 0.0f);
        mLinePos[static_cast<size_t>(i)] = 0;
        mLpState[static_cast<size_t>(i)] = 0.0;
    }

    mWetSmooth.prepare(mSampleRate, 18.0);
    mWetSmooth.reset(mLevel.load(std::memory_order_relaxed) * 0.01);
    mBypassFader.prepare(mSampleRate, 12.0);
    mBypassFader.reset(isBypassed());
    updateCoeffs();
    reset();
}

void ReverbDsp::reset() {
    std::fill(mPreDelayBuf.begin(), mPreDelayBuf.end(), 0.0f);
    mPreDelayWrite = 0;
    for (int i = 0; i < 4; ++i) {
        mDiffL[static_cast<size_t>(i)].clear();
        mDiffR[static_cast<size_t>(i)].clear();
    }
    for (int i = 0; i < 8; ++i) {
        std::fill(mLines[static_cast<size_t>(i)].begin(), mLines[static_cast<size_t>(i)].end(), 0.0f);
        mLinePos[static_cast<size_t>(i)] = 0;
        mLpState[static_cast<size_t>(i)] = 0.0;
    }
    mModPhase = 0.0;
    mWetSmooth.reset(mLevel.load(std::memory_order_relaxed) * 0.01);
    mBypassFader.reset(isBypassed());
}

void ReverbDsp::setMode(ReverbMode mode) {
    mMode.store(std::clamp(static_cast<int>(mode), 0, static_cast<int>(ReverbMode::Count) - 1), std::memory_order_relaxed);
    mConfigGen.fetch_add(1, std::memory_order_release);
}
void ReverbDsp::setLevel(float pct) { mLevel.store(std::clamp(pct, 0.0f, 100.0f), std::memory_order_relaxed); }
void ReverbDsp::setDepth(float pct) {
    mDepth.store(std::clamp(pct, 0.0f, 100.0f), std::memory_order_relaxed);
    mConfigGen.fetch_add(1, std::memory_order_release);
}

void ReverbDsp::updateCoeffs() {
    const auto& d = getReverbModeDescriptor(static_cast<ReverbMode>(mMode.load(std::memory_order_relaxed)));
    const double depthScale = 0.5 + static_cast<double>(mDepth.load(std::memory_order_relaxed)) * 0.01; // 0.5..1.5
    const double rt60 = std::clamp(static_cast<double>(d.rt60Sec) * depthScale, 0.15, 6.5);
    mPreDelaySamples = std::clamp(
        static_cast<int>(d.preDelayMs * 0.001 * mSampleRate),
        0, std::max(0, static_cast<int>(mPreDelayBuf.size()) - 2));

    for (int i = 0; i < 8; ++i) {
        const double len = static_cast<double>(mLineLen[static_cast<size_t>(i)]);
        mLineGain[static_cast<size_t>(i)] = std::clamp(
            std::pow(10.0, (-3.0 * len) / (rt60 * mSampleRate)), 0.10, 0.992);
    }

    const double wc = 6.283185307179586 * static_cast<double>(d.dampingHz) / mSampleRate;
    mDampCoeff = std::clamp(std::exp(-wc), 0.05, 0.92);
    for (int i = 0; i < 4; ++i) {
        mDiffL[static_cast<size_t>(i)].g = static_cast<float>(std::clamp(d.diffusion * 0.72, 0.25, 0.68));
        mDiffR[static_cast<size_t>(i)].g = mDiffL[static_cast<size_t>(i)].g;
    }
}

void ReverbDsp::process(float* interleavedStereo, int frames) {
    if (!interleavedStereo || frames <= 0) return;
    int offset = 0;
    while (offset < frames) {
        const int chunk = std::min(frames - offset, mMaxFrames);
        processChunk(interleavedStereo + offset * 2, chunk);
        offset += chunk;
    }
}

void ReverbDsp::processChunk(float* buf, int frames) {
    const uint32_t gen = mConfigGen.load(std::memory_order_acquire);
    if (gen != mLastAppliedGen) {
        updateCoeffs();
        mLastAppliedGen = gen;
    }

    mBypassFader.setBypass(isBypassed());
    const float level = mLevel.load(std::memory_order_relaxed);
    mWetSmooth.setTarget(static_cast<double>(level) * 0.01 * 0.55); // musical max 55% wet

    if (mBypassFader.isFullyBypassed() || (level <= 0.001f && !mWetSmooth.isSmoothing())) {
        return;
    }

    const int preCap = static_cast<int>(mPreDelayBuf.size());
    constexpr double kInvSqrt8 = 0.3535533905932738;

    for (int i = 0; i < frames; ++i) {
        const float inL = buf[2 * i];
        const float inR = buf[2 * i + 1];
        const float mono = 0.5f * (inL + inR);

        // Pre-delay
        mPreDelayBuf[static_cast<size_t>(mPreDelayWrite)] = mono;
        int rd = mPreDelayWrite - mPreDelaySamples;
        if (rd < 0) rd += preCap;
        const float pre = mPreDelayBuf[static_cast<size_t>(rd)];
        mPreDelayWrite = (mPreDelayWrite + 1) % preCap;

        // 4-stage input diffusion
        float dl = pre + 0.15f * (inL - inR);
        float dr = pre - 0.15f * (inL - inR);
        for (int a = 0; a < 4; ++a) {
            dl = mDiffL[static_cast<size_t>(a)].process(dl);
            dr = mDiffR[static_cast<size_t>(a)].process(dr);
        }

        // Read 8 damped delay lines
        std::array<double, 8> y{};
        for (int k = 0; k < 8; ++k) {
            const int p = mLinePos[static_cast<size_t>(k)];
            const double raw = static_cast<double>(mLines[static_cast<size_t>(k)][static_cast<size_t>(p)]);
            double& st = mLpState[static_cast<size_t>(k)];
            st = flushDenormal(raw * (1.0 - mDampCoeff) + st * mDampCoeff);
            y[static_cast<size_t>(k)] = st;
        }

        // Fast Walsh-Hadamard 8x8 orthogonal matrix (* 1/sqrt(8))
        double t[8];
        for (int k = 0; k < 8; k += 2) { t[k] = y[k] + y[k + 1]; t[k + 1] = y[k] - y[k + 1]; }
        double u[8];
        for (int k = 0; k < 8; k += 4) {
            u[k] = t[k] + t[k + 2]; u[k + 1] = t[k + 1] + t[k + 3];
            u[k + 2] = t[k] - t[k + 2]; u[k + 3] = t[k + 1] - t[k + 3];
        }
        double h[8];
        for (int k = 0; k < 4; ++k) {
            h[k] = (u[k] + u[k + 4]) * kInvSqrt8;
            h[k + 4] = (u[k] - u[k + 4]) * kInvSqrt8;
        }

        // Feed input + orthogonal feedback back into delay lines
        for (int k = 0; k < 8; ++k) {
            const double inject = (k & 1) ? static_cast<double>(dr) : static_cast<double>(dl);
            const double val = flushDenormal(inject * 0.28 + h[k] * mLineGain[static_cast<size_t>(k)]);
            const int p = mLinePos[static_cast<size_t>(k)];
            mLines[static_cast<size_t>(k)][static_cast<size_t>(p)] = static_cast<float>(val);
            mLinePos[static_cast<size_t>(k)] = (p + 1) % mLineLen[static_cast<size_t>(k)];
        }

        const float wetL = static_cast<float>((y[0] + y[2] + y[4] + y[6]) * 0.35);
        const float wetR = static_cast<float>((y[1] + y[3] + y[5] + y[7]) * 0.35);
        const float wet = mWetSmooth.nextF() * mBypassFader.nextWet();
        buf[2 * i] = inL + wet * (wetL - inL * 0.35f);
        buf[2 * i + 1] = inR + wet * (wetR - inR * 0.35f);
    }

    if (!sanitizeStereoBlock(buf, frames)) {
        reset();
    }
}

}  // namespace saturn
