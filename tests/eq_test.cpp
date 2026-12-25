// Host test for ParametricEq (20 bands, 10-band graphic, auto-preamp, bypass transparency).
#include <cassert>
#include <cmath>
#include <cstdio>
#include <vector>

#include "ParametricEq.h"

int main() {
    const double sr = 48000.0;
    saturn::ParametricEq eq;
    eq.prepare(sr, 512);

    // 1. Flat EQ is bit-transparent
    std::vector<float> in(512 * 2), out(512 * 2);
    for (int i = 0; i < 512; ++i) {
        in[2 * i] = std::sin(0.05f * i) * 0.5f;
        in[2 * i + 1] = std::cos(0.07f * i) * 0.4f;
    }
    out = in;
    eq.process(out.data(), 512);
    float maxDiff = 0.0f;
    for (size_t i = 0; i < in.size(); ++i) maxDiff = std::max(maxDiff, std::fabs(in[i] - out[i]));
    assert(maxDiff < 1e-6f);

    // 2. Graphic +12 dB @ 1 kHz boosts ~+12 dB without auto-preamp
    eq.setAutoPreamp(false);
    eq.setGraphicBand(5, 12.0f);  // 1 kHz
    std::vector<float> warm(48000 * 2);
    for (int i = 0; i < 48000; ++i) {
        const float s = static_cast<float>(0.1 * std::sin(2.0 * 3.14159265358979 * 1000.0 * i / sr));
        warm[2 * i] = warm[2 * i + 1] = s;
    }
    eq.process(warm.data(), 48000);
    double outSq = 0.0;
    for (int i = 24000; i < 48000; ++i) outSq += warm[2 * i] * warm[2 * i];
    const double gainDb = 10.0 * std::log10(outSq / (24000.0 * 0.1 * 0.1 * 0.5));
    assert(std::fabs(gainDb - 12.0) < 0.5);

    // 3. Auto-preamp lowers effective preamp by min(0.4 * maxBoostDb, 4.0)
    eq.setAutoPreamp(true);
    std::vector<float> trig(512 * 2, 0.0f);
    eq.process(trig.data(), 512);
    assert(std::fabs(eq.effectivePreampDb() - (-4.0f)) < 0.25f);

    eq.setGraphicBand(5, 5.0f);  // +5 dB -> -2.0 dB auto preamp
    eq.process(trig.data(), 512);
    assert(std::fabs(eq.effectivePreampDb() - (-2.0f)) < 0.25f);

    // 4. Bypass stops processing cleanly
    eq.setBypass(true);
    for (int k = 0; k < 5; ++k) {
        out = in;
        eq.process(out.data(), 512);
    }
    maxDiff = 0.0f;
    for (size_t i = 0; i < in.size(); ++i) maxDiff = std::max(maxDiff, std::fabs(in[i] - out[i]));
    assert(maxDiff < 1e-6f);

    std::printf("eq_test: PASS (boost1k=%.2fdB, autoPreamp=%.2fdB, bypassMaxDiff=%.2e)\n",
                gainDb, eq.effectivePreampDb(), maxDiff);
    return 0;
}
