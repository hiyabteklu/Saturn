// Host test for Resampler (44.1k -> 48k, 96k -> 48k, length accuracy, passband flatness, stopband rejection).
#include <cassert>
#include <cmath>
#include <cstdio>
#include <vector>

#include "Resampler.h"

int main() {
    // 1. 44.1 kHz -> 48 kHz 1 kHz sine preserves frequency and amplitude
    const double inSr = 44100.0;
    const double outSr = 48000.0;
    const int inFrames = 44100;
    std::vector<float> in(inFrames * 2);
    for (int i = 0; i < inFrames; ++i) {
        const float s = 0.5f * static_cast<float>(std::sin(2.0 * 3.14159265358979 * 1000.0 * i / inSr));
        in[2 * i] = s;
        in[2 * i + 1] = -s;
    }
    auto out = saturn::Resampler::resampleBuffer(in.data(), inFrames, inSr, outSr);
    const int outFrames = static_cast<int>(out.size() / 2);
    assert(std::abs(outFrames - 48000) <= 2);

    double sq = 0.0;
    for (int i = 4000; i < outFrames - 4000; ++i) sq += out[2 * i] * out[2 * i];
    const double rms = std::sqrt(sq / (outFrames - 8000));
    const double expectedRms = 0.5 / std::sqrt(2.0);
    const double errDb = 20.0 * std::log10(rms / expectedRms);
    assert(std::fabs(errDb) < 0.1);

    // 2. Stopband attenuation: 96 kHz -> 48 kHz with 30 kHz ultrasonic tone (> 24 kHz Nyquist)
    const int hiFrames = 24000;
    std::vector<float> hi(hiFrames * 2);
    for (int i = 0; i < hiFrames; ++i) {
        const float s = static_cast<float>(std::sin(2.0 * 3.14159265358979 * 30000.0 * i / 96000.0));
        hi[2 * i] = hi[2 * i + 1] = s;
    }
    auto hiOut = saturn::Resampler::resampleBuffer(hi.data(), hiFrames, 96000.0, 48000.0);
    double leakPeak = 0.0;
    const int ho = static_cast<int>(hiOut.size() / 2);
    for (int i = 1000; i < ho - 1000; ++i) {
        leakPeak = std::max(leakPeak, static_cast<double>(std::fabs(hiOut[2 * i])));
    }
    const double stopDb = 20.0 * std::log10(std::max(1e-10, leakPeak));
    assert(stopDb < -105.0);

    std::printf("resampler_test: PASS (outFrames=%d, passErr=%.4fdB, stopband=%.1fdB)\n",
                outFrames, errDb, stopDb);
    return 0;
}
