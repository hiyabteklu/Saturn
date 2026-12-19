#include "TimeStretch.h"

#include <algorithm>
#include <cmath>
#include <cstring>

namespace saturn {

namespace {
constexpr double kTwoPi = 6.283185307179586476925286766559;
constexpr float kBypassEps = 1e-3f;
}  // namespace

void TimeStretch::prepare(double sampleRate, int maxBlockFrames) {
    mSampleRate = sampleRate > 1.0 ? sampleRate : 48000.0;

    // ~40 ms analysis window, rounded to even integer
    mWindowSize = std::max(512, static_cast<int>(std::llround(0.040 * mSampleRate)) & ~1);
    mHopOut = mWindowSize / 2;  // 50% overlap-add with Hann sums to exactly 1.0
    mSearchRange = std::max(64, static_cast<int>(std::llround(0.008 * mSampleRate)));

    mHann.assign(static_cast<size_t>(mWindowSize), 0.0f);
    for (int i = 0; i < mWindowSize; ++i) {
        mHann[static_cast<size_t>(i)] =
            static_cast<float>(0.5 * (1.0 - std::cos(kTwoPi * i / mWindowSize)));
    }

    mInCap = std::max(16384, mWindowSize * 8 + maxBlockFrames * 4);
    mInBuf.assign(static_cast<size_t>(mInCap) * 2, 0.0f);

    mOutCap = std::max(16384, mWindowSize * 4 + maxBlockFrames * 2);
    mOutBuf.assign(static_cast<size_t>(mOutCap) * 2, 0.0f);

    mRefMono.assign(static_cast<size_t>(mHopOut), 0.0f);
    reset();
}

void TimeStretch::reset() {
    std::fill(mInBuf.begin(), mInBuf.end(), 0.0f);
    std::fill(mOutBuf.begin(), mOutBuf.end(), 0.0f);
    std::fill(mRefMono.begin(), mRefMono.end(), 0.0f);
    mInCount = 0;
    mNominalReadPos = 0.0;
    mOutRead = 0;
    mOutWrite = 0;
    mOutCount = 0;
    mHasRef = false;
}

void TimeStretch::setSpeed(float speed) {
    mSpeed.store(std::clamp(speed, 0.5f, 2.0f), std::memory_order_relaxed);
}

bool TimeStretch::isBypassed() const {
    return std::fabs(mSpeed.load(std::memory_order_relaxed) - 1.0f) < kBypassEps;
}

double TimeStretch::ratio() const {
    return static_cast<double>(mSpeed.load(std::memory_order_relaxed));
}

int TimeStretch::pushInput(const float* inStereo, int inFrames) {
    if (!inStereo || inFrames <= 0) return 0;
    const int avail = mInCap - mInCount;
    const int n = std::min(inFrames, avail);
    if (n <= 0) return 0;
    std::memcpy(mInBuf.data() + static_cast<size_t>(mInCount) * 2, inStereo,
                static_cast<size_t>(n) * 2 * sizeof(float));
    mInCount += n;
    return n;
}

int TimeStretch::findBestOffset(int nominalPos) const {
    if (!mHasRef) return nominalPos;

    const int minPos = std::max(0, nominalPos - mSearchRange);
    const int maxPos = std::min(mInCount - mWindowSize, nominalPos + mSearchRange);
    if (minPos >= maxPos) return std::clamp(nominalPos, 0, std::max(0, mInCount - mWindowSize));

    // Normalized cross-correlation (decimated by 4 for real-time speed while accurate for pitch)
    int bestPos = std::clamp(nominalPos, minPos, maxPos);
    double bestScore = -1e30;

    for (int cand = minPos; cand <= maxPos; cand += 2) {
        double dot = 0.0;
        double eRef = 0.0;
        double eCand = 0.0;
        for (int i = 0; i < mHopOut; i += 4) {
            const double r = static_cast<double>(mRefMono[static_cast<size_t>(i)]);
            const int idx = (cand + i) * 2;
            const double s = 0.5 * (static_cast<double>(mInBuf[idx]) +
                                    static_cast<double>(mInBuf[idx + 1]));
            dot += r * s;
            eRef += r * r;
            eCand += s * s;
        }
        const double denom = std::sqrt(eRef * eCand) + 1e-9;
        const double score = dot / denom;
        if (score > bestScore) {
            bestScore = score;
            bestPos = cand;
        }
    }
    return bestPos;
}

void TimeStretch::synthesizeGrain() {
    const int nom = std::max(0, static_cast<int>(std::llround(mNominalReadPos)));
    const int bestPos = findBestOffset(nom);

    // Overlap-add Hann-windowed grain into circular mOutBuf
    // First half overlaps previous grain's tail; second half starts zeroed.
    for (int i = 0; i < mWindowSize; ++i) {
        const float w = mHann[static_cast<size_t>(i)];
        const int srcIdx = (bestPos + i) * 2;
        const float sL = mInBuf[static_cast<size_t>(srcIdx)] * w;
        const float sR = mInBuf[static_cast<size_t>(srcIdx + 1)] * w;

        const int outSlot = (mOutWrite + i) % mOutCap;
        if (i < mHopOut && mHasRef) {
            mOutBuf[static_cast<size_t>(outSlot) * 2] += sL;
            mOutBuf[static_cast<size_t>(outSlot) * 2 + 1] += sR;
        } else {
            mOutBuf[static_cast<size_t>(outSlot) * 2] = sL;
            mOutBuf[static_cast<size_t>(outSlot) * 2 + 1] = sR;
        }
    }

    // Store next reference template from the natural continuation right after bestPos
    const int refStart = bestPos + mHopOut;
    for (int i = 0; i < mHopOut; ++i) {
        const int idx = std::min(mInCount - 1, refStart + i) * 2;
        mRefMono[static_cast<size_t>(i)] = 0.5f * (mInBuf[static_cast<size_t>(idx)] +
                                                   mInBuf[static_cast<size_t>(idx + 1)]);
    }
    mHasRef = true;

    mOutWrite = (mOutWrite + mHopOut) % mOutCap;
    mOutCount += mHopOut;

    // Advance nominal input read position by speed * hopOut
    mNominalReadPos += static_cast<double>(mHopOut) * ratio();

    // Compact consumed prefix from mInBuf when safe (keep searchRange margin)
    const int drop = std::max(0, static_cast<int>(std::floor(mNominalReadPos)) - mSearchRange - 4);
    if (drop > 0 && drop < mInCount) {
        const int remain = mInCount - drop;
        std::memmove(mInBuf.data(), mInBuf.data() + static_cast<size_t>(drop) * 2,
                     static_cast<size_t>(remain) * 2 * sizeof(float));
        mInCount = remain;
        mNominalReadPos -= static_cast<double>(drop);
    }
}

int TimeStretch::pullOutput(float* outStereo, int maxOutFrames) {
    if (!outStereo || maxOutFrames <= 0) return 0;

    // Bit-transparent fast path at speed 1.0x
    if (isBypassed()) {
        int written = 0;
        if (mOutCount > 0) {
            const int takeOut = std::min(mOutCount, maxOutFrames);
            for (int i = 0; i < takeOut; ++i) {
                const int slot = (mOutRead + i) % mOutCap;
                outStereo[2 * i] = mOutBuf[static_cast<size_t>(slot) * 2];
                outStereo[2 * i + 1] = mOutBuf[static_cast<size_t>(slot) * 2 + 1];
            }
            mOutRead = (mOutRead + takeOut) % mOutCap;
            mOutCount -= takeOut;
            written += takeOut;
        }
        if (written < maxOutFrames && mInCount > 0) {
            const int takeIn = std::min(mInCount, maxOutFrames - written);
            std::memcpy(outStereo + static_cast<size_t>(written) * 2, mInBuf.data(),
                        static_cast<size_t>(takeIn) * 2 * sizeof(float));
            const int remain = mInCount - takeIn;
            if (remain > 0) {
                std::memmove(mInBuf.data(), mInBuf.data() + static_cast<size_t>(takeIn) * 2,
                             static_cast<size_t>(remain) * 2 * sizeof(float));
            }
            mInCount = remain;
            mNominalReadPos = 0.0;
            mHasRef = false;
            written += takeIn;
        }
        return written;
    }

    // Generate enough WSOLA grains to satisfy maxOutFrames
    const int minInNeeded = mWindowSize + mSearchRange + 4;
    while (mOutCount < maxOutFrames &&
           static_cast<int>(std::floor(mNominalReadPos)) + minInNeeded <= mInCount &&
           mOutCount + mWindowSize < mOutCap) {
        synthesizeGrain();
    }

    const int take = std::min(mOutCount, maxOutFrames);
    for (int i = 0; i < take; ++i) {
        const int slot = (mOutRead + i) % mOutCap;
        outStereo[2 * i] = mOutBuf[static_cast<size_t>(slot) * 2];
        outStereo[2 * i + 1] = mOutBuf[static_cast<size_t>(slot) * 2 + 1];
    }
    mOutRead = (mOutRead + take) % mOutCap;
    mOutCount -= take;
    return take;
}

std::vector<float> TimeStretch::processBuffer(const float* inStereo, int inFrames,
                                              double sampleRate, float speed) {
    if (!inStereo || inFrames <= 0) return {};
    TimeStretch ts;
    ts.prepare(sampleRate, 2048);
    ts.setSpeed(speed);

    std::vector<float> out;
    out.reserve(static_cast<size_t>(std::ceil(inFrames / std::max(0.5f, speed)) + 4096) * 2);

    std::vector<float> chunk(2048 * 2);
    int inOff = 0;
    while (inOff < inFrames) {
        const int pushed = ts.pushInput(inStereo + static_cast<size_t>(inOff) * 2, inFrames - inOff);
        inOff += pushed;
        int got = 0;
        do {
            got = ts.pullOutput(chunk.data(), 2048);
            if (got > 0) {
                out.insert(out.end(), chunk.begin(), chunk.begin() + static_cast<size_t>(got) * 2);
            }
        } while (got > 0);
        if (pushed == 0 && got == 0) break;
    }
    return out;
}

}  // namespace saturn
