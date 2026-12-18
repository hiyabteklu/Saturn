// Host test for LookaheadLimiter (brickwall ceiling with +12 dB hot input, GR meter, bypass).
#include <cassert>
#include <cmath>
#include <cstdio>
#include <vector>

#include "LookaheadLimiter.h"

int main() {
    const double sr = 48000.0;
    saturn::LookaheadLimiter lim;
    lim.prepare(sr, 512);
    lim.setCeilingDb(-0.1f);
    lim.setReleaseMs(120.0f);
    const float ceilLin = std::pow(10.0f, -0.1f / 20.0f);

    // +12 dB hot full-scale sine wave (peak ~3.98)
    const int total = 48000;
    std::vector<float> buf(total * 2);
    for (int i = 0; i < total; ++i) {
        const float s = 3.981f * static_cast<float>(std::sin(2.0 * 3.14159265358979 * 997.0 * i / sr));
        buf[2 * i] = s;
        buf[2 * i + 1] = -s;
    }

    float maxAbs = 0.0f;
    for (int off = 0; off < total; off += 512) {
        const int n = std::min(512, total - off);
        lim.process(buf.data() + off * 2, n);
        for (int i = 0; i < n * 2; ++i) {
            assert(std::isfinite(buf[off * 2 + i]));
            maxAbs = std::max(maxAbs, std::fabs(buf[off * 2 + i]));
        }
    }
    assert(maxAbs <= ceilLin + 1e-5f);
    const float activeGrDb = lim.gainReductionDb();
    assert(activeGrDb < -10.0f);
    assert(lim.latencySamples() > 0);

    // Bypass = bit-transparent, 0 latency
    lim.setBypass(true);
    assert(lim.latencySamples() == 0);
    std::vector<float> test(256 * 2, 0.333f);
    lim.process(test.data(), 256);
    for (float v : test) assert(std::fabs(v - 0.333f) < 1e-7f);

    std::printf("limiter_test: PASS (maxAbs=%.5f <= ceil=%.5f, GR=%.2fdB)\n",
                maxAbs, ceilLin, activeGrDb);
    return 0;
}
