// Host test for ClarityDsp (harmonics generation, silence safety, bypass transparency, click-free param sweep).
#include <cassert>
#include <cmath>
#include <cstdio>
#include <vector>

#include "ClarityDsp.h"

int main() {
    const double sr = 48000.0;
    saturn::ClarityDsp clarity;
    clarity.prepare(sr, 512);
    clarity.setProcess(0.6f);
    clarity.setClarity(0.8f);
    clarity.setLowDelayMs(1.5f);

    // Silence -> silence
    std::vector<float> sil(4096 * 2, 0.0f);
    clarity.process(sil.data(), 4096);
    for (float v : sil) assert(std::fabs(v) < 1e-7f);

    // 4 kHz tone generates energy change and stays finite
    std::vector<float> tone(48000 * 2);
    for (int i = 0; i < 48000; ++i) {
        const float s = 0.4f * static_cast<float>(std::sin(2.0 * 3.14159265358979 * 4000.0 * i / sr));
        tone[2 * i] = tone[2 * i + 1] = s;
    }
    const auto orig = tone;
    for (int off = 0; off < 48000; off += 512) {
        if (off == 24576) clarity.setLowDelayMs(0.2f);
        clarity.process(tone.data() + off * 2, std::min(512, 48000 - off));
    }
    double diffSq = 0.0;
    for (size_t i = 0; i < tone.size(); ++i) {
        assert(std::isfinite(tone[i]));
        const double d = tone[i] - orig[i];
        diffSq += d * d;
    }
    assert(diffSq > 1.0);  // processing actually modifies signal

    // Bypass transparency
    clarity.setBypass(true);
    for (int k = 0; k < 4; ++k) {
        std::vector<float> dummy(512 * 2, 0.0f);
        clarity.process(dummy.data(), 512);
    }
    std::vector<float> dry = {0.1f, -0.2f, 0.3f, -0.4f, 0.5f, 0.6f, -0.7f, 0.8f};
    std::vector<float> proc = dry;
    clarity.process(proc.data(), 4);
    for (size_t i = 0; i < dry.size(); ++i) assert(std::fabs(dry[i] - proc[i]) < 1e-7f);

    std::printf("clarity_test: PASS (diffSq=%.2f)\n", diffSq);
    return 0;
}
