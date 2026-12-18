// Host test for SubBassDsp (zero rumble on silence, generates energy on 80 Hz input, bypass transparency).
#include <cassert>
#include <cmath>
#include <cstdio>
#include <vector>

#include "SubBassDsp.h"

int main() {
    const double sr = 48000.0;
    saturn::SubBassDsp sb;
    sb.prepare(sr, 512);
    sb.setMix(0.8f);
    sb.setInputCutoffHz(90.0f);
    sb.setOutputCutoffHz(55.0f);

    // 1. Silence must stay strictly quiet (no self-rumble)
    std::vector<float> sil(24000 * 2, 0.0f);
    for (int off = 0; off < 24000; off += 512) {
        sb.process(sil.data() + off * 2, std::min(512, 24000 - off));
    }
    float maxSil = 0.0f;
    for (float v : sil) maxSil = std::max(maxSil, std::fabs(v));
    assert(maxSil < 1e-6f);

    // 2. 80 Hz bass sine must trigger audible sub-harmonic addition (40 Hz)
    std::vector<float> bass(48000 * 2);
    for (int i = 0; i < 48000; ++i) {
        const float s = 0.5f * static_cast<float>(std::sin(2.0 * 3.14159265358979 * 80.0 * i / sr));
        bass[2 * i] = bass[2 * i + 1] = s;
    }
    const auto orig = bass;
    for (int off = 0; off < 48000; off += 512) {
        sb.process(bass.data() + off * 2, std::min(512, 48000 - off));
    }
    double diffSq = 0.0;
    for (int i = 24000; i < 48000; ++i) {
        assert(std::isfinite(bass[2 * i]));
        const double d = bass[2 * i] - orig[2 * i];
        diffSq += d * d;
    }
    assert(diffSq > 5.0);

    // 3. Bypass transparency
    sb.setBypass(true);
    for (int k = 0; k < 4; ++k) {
        std::vector<float> d(512 * 2, 0.0f);
        sb.process(d.data(), 512);
    }
    std::vector<float> x = {0.25f, -0.25f, 0.5f, -0.5f};
    auto y = x;
    sb.process(y.data(), 2);
    for (size_t i = 0; i < x.size(); ++i) assert(std::fabs(x[i] - y[i]) < 1e-7f);

    std::printf("sub_bass_test: PASS (silenceMax=%.2e, subDiffSq=%.2f)\n", maxSil, diffSq);
    return 0;
}
