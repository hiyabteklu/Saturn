#include "Transport.h"

#include <algorithm>
#include <cmath>

namespace saturn {

namespace {
constexpr double kHalfPi = 1.57079632679489661923;
}  // namespace

void Transport::setCrossfadeSeconds(float sec) {
    mCrossfadeSec.store(std::clamp(sec, 0.0f, 12.0f), std::memory_order_relaxed);
}

void Transport::equalPowerGains(float t, float& outGain, float& inGain) {
    const double c = std::clamp(static_cast<double>(t), 0.0, 1.0);
    const double angle = c * kHalfPi;
    outGain = static_cast<float>(std::cos(angle));
    inGain = static_cast<float>(std::sin(angle));
}

void Transport::setABLoop(int64_t aFrame, int64_t bFrame) {
    if (aFrame >= 0 && bFrame > aFrame) {
        mLoopA.store(aFrame, std::memory_order_relaxed);
        mLoopB.store(bFrame, std::memory_order_relaxed);
    } else {
        clearABLoop();
    }
}

void Transport::clearABLoop() {
    mLoopA.store(-1, std::memory_order_relaxed);
    mLoopB.store(-1, std::memory_order_relaxed);
}

bool Transport::hasABLoop() const {
    const int64_t a = mLoopA.load(std::memory_order_relaxed);
    const int64_t b = mLoopB.load(std::memory_order_relaxed);
    return a >= 0 && b > a;
}

void Transport::setSpeed(float speed) {
    mSpeed.store(std::clamp(speed, 0.5f, 2.0f), std::memory_order_relaxed);
}

}  // namespace saturn
