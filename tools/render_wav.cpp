// Offline WAV processor for Saturn DSP verification & listening comparisons.
// Build: g++ -std=c++17 -O2 -Iapp/src/main/cpp/engine -Iapp/src/main/cpp/decode -Iapp/src/main/cpp/dsp
//        tools/render_wav.cpp <dsp/decode/engine cpp files> -o render_wav
// Usage: render_wav <in.wav> <out.wav> [--output-class N] [--preset file.json] [--signature] [--ab-match]

#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <fstream>
#include <iostream>
#include <sstream>
#include <string>
#include <vector>

#include "DspChain.h"
#include "LoudnessMatcher.h"
#include "ParamStore.h"
#include "SignatureTables.h"
#include "WavDecoder.h"

namespace {

bool writeWavFloat32(const std::string& path, int sampleRate, const std::vector<float>& stereo) {
    FILE* f = std::fopen(path.c_str(), "wb");
    if (!f) return false;
    const uint32_t channels = 2;
    const uint32_t bitsPerSample = 32;
    const uint32_t byteRate = static_cast<uint32_t>(sampleRate) * channels * (bitsPerSample / 8);
    const uint16_t blockAlign = static_cast<uint16_t>(channels * (bitsPerSample / 8));
    const uint32_t dataSize = static_cast<uint32_t>(stereo.size() * sizeof(float));
    const uint32_t riffSize = 36 + dataSize;
    const uint32_t fmtSize = 16;
    const uint16_t audioFmt = 3;  // IEEE float

    std::fwrite("RIFF", 1, 4, f);
    std::fwrite(&riffSize, 4, 1, f);
    std::fwrite("WAVE", 1, 4, f);
    std::fwrite("fmt ", 1, 4, f);
    std::fwrite(&fmtSize, 4, 1, f);
    std::fwrite(&audioFmt, 2, 1, f);
    const uint16_t ch16 = static_cast<uint16_t>(channels);
    std::fwrite(&ch16, 2, 1, f);
    const uint32_t sr32 = static_cast<uint32_t>(sampleRate);
    std::fwrite(&sr32, 4, 1, f);
    std::fwrite(&byteRate, 4, 1, f);
    std::fwrite(&blockAlign, 2, 1, f);
    const uint16_t bps16 = static_cast<uint16_t>(bitsPerSample);
    std::fwrite(&bps16, 2, 1, f);
    std::fwrite("data", 1, 4, f);
    std::fwrite(&dataSize, 4, 1, f);
    if (!stereo.empty()) {
        std::fwrite(stereo.data(), sizeof(float), stereo.size(), f);
    }
    std::fclose(f);
    return true;
}

struct Stats {
    double rmsDb = -120.0;
    double peakDb = -120.0;
    double crestDb = 0.0;
    double lufs = -70.0;
};

Stats measureStats(const std::vector<float>& stereo, double sampleRate) {
    Stats s;
    const size_t frames = stereo.size() / 2;
    if (frames == 0) return s;

    saturn::LoudnessMatcher lm;
    lm.prepare(sampleRate);

    double sumSq = 0.0;
    double peak = 0.0;
    for (size_t i = 0; i < frames; ++i) {
        const float l = stereo[2 * i];
        const float r = stereo[2 * i + 1];
        sumSq += 0.5 * (static_cast<double>(l) * l + static_cast<double>(r) * r);
        peak = std::max(peak, static_cast<double>(std::max(std::fabs(l), std::fabs(r))));
        lm.feedPre(l, r);
        lm.feedPost(l, r);
    }
    lm.updateEstimate();

    const double rms = std::sqrt(sumSq / static_cast<double>(frames));
    s.rmsDb = rms > 1e-12 ? 20.0 * std::log10(rms) : -120.0;
    s.peakDb = peak > 1e-12 ? 20.0 * std::log10(peak) : -120.0;
    s.crestDb = s.peakDb - s.rmsDb;
    s.lufs = lm.preLufs();
    return s;
}

}  // namespace

int main(int argc, char** argv) {
    if (argc < 3) {
        std::cerr << "Usage: render_wav <in.wav> <out.wav> [--output-class N] [--preset file.json] [--signature] [--ab-match]\n";
        return 1;
    }

    const std::string inPath = argv[1];
    const std::string outPath = argv[2];
    int outputClass = 1;  // WiredInEar
    std::string presetPath;
    bool useSignature = false;
    bool abMatch = false;

    for (int i = 3; i < argc; ++i) {
        const std::string arg = argv[i];
        if (arg == "--output-class" && i + 1 < argc) {
            outputClass = std::clamp(std::atoi(argv[++i]), 0, static_cast<int>(saturn::OutputClass::Count) - 1);
        } else if (arg == "--preset" && i + 1 < argc) {
            presetPath = argv[++i];
        } else if (arg == "--signature") {
            useSignature = true;
        } else if (arg == "--ab-match") {
            abMatch = true;
        }
    }

    saturn::WavDecoder dec;
    if (!dec.openPath(inPath)) {
        std::cerr << "Failed to open input WAV: " << inPath << "\n";
        return 1;
    }

    const auto info = dec.info();
    const double sr = info.sampleRate > 0 ? static_cast<double>(info.sampleRate) : 48000.0;

    std::vector<float> input;
    std::vector<float> chunk(512 * 2);
    while (true) {
        const int n = dec.read(chunk.data(), 512);
        if (n <= 0) break;
        input.insert(input.end(), chunk.begin(), chunk.begin() + static_cast<size_t>(n) * 2);
    }
    dec.close();

    const size_t totalFrames = input.size() / 2;
    if (totalFrames == 0) {
        std::cerr << "Input WAV has no frames.\n";
        return 1;
    }

    saturn::ParamStore params;
    params.set(saturn::ParamId::OutputGain, 1.0f);  // unity gain for offline comparison
    params.set(saturn::ParamId::OutputClass, static_cast<float>(outputClass));
    params.set(saturn::ParamId::AbLoudnessMatch, abMatch ? 1.0f : 0.0f);

    if (useSignature) {
        saturn::DspChain::applySignatureToParams(params, static_cast<saturn::OutputClass>(outputClass));
        params.set(saturn::ParamId::OutputGain, 1.0f);
        params.set(saturn::ParamId::AbLoudnessMatch, abMatch ? 1.0f : 0.0f);
    }

    if (!presetPath.empty()) {
        std::ifstream ifs(presetPath);
        if (!ifs) {
            std::cerr << "Failed to open preset JSON: " << presetPath << "\n";
            return 1;
        }
        std::ostringstream oss;
        oss << ifs.rdbuf();
        if (!params.importJson(oss.str())) {
            std::cerr << "Warning: failed to parse preset JSON.\n";
        }
    }

    saturn::DspChain chain;
    chain.prepare(sr, 512);
    chain.applyParams(params);

    std::vector<float> output = input;
    const auto t0 = std::chrono::steady_clock::now();
    size_t offset = 0;
    while (offset < totalFrames) {
        const int n = static_cast<int>(std::min<size_t>(512, totalFrames - offset));
        chain.applyParams(params);
        chain.process(output.data() + offset * 2, n);
        offset += static_cast<size_t>(n);
    }
    const auto t1 = std::chrono::steady_clock::now();

    if (!writeWavFloat32(outPath, static_cast<int>(sr), output)) {
        std::cerr << "Failed to write output WAV: " << outPath << "\n";
        return 1;
    }

    const Stats inStats = measureStats(input, sr);
    const Stats outStats = measureStats(output, sr);
    const double procSec = std::chrono::duration<double>(t1 - t0).count();
    const double audioSec = static_cast<double>(totalFrames) / sr;
    const double cpuPct = audioSec > 0.0 ? (procSec / audioSec) * 100.0 : 0.0;

    std::printf("Rendered %.2f s @ %.0f Hz (%s)\n",
                audioSec, sr, saturn::getOutputClassProfile(static_cast<saturn::OutputClass>(outputClass)).name);
    std::printf("Input:  RMS %.2f dB | Peak %.2f dB | Crest %.2f dB | K-LUFS %.2f\n",
                inStats.rmsDb, inStats.peakDb, inStats.crestDb, inStats.lufs);
    std::printf("Output: RMS %.2f dB | Peak %.2f dB | Crest %.2f dB | K-LUFS %.2f\n",
                outStats.rmsDb, outStats.peakDb, outStats.crestDb, outStats.lufs);
    std::printf("Delta:  LUFS %+.2f dB | CPU %.2f%% realtime (%.3f s)\n",
                outStats.lufs - inStats.lufs, cpuPct, procSec);
    return 0;
}
