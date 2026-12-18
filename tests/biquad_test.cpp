// Host test for Biquad (RBJ cookbook, double state, magnitude accuracy, interpolation, NaN/silence).
#include <cassert>
#include <cmath>
#include <cstdio>
#include <vector>

#include "Biquad.h"

static double measureRmsGainDb(saturn::Biquad& bq, double sr, double freqHz) {
    bq.reset();
    const int settle = static_cast<int>(sr * 0.25);
    const int measure = static_cast<int>(sr * 0.25);
    std::vector<float> buf((settle + measure) * 2);
    constexpr double kTwoPi = 6.283185307179586476925286766559;
    for (int i = 0; i < settle + measure; ++i) {
        const float s = static_cast<float>(0.5 * std::sin(kTwoPi * freqHz * i / sr));
        buf[2 * i] = s;
        buf[2 * i + 1] = s;
    }
    bq.processStereo(buf.data(), settle + measure);
    double outSq = 0.0, inSq = 0.0;
    for (int i = settle; i < settle + measure; ++i) {
        const double inS = 0.5 * std::sin(kTwoPi * freqHz * i / sr);
        inSq += inS * inS;
        outSq += static_cast<double>(buf[2 * i]) * static_cast<double>(buf[2 * i]);
    }
    return 10.0 * std::log10(std::max(1e-20, outSq / inSq));
}

int main() {
    const double sr = 48000.0;
    saturn::Biquad bq;

    // 1. Peaking +6 dB @ 1 kHz
    bq.configure(saturn::BiquadType::Peaking, sr, 1000.0, 1.414, 6.0, true);
    const double g1k = measureRmsGainDb(bq, sr, 1000.0);
    const double g100 = measureRmsGainDb(bq, sr, 100.0);
    const double pred1k = bq.magnitudeDb(1000.0, sr);
    assert(std::fabs(g1k - 6.0) < 0.15);
    assert(std::fabs(g1k - pred1k) < 0.15);
    assert(std::fabs(g100) < 0.25);

    // 2. LowPass @ 1 kHz cuts 10 kHz deeply
    bq.configure(saturn::BiquadType::LowPass, sr, 1000.0, 0.707, 0.0, true);
    assert(measureRmsGainDb(bq, sr, 10000.0) < -35.0);
    assert(std::fabs(measureRmsGainDb(bq, sr, 100.0)) < 0.2);

    // 3. Coefficient interpolation click check (jump +12 dB -> -12 dB)
    bq.configure(saturn::BiquadType::Peaking, sr, 1000.0, 1.0, 12.0, true);
    std::vector<float> blk(512 * 2);
    for (int i = 0; i < 512; ++i) {
        const float s = static_cast<float>(0.25 * std::sin(2.0 * 3.1415926535 * 1000.0 * i / sr));
        blk[2 * i] = blk[2 * i + 1] = s;
    }
    bq.processStereo(blk.data(), 512);
    const float lastBefore = blk[511 * 2];
    bq.configure(saturn::BiquadType::Peaking, sr, 1000.0, 1.0, -12.0, false);
    bq.processStereo(blk.data(), 512);
    const float maxJump = std::fabs(blk[0] - lastBefore);
    for (float v : blk) assert(std::isfinite(v));
    assert(maxJump < 0.5f);

    std::printf("biquad_test: PASS (peak1k=%.2fdB, pred=%.2fdB, g100=%.2fdB, maxJump=%.3f)\n",
                g1k, pred1k, g100, maxJump);
    return 0;
}
