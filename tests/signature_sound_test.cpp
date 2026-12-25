// Host verification tests for Batch S & C2:
// SignatureTables, SaturnPowerDsp, SaturnSpatialSuiteDsp, SaturnCrystalDsp,
// ReverbDsp, AgcDsp, LoudnessMatcher, and full-chain Signature CPU/safety.

#include <algorithm>
#include <cassert>
#include <chrono>
#include <cmath>
#include <cstdio>
#include <random>
#include <vector>

#include "AgcDsp.h"
#include "DspChain.h"
#include "Fft.h"
#include "LoudnessMatcher.h"
#include "ParamStore.h"
#include "ReverbDsp.h"
#include "SaturnCrystalDsp.h"
#include "SaturnPowerDsp.h"
#include "SaturnSpatialSuiteDsp.h"
#include "SignatureTables.h"

namespace {
constexpr double kSr = 48000.0;
constexpr double kTwoPi = 6.28318530717958647692;

double rmsStereo(const std::vector<float>& buf, int startFrame = 0) {
    const int frames = static_cast<int>(buf.size() / 2);
    if (frames <= startFrame) return 0.0;
    double sum = 0.0;
    for (int i = startFrame; i < frames; ++i) {
        const double l = buf[2 * i], r = buf[2 * i + 1];
        sum += 0.5 * (l * l + r * r);
    }
    return std::sqrt(sum / static_cast<double>(frames - startFrame));
}

double peakStereo(const std::vector<float>& buf) {
    double p = 0.0;
    for (float v : buf) {
        assert(std::isfinite(v));
        p = std::max(p, static_cast<double>(std::fabs(v)));
    }
    return p;
}

double bandEnergy(const std::vector<float>& stereo, double loHz, double hiHz, int startFrame = 0) {
    const int n = 4096;
    const int frames = static_cast<int>(stereo.size() / 2);
    if (frames - startFrame < n) return 0.0;
    saturn::Fft fft;
    fft.prepare(n);
    std::vector<float> in(n), re(n / 2 + 1), im(n / 2 + 1);
    for (int i = 0; i < n; ++i) {
        const double w = 0.5 * (1.0 - std::cos(kTwoPi * i / (n - 1)));
        const int idx = startFrame + i;
        in[i] = static_cast<float>(0.5 * (stereo[2 * idx] + stereo[2 * idx + 1]) * w);
    }
    fft.forwardReal(in.data(), re.data(), im.data());
    const int kLo = std::max(1, static_cast<int>(loHz * n / kSr));
    const int kHi = std::min(n / 2 - 1, static_cast<int>(hiHz * n / kSr));
    double e = 0.0;
    for (int k = kLo; k <= kHi; ++k) {
        e += static_cast<double>(re[k]) * re[k] + static_cast<double>(im[k]) * im[k];
    }
    return std::sqrt(e);
}

double iaccStereo(const std::vector<float>& buf, int startFrame) {
    const int frames = static_cast<int>(buf.size() / 2);
    double num = 0.0, denL = 0.0, denR = 0.0;
    for (int i = startFrame; i < frames; ++i) {
        const double l = buf[2 * i], r = buf[2 * i + 1];
        num += l * r;
        denL += l * l;
        denR += r * r;
    }
    const double d = std::sqrt(denL * denR);
    return d > 1e-12 ? num / d : 0.0;
}

void testTables() {
    for (int i = 0; i < static_cast<int>(saturn::OutputClass::Count); ++i) {
        const auto& p = saturn::getOutputClassProfile(static_cast<saturn::OutputClass>(i));
        assert(p.name != nullptr && p.name[0] != '\0');
        assert(p.limiterCeilingDb <= 0.0f && p.limiterCeilingDb >= -6.0f);
    }
    assert(saturn::getOutputClassProfile(saturn::OutputClass::PhoneSpeaker).speakerTarget);
    assert(saturn::getOutputClassProfile(saturn::OutputClass::BluetoothSpeaker).speakerTarget);
    assert(!saturn::getOutputClassProfile(saturn::OutputClass::WiredInEar).speakerTarget);

    for (int i = 0; i < static_cast<int>(saturn::PowerMode::Count); ++i) {
        assert(saturn::getPowerModeDescriptor(static_cast<saturn::PowerMode>(i)).name != nullptr);
    }
    for (int i = 0; i < static_cast<int>(saturn::CrystalMode::Count); ++i) {
        assert(saturn::getCrystalModeDescriptor(static_cast<saturn::CrystalMode>(i)).name != nullptr);
    }
    for (int i = 0; i < static_cast<int>(saturn::ReverbMode::Count); ++i) {
        assert(saturn::getReverbModeDescriptor(static_cast<saturn::ReverbMode>(i)).rt60Sec > 0.1f);
    }
    for (int i = 0; i < static_cast<int>(saturn::SpatialPreset::Count); ++i) {
        assert(saturn::getSpatialPresetDescriptor(static_cast<saturn::SpatialPreset>(i)).name != nullptr);
    }

    const auto& eqPresets = saturn::getAllEqPresets10();
    assert(eqPresets.size() == 28);
    auto r5 = saturn::resampleEqCurve(eqPresets[1].gainsDb, saturn::kDefaultEq5Freqs.data(), 5);
    auto r20 = saturn::resampleEqCurve(eqPresets[1].gainsDb, saturn::kDefaultEq20Freqs.data(), 20);
    auto r31 = saturn::resampleEqCurve(eqPresets[1].gainsDb, saturn::kDefaultEq31Freqs.data(), 31);
    assert(r5.size() == 5 && r20.size() == 20 && r31.size() == 31);
    std::printf("[PASS] SignatureTables (7 outputs, 9 power, 4 crystal, 6 reverb, 7 spatial, 28 EQ presets)\n");
}

void testSaturnPower() {
    saturn::SaturnPowerDsp dsp;
    dsp.prepare(kSr, 512);
    dsp.setOutputClass(saturn::OutputClass::WiredInEar);
    dsp.setMode(saturn::PowerMode::WideNormal, true);
    dsp.setAmount(100.0f);
    dsp.setBypass(true);
    dsp.reset();

    // 1. Bit-exact bypass
    const int n = 4096;
    std::vector<float> buf(n * 2);
    for (int i = 0; i < n; ++i) {
        const float s = 0.25f * static_cast<float>(std::sin(kTwoPi * 440.0 * i / kSr));
        buf[2 * i] = s;
        buf[2 * i + 1] = s;
    }
    auto ref = buf;
    dsp.process(buf.data(), n);
    double maxDiff = 0.0;
    for (size_t i = 0; i < buf.size(); ++i) maxDiff = std::max(maxDiff, std::fabs(double(buf[i]) - double(ref[i])));
    assert(maxDiff == 0.0);

    // 2. Dynamic contour changes with quiet vs loud input
    dsp.setBypass(false);
    dsp.reset();
    dsp.setContour(100.0f);
    std::vector<float> quiet(24000 * 2), loud(24000 * 2);
    for (int i = 0; i < 24000; ++i) {
        const float q = 0.02f * static_cast<float>(std::sin(kTwoPi * 100.0 * i / kSr));
        const float l = 0.50f * static_cast<float>(std::sin(kTwoPi * 100.0 * i / kSr));
        quiet[2 * i] = quiet[2 * i + 1] = q;
        loud[2 * i] = loud[2 * i + 1] = l;
    }
    dsp.process(quiet.data(), 24000);
    const float contourQuiet = dsp.lastContourLowDb();
    dsp.process(loud.data(), 24000);
    const float contourLoud = dsp.lastContourLowDb();
    assert(contourQuiet > contourLoud + 1.0f);

    // 3. Warmth generates gentle harmonics (finite, bounded)
    dsp.reset();
    dsp.setContour(0.0f);
    dsp.setDynamics(0.0f);
    dsp.setWarmth(100.0f);
    std::vector<float> tone(16384 * 2);
    for (int i = 0; i < 16384; ++i) {
        const float s = 0.35f * static_cast<float>(std::sin(kTwoPi * 500.0 * i / kSr));
        tone[2 * i] = tone[2 * i + 1] = s;
    }
    dsp.process(tone.data(), 16384);
    assert(peakStereo(tone) < 2.0);
    const double h2 = bandEnergy(tone, 950.0, 1050.0, 8192);
    const double fund = bandEnergy(tone, 450.0, 550.0, 8192);
    assert(fund > 1e-4 && h2 / fund > 0.002);
    std::printf("[PASS] SaturnPowerDsp (bypass=0, contour quiet=%.2f dB vs loud=%.2f dB, H2/F1=%.3f)\n",
                contourQuiet, contourLoud, h2 / fund);
}

void testSpatialSuite() {
    saturn::SaturnSpatialSuiteDsp dsp;
    dsp.prepare(kSr, 512);
    dsp.setTarget(saturn::SurroundTarget::Headphone);
    dsp.setSurroundVariant(saturn::SurroundVariant::Wide);
    dsp.setZSurround(90.0f);
    dsp.setZBass(70.0f);
    dsp.setZTreble(50.0f);
    dsp.setZBoost(20.0f);
    dsp.setBypass(false);
    dsp.reset();

    // 1. IACC drops on correlated noise with Z-Surround active (even at 90%)
    dsp.setZBass(0.0f);
    dsp.setZTreble(0.0f);
    dsp.setZBoost(0.0f);
    std::mt19937 rng(42);
    std::uniform_real_distribution<float> dist(-0.25f, 0.25f);
    const int n = 24000;
    std::vector<float> noise(n * 2);
    for (int i = 0; i < n; ++i) {
        const float v = dist(rng);
        noise[2 * i] = v;
        noise[2 * i + 1] = v;
    }
    dsp.process(noise.data(), n);
    const double iacc = iaccStereo(noise, 8000);
    assert(iacc < 0.96);
    assert(peakStereo(noise) < 2.5);

    // Midrange correlated signal (where human externalization & IACC cues live) drops even further
    saturn::Biquad lpMid;
    lpMid.configure(saturn::BiquadType::LowPass, kSr, 4500.0, 0.707, 0.0, true);
    std::vector<float> midNoise(n * 2);
    for (int i = 0; i < n; ++i) {
        double v = dist(rng), unused = 0.0;
        lpMid.processSampleStereo(v, unused);
        midNoise[2 * i] = midNoise[2 * i + 1] = static_cast<float>(v);
    }
    dsp.reset();
    dsp.process(midNoise.data(), n);
    const double iaccMid = iaccStereo(midNoise, 8000);
    assert(iaccMid < 0.90);

    // 2. Z-Bass 60 Hz generates 2f/3f harmonics
    dsp.reset();
    dsp.setZSurround(0.0f);
    dsp.setZTreble(0.0f);
    dsp.setZBoost(0.0f);
    dsp.setZBass(80.0f);
    dsp.setZBassHarmonicBalance(90.0f);
    std::vector<float> bass(16384 * 2);
    for (int i = 0; i < 16384; ++i) {
        const float s = 0.4f * static_cast<float>(std::sin(kTwoPi * 60.0 * i / kSr));
        bass[2 * i] = bass[2 * i + 1] = s;
    }
    dsp.process(bass.data(), 16384);
    const double eFund = bandEnergy(bass, 45.0, 75.0, 8192);
    const double eHarm = bandEnergy(bass, 105.0, 200.0, 8192);
    assert(eFund > 1e-4 && (eHarm / eFund) > 0.08);

    // 3. Phone speaker target skips cross paths & attenuates sub-bass below 35 Hz
    dsp.reset();
    dsp.setTarget(saturn::SurroundTarget::Speaker);
    dsp.setZBass(80.0f);
    std::vector<float> sub(16384 * 2);
    for (int i = 0; i < 16384; ++i) {
        const float s = 0.4f * static_cast<float>(std::sin(kTwoPi * 25.0 * i / kSr));
        sub[2 * i] = sub[2 * i + 1] = s;
    }
    const double inSubRms = rmsStereo(sub, 8192);
    dsp.process(sub.data(), 16384);
    const double outSubRms = rmsStereo(sub, 8192);
    assert(outSubRms < inSubRms * 0.25);

    // 4. All-zero controls on headphone target leave the signal strictly unchanged
    dsp.reset();
    dsp.setTarget(saturn::SurroundTarget::Headphone);
    dsp.setZBass(0.0f);
    dsp.setZTreble(0.0f);
    dsp.setZSurround(0.0f);
    dsp.setZBoost(0.0f);
    std::vector<float> zeroIn(4096 * 2);
    for (int i = 0; i < 4096; ++i) {
        zeroIn[2 * i] = 0.35f * static_cast<float>(std::sin(kTwoPi * 440.0 * i / kSr));
        zeroIn[2 * i + 1] = -0.25f * static_cast<float>(std::cos(kTwoPi * 1200.0 * i / kSr));
    }
    auto zeroOut = zeroIn;
    dsp.process(zeroOut.data(), 4096);
    double zeroMaxDiff = 0.0;
    for (size_t i = 0; i < zeroIn.size(); ++i) {
        zeroMaxDiff = std::max(zeroMaxDiff, std::fabs(double(zeroIn[i]) - double(zeroOut[i])));
    }
    assert(zeroMaxDiff < 1e-6);

    std::printf("[PASS] SaturnSpatialSuiteDsp (IACC=%.3f, ZBass harm/fund=%.2f, speaker 25Hz atten=%.2fx, allZeroDiff=%.2e)\n",
                iacc, eHarm / eFund, outSubRms / inSubRms, zeroMaxDiff);
}

void testCrystal() {
    saturn::SaturnCrystalDsp dsp;
    dsp.prepare(kSr, 512);
    dsp.setMode(saturn::CrystalMode::CrystalPlus, true);
    dsp.setAmount(85.0f);
    dsp.setExtension(100.0f);
    dsp.setBypass(false);
    dsp.reset();

    // 1. Lossy-simulated signal (sum of tones below 12 kHz, zero > 15 kHz) -> cliff detected & >14 kHz energy generated
    const int n = 24000;
    std::vector<float> lossy(n * 2);
    for (int i = 0; i < n; ++i) {
        const double t = i / kSr;
        const float s = static_cast<float>(
            0.15 * std::sin(kTwoPi * 7200.0 * t) +
            0.15 * std::sin(kTwoPi * 9100.0 * t) +
            0.15 * std::sin(kTwoPi * 10800.0 * t));
        lossy[2 * i] = lossy[2 * i + 1] = s;
    }
    const double hiIn = bandEnergy(lossy, 14000.0, 20000.0, 12000);
    dsp.process(lossy.data(), n);
    const float cliffLossy = dsp.detectedCliffFactor();
    const double hiOut = bandEnergy(lossy, 14000.0, 20000.0, 12000);
    assert(cliffLossy > 0.2f);
    assert(hiOut > hiIn + 1e-3);

    // 2. Full-bandwidth white noise -> cliff factor stays near zero
    dsp.reset();
    std::mt19937 rng(7);
    std::uniform_real_distribution<float> dist(-0.2f, 0.2f);
    std::vector<float> fullBw(n * 2);
    for (int i = 0; i < n; ++i) {
        const float v = dist(rng);
        fullBw[2 * i] = fullBw[2 * i + 1] = v;
    }
    dsp.process(fullBw.data(), n);
    const float cliffFull = dsp.detectedCliffFactor();
    assert(cliffFull < 0.2f);

    std::printf("[PASS] SaturnCrystalDsp (cliff lossy=%.2f vs fullBw=%.2f, regen14-20k=%.4f)\n",
                cliffLossy, cliffFull, hiOut);
}

void testReverbAndAgc() {
    // Reverb impulse decay & noise stability
    saturn::ReverbDsp rev;
    rev.prepare(kSr, 512);
    rev.setMode(saturn::ReverbMode::Hall);
    rev.setLevel(50.0f);
    rev.setDepth(50.0f);
    rev.setBypass(false);
    rev.reset();

    std::vector<float> imp(48000 * 2, 0.0f);
    imp[0] = imp[1] = 1.0f;
    rev.process(imp.data(), 48000);
    assert(peakStereo(imp) < 2.0);
    const double tailEarly = rmsStereo(imp, 2400);
    const double tailLate = rmsStereo(imp, 36000);
    assert(tailEarly > tailLate && tailLate > 1e-5);

    // Dry bit-exact at level 0
    rev.setLevel(0.0f);
    rev.reset();
    std::vector<float> dry(4096 * 2, 0.1234f);
    auto dryRef = dry;
    rev.process(dry.data(), 4096);
    for (size_t i = 0; i < dry.size(); ++i) assert(std::fabs(dry[i] - dryRef[i]) < 1e-6f);

    // AGC convergence toward -18 dBFS
    saturn::AgcDsp agc;
    agc.prepare(kSr, 512);
    agc.setDepth(100.0f);
    agc.setBypass(false);
    agc.reset();
    const int sec3 = static_cast<int>(kSr * 3.0);
    std::vector<float> quietSig(sec3 * 2);
    for (int i = 0; i < sec3; ++i) {
        const float s = 0.02f * static_cast<float>(std::sin(kTwoPi * 440.0 * i / kSr)); // ~ -37 dBFS RMS
        quietSig[2 * i] = quietSig[2 * i + 1] = s;
    }
    agc.process(quietSig.data(), sec3);
    assert(agc.currentGainDb() > 4.0f && agc.currentGainDb() <= 12.1f);

    // AGC leaves silence silent
    agc.reset();
    std::vector<float> silence(48000 * 2, 0.0f);
    agc.process(silence.data(), 48000);
    assert(peakStereo(silence) == 0.0);

    std::printf("[PASS] ReverbDsp + AgcDsp (rev early=%.4f late=%.5f, agcBoost=+%.2f dB)\n",
                tailEarly, tailLate, agc.currentGainDb());
}

void testFullSignatureChainCpuAndSafety() {
    saturn::ParamStore params;
    saturn::DspChain::applySignatureToParams(params, saturn::OutputClass::WiredInEar);
    params.set(saturn::ParamId::OutputGain, 1.0f);
    params.set(saturn::ParamId::CrystalMode, static_cast<float>(saturn::CrystalMode::CrystalPlus));
    params.set(saturn::ParamId::CrystalExtension, 80.0f);
    params.set(saturn::ParamId::ReverbEnabled, 1.0f);
    params.set(saturn::ParamId::AgcEnabled, 1.0f);

    saturn::DspChain chain;
    chain.prepare(kSr, 512);
    chain.applyParams(params);

    std::mt19937 rng(123);
    std::uniform_real_distribution<float> dist(-0.9f, 0.9f);
    const int totalFrames = 48000 * 2;
    std::vector<float> buf(totalFrames * 2);
    for (size_t i = 0; i < buf.size(); ++i) buf[i] = dist(rng);

    const auto t0 = std::chrono::steady_clock::now();
    for (int off = 0; off < totalFrames; off += 512) {
        const int n = std::min(512, totalFrames - off);
        chain.applyParams(params);
        chain.process(buf.data() + off * 2, n);
    }
    const auto t1 = std::chrono::steady_clock::now();
    const double procSec = std::chrono::duration<double>(t1 - t0).count();
    const double cpuPct = (procSec / 2.0) * 100.0;
    const double peak = peakStereo(buf);
    assert(peak <= 1.005);
    std::printf("[PASS] Full Signature Chain (peak=%.4f, CPU=%.2f%% realtime, ABcomp=%.2f dB)\n",
                peak, cpuPct, chain.loudnessMatcher().compensationGainDb());
}

}  // namespace

int main() {
    testTables();
    testSaturnPower();
    testSpatialSuite();
    testCrystal();
    testReverbAndAgc();
    testFullSignatureChainCpuAndSafety();
    std::printf("ALL SIGNATURE SOUND TESTS PASSED\n");
    return 0;
}
