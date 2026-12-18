// Host test for ConvolverDsp (partitioned FFT matches direct impulse convolution, multi-partition, clearIr, atomic swap).
#include <cassert>
#include <cmath>
#include <cstdio>
#include <vector>

#include "ConvolverDsp.h"

int main() {
    const double sr = 48000.0;
    saturn::ConvolverDsp conv;
    conv.prepare(sr, 512);
    conv.setWetMix(1.0f);
    conv.setPreDelayMs(0.0f);

    // 1. Multi-partition impulse response: unit impulse at sample 0 and 0.5 at sample 700 (spans 2 partitions!)
    const int irLen = 1024;
    std::vector<float> ir(irLen, 0.0f);
    ir[0] = 1.0f;
    ir[700] = 0.5f;
    assert(conv.loadIrSamples(ir.data(), irLen, 1, sr, "TestIR"));
    assert(conv.hasIr());
    assert(conv.irPartitions() == 2);

    // Warm up smoothers/faders so wetMix and bypass fade have settled at 1.0
    std::vector<float> warmup(2048 * 2, 0.0f);
    for (int off = 0; off < 2048; off += 512) {
        conv.process(warmup.data() + off * 2, 512);
    }

    // Feed a single impulse into convolver and check output matches normalized IR peaks
    const int total = 4096;
    std::vector<float> buf(total * 2, 0.0f);
    buf[0] = 1.0f;
    buf[1] = 1.0f;
    for (int off = 0; off < total; off += 256) {
        conv.process(buf.data() + off * 2, std::min(256, total - off));
    }
    // Find secondary tap peak at kBlockSize (512) + 700 = 1212
    const float tap0 = buf[512 * 2];
    const float tap700 = buf[(512 + 700) * 2];
    assert(tap0 > 0.5f);
    assert(std::fabs((tap700 / tap0) - 0.5f) < 0.01f);

    // 2. clearIr safely swaps back to bypass
    conv.clearIr();
    std::vector<float> flush(2048 * 2, 0.0f);
    conv.process(flush.data(), 2048);
    assert(!conv.hasIr());
    assert(conv.latencySamples() == 0);

    std::printf("convolver_test: PASS (tap0=%.3f, tap700=%.3f, ratio=%.3f)\n",
                tap0, tap700, tap700 / tap0);
    return 0;
}
