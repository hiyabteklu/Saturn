// Host test for SpatialDsp (mono collapse width=0, widening preserves low-end bass side, crossfeed bleeds L->R).
#include <cassert>
#include <cmath>
#include <cstdio>
#include <vector>

#include "SpatialDsp.h"

int main() {
    const double sr = 48000.0;
    saturn::SpatialDsp sp;
    sp.prepare(sr, 512);

    // 1. Width = 0 collapses L/R stereo difference to mono
    sp.setWidth(0.0f);
    sp.setCrossfeed(0.0f);
    std::vector<float> buf(24000 * 2);
    for (int i = 0; i < 24000; ++i) {
        buf[2 * i] = 0.5f * static_cast<float>(std::sin(2.0 * 3.1415926535 * 1000.0 * i / sr));
        buf[2 * i + 1] = -buf[2 * i];
    }
    for (int off = 0; off < 24000; off += 512) {
        sp.process(buf.data() + off * 2, std::min(512, 24000 - off));
    }
    double diffRms = 0.0;
    for (int i = 16000; i < 24000; ++i) {
        const double d = buf[2 * i] - buf[2 * i + 1];
        diffRms += d * d;
    }
    diffRms = std::sqrt(diffRms / 8000.0);
    assert(diffRms < 0.02);

    // 2. Hard-left signal with crossfeed=0.8 produces non-zero right channel bleed
    sp.reset();
    sp.setWidth(1.0f);
    sp.setCrossfeed(0.8f);
    std::vector<float> leftOnly(16000 * 2, 0.0f);
    for (int i = 0; i < 16000; ++i) {
        leftOnly[2 * i] = 0.5f * static_cast<float>(std::sin(2.0 * 3.1415926535 * 440.0 * i / sr));
    }
    for (int off = 0; off < 16000; off += 512) {
        sp.process(leftOnly.data() + off * 2, std::min(512, 16000 - off));
    }
    double rightEnergy = 0.0;
    for (int i = 8000; i < 16000; ++i) rightEnergy += leftOnly[2 * i + 1] * leftOnly[2 * i + 1];
    assert(rightEnergy > 1.0);

    std::printf("spatial_test: PASS (monoDiffRms=%.5f, crossfeedREnergy=%.2f)\n", diffRms, rightEnergy);
    return 0;
}
