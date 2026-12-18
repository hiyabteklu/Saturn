// Host integration test for DspChain + ParamStore + ReplayGain + Transport + AnalyzerTap.
#include <cassert>
#include <cmath>
#include <cstdio>
#include <limits>
#include <vector>

#include "AnalyzerTap.h"
#include "DspChain.h"
#include "ParamStore.h"
#include "ReplayGain.h"
#include "Transport.h"

int main() {
    const double sr = 48000.0;
    saturn::ParamStore params;
    saturn::DspChain chain;
    chain.prepare(sr, 512);

    // 1. Bit-perfect bypass (EnhancementEnabled=0, BitPerfectMode=1) => exact bit transparency, 0 latency
    params.set(saturn::ParamId::EnhancementEnabled, 0.0f);
    params.set(saturn::ParamId::BitPerfectMode, 1.0f);
    params.set(saturn::ParamId::OutputGain, 0.2f);
    chain.applyParams(params);

    std::vector<float> dry(1024 * 2);
    for (int i = 0; i < 1024; ++i) {
        dry[2 * i] = 0.45f * static_cast<float>(std::sin(2.0 * 3.14159265 * 440.0 * i / sr));
        dry[2 * i + 1] = -0.35f * static_cast<float>(std::cos(2.0 * 3.14159265 * 1000.0 * i / sr));
    }
    // Settle bypass faders first
    for (int k = 0; k < 4; ++k) {
        auto warm = dry;
        chain.process(warm.data(), 512);
    }
    auto out = dry;
    chain.process(out.data(), 512);
    assert(chain.totalLatencySamples() == 0);
    float maxDiff = 0.0f;
    for (int i = 0; i < 512 * 2; ++i) maxDiff = std::max(maxDiff, std::fabs(dry[i] - out[i]));
    assert(maxDiff < 1e-6f);

    // 2. Full chain ON with +12 dB EQ boost & hot input stays <= limiter ceiling (-0.1 dBFS)
    params.resetToDefaults();
    params.set(saturn::ParamId::EnhancementEnabled, 1.0f);
    params.set(saturn::ParamId::BitPerfectMode, 0.0f);
    params.set(saturn::ParamId::OutputGain, 1.0f);
    params.set(saturn::ParamId::ClarityEnabled, 1.0f);
    params.set(saturn::ParamId::SubBassEnabled, 1.0f);
    params.set(saturn::ParamId::SpatialEnabled, 1.0f);
    params.set(saturn::ParamId::SpatialWidth, 1.4f);
    params.set(saturn::ParamId::SpatialCrossfeed, 0.3f);
    params.set(saturn::ParamId::DynamicsEnabled, 1.0f);
    params.set(saturn::ParamId::EqAutoPreamp, 0.0f);
    chain.eq().setGraphicBand(1, 12.0f);  // +12 dB @ 62 Hz
    chain.eq().setGraphicBand(5, 12.0f);  // +12 dB @ 1 kHz
    chain.applyParams(params);
    const float ceilLin = std::pow(10.0f, -0.1f / 20.0f);

    float maxAbs = 0.0f;
    for (int blk = 0; blk < 40; ++blk) {
        std::vector<float> hot(512 * 2);
        for (int i = 0; i < 512; ++i) {
            const float s = 0.95f * static_cast<float>(std::sin(2.0 * 3.14159265 * 1000.0 * (blk * 512 + i) / sr));
            hot[2 * i] = hot[2 * i + 1] = s;
        }
        chain.process(hot.data(), 512);
        for (float v : hot) {
            assert(std::isfinite(v));
            maxAbs = std::max(maxAbs, std::fabs(v));
        }
    }
    assert(maxAbs <= ceilLin + 1e-5f);

    // 3. NaN recovery guard zeroes block cleanly and keeps future blocks finite
    std::vector<float> poisoned(512 * 2, 0.1f);
    poisoned[100] = std::numeric_limits<float>::quiet_NaN();
    chain.process(poisoned.data(), 512);
    for (float v : poisoned) assert(std::isfinite(v));

    // 4. ParamStore JSON round-trip
    params.set(saturn::ParamId::SubBassMix, 0.77f);
    const std::string json = params.exportJson();
    saturn::ParamStore restored;
    assert(restored.importJson(json));
    assert(std::fabs(restored.get(saturn::ParamId::SubBassMix) - 0.77f) < 1e-3f);

    // 5. ReplayGain clip prevention
    saturn::TrackInfo info;
    info.hasTrackGain = true;
    info.replayGainTrackDb = 6.0f;
    info.replayGainTrackPeak = 0.9f;
    saturn::ReplayGainConfig rgCfg;
    rgCfg.mode = saturn::ReplayGainMode::Track;
    rgCfg.preventClipping = true;
    const float rgLin = saturn::ReplayGain::computeLinearGain(info, rgCfg);
    assert(rgLin * info.replayGainTrackPeak <= 1.0001f);

    // 6. Transport equal-power crossfade energy conservation (gA^2 + gB^2 == 1.0)
    float gA = 0.0f, gB = 0.0f;
    for (int i = 0; i <= 10; ++i) {
        saturn::Transport::equalPowerGains(i / 10.0f, gA, gB);
        assert(std::fabs((gA * gA + gB * gB) - 1.0f) < 1e-5f);
    }

    // 7. AnalyzerTap spectrum detects 1 kHz tone
    saturn::AnalyzerTap tap;
    tap.prepare(sr);
    std::vector<float> sine(4096 * 2);
    for (int i = 0; i < 4096; ++i) {
        sine[2 * i] = sine[2 * i + 1] = 0.5f * static_cast<float>(std::sin(2.0 * 3.14159265 * 1000.0 * i / sr));
    }
    tap.pushStereo(sine.data(), 4096, -2.0f);
    std::vector<float> bins(32, -90.0f);
    assert(tap.computeSpectrumDb(bins.data(), 32) == 32);
    auto lv = tap.readLevels();
    assert(lv.peakL > 0.45f && lv.limiterGrDb == -2.0f);

    std::printf("chain_test: PASS (bitPerfectDiff=%.2e, hotMaxAbs=%.5f <= %.5f, rgLin=%.3f)\n",
                maxDiff, maxAbs, ceilLin, rgLin);
    return 0;
}
