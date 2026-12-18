// Host test for DynamicsDsp (upward boost on quiet signal, downward taming on loud signal, solo, silence safety).
#include <cassert>
#include <cmath>
#include <cstdio>
#include <vector>

#include "DynamicsDsp.h"

static double runRms(saturn::DynamicsDsp& d, double sr, float amp, double freq) {
    d.reset();
    const int n = 48000;
    std::vector<float> buf(n * 2);
    for (int i = 0; i < n; ++i) {
        const float s = amp * static_cast<float>(std::sin(2.0 * 3.14159265358979 * freq * i / sr));
        buf[2 * i] = buf[2 * i + 1] = s;
    }
    for (int off = 0; off < n; off += 512) {
        d.process(buf.data() + off * 2, std::min(512, n - off));
    }
    double sq = 0.0;
    for (int i = 24000; i < n; ++i) sq += buf[2 * i] * buf[2 * i];
    return std::sqrt(sq / 24000.0);
}

int main() {
    const double sr = 48000.0;
    saturn::DynamicsDsp dyn;
    dyn.prepare(sr, 512);
    dyn.setAmount(1.0f);

    // 1. Quiet signal (-40 dBFS = 0.01) gets boosted upward
    const double quietInRms = 0.01 / std::sqrt(2.0);
    const double quietOutRms = runRms(dyn, sr, 0.01f, 1000.0);
    assert(quietOutRms > quietInRms * 1.25);

    // 2. Loud signal (0 dBFS = 1.0) gets compressed downward
    const double loudInRms = 1.0 / std::sqrt(2.0);
    const double loudOutRms = runRms(dyn, sr, 1.0f, 1000.0);
    assert(loudOutRms < loudInRms * 0.85);

    // 3. Silence stays silent
    const double silOut = runRms(dyn, sr, 0.0f, 1000.0);
    assert(silOut < 1e-6);

    // 4. Band solo isolates low band (100 Hz louder than 5 kHz when solo=1)
    dyn.setSoloBand(1);
    const double lowSolo = runRms(dyn, sr, 0.25f, 100.0);
    const double highInLowSolo = runRms(dyn, sr, 0.25f, 5000.0);
    assert(lowSolo > highInLowSolo * 20.0);

    std::printf("dynamics_test: PASS (quietRatio=%.2fx, loudRatio=%.2fx, soloRatio=%.1fx)\n",
                quietOutRms / quietInRms, loudOutRms / loudInRms, lowSolo / highInLowSolo);
    return 0;
}
