// Host test for TimeStretch (speed 1.0 bit-transparent, 0.5x/1.5x/2.0x length ratio, continuity).
#include <cassert>
#include <cmath>
#include <cstdio>
#include <vector>

#include "TimeStretch.h"

int main() {
    const double sr = 48000.0;
    const int frames = 48000;  // 1.0 s 440 Hz sine
    std::vector<float> in(frames * 2);
    for (int i = 0; i < frames; ++i) {
        const float s = 0.5f * static_cast<float>(std::sin(2.0 * 3.14159265358979 * 440.0 * i / sr));
        in[2 * i] = s;
        in[2 * i + 1] = s;
    }

    // 1. Speed 1.0 is bit-transparent
    auto out1 = saturn::TimeStretch::processBuffer(in.data(), frames, sr, 1.0f);
    assert(static_cast<int>(out1.size() / 2) == frames);
    float maxDiff = 0.0f;
    for (size_t i = 0; i < in.size(); ++i) maxDiff = std::max(maxDiff, std::fabs(in[i] - out1[i]));
    assert(maxDiff < 1e-7f);

    // 2. Speed 1.5 -> output length ~ 0.67 * input
    auto out15 = saturn::TimeStretch::processBuffer(in.data(), frames, sr, 1.5f);
    const double ratio15 = (out15.size() / 2.0) / frames;
    assert(std::fabs(ratio15 - (1.0 / 1.5)) < 0.12);

    // 3. Speed 0.5 -> output length ~ 2.0 * input, no NaN/Inf, smooth continuity
    auto out05 = saturn::TimeStretch::processBuffer(in.data(), frames, sr, 0.5f);
    const double ratio05 = (out05.size() / 2.0) / frames;
    assert(std::fabs(ratio05 - 2.0) < 0.18);

    float maxJump = 0.0f;
    for (size_t i = 2; i < out05.size(); i += 2) {
        assert(std::isfinite(out05[i]));
        maxJump = std::max(maxJump, std::fabs(out05[i] - out05[i - 2]));
    }
    // 440 Hz @ 48 kHz max sample delta is ~0.029 * 2 = 0.058 -> allow generous margin < 0.15
    assert(maxJump < 0.15f);

    std::printf("time_stretch_test: PASS (bypassDiff=%.2e, ratio1.5=%.2f, ratio0.5=%.2f, maxJump=%.3f)\n",
                maxDiff, ratio15, ratio05, maxJump);
    return 0;
}
