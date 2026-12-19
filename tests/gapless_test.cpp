// Host test for Batch E correctness checks:
// - Gapless concatenated WAV decode matches single continuous decode
// - Exact seek accuracy on WAV
// - Equal-power crossfade energy conservation
// - Preset JSON versioning & unknown-key resilience
#include <cassert>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <vector>

#include "ParamStore.h"
#include "Transport.h"
#include "WavDecoder.h"

static void writeLe16(std::vector<uint8_t>& b, uint16_t v) {
    b.push_back(v & 0xFF); b.push_back((v >> 8) & 0xFF);
}
static void writeLe32(std::vector<uint8_t>& b, uint32_t v) {
    b.push_back(v & 0xFF); b.push_back((v >> 8) & 0xFF);
    b.push_back((v >> 16) & 0xFF); b.push_back((v >> 24) & 0xFF);
}
static void writeWavFloatStereo(const char* path, const std::vector<float>& interleaved) {
    const uint32_t dataSize = static_cast<uint32_t>(interleaved.size() * sizeof(float));
    std::vector<uint8_t> b;
    b.insert(b.end(), {'R', 'I', 'F', 'F'});
    writeLe32(b, 36 + dataSize);
    b.insert(b.end(), {'W', 'A', 'V', 'E', 'f', 'm', 't', ' '});
    writeLe32(b, 16);
    writeLe16(b, 3);  // IEEE float
    writeLe16(b, 2);
    writeLe32(b, 48000);
    writeLe32(b, 48000 * 8);
    writeLe16(b, 8);
    writeLe16(b, 32);
    b.insert(b.end(), {'d', 'a', 't', 'a'});
    writeLe32(b, dataSize);
    const auto* raw = reinterpret_cast<const uint8_t*>(interleaved.data());
    b.insert(b.end(), raw, raw + dataSize);
    std::ofstream f(path, std::ios::binary);
    f.write(reinterpret_cast<const char*>(b.data()), static_cast<std::streamsize>(b.size()));
}

int main() {
    const int half = 2000;
    const int total = half * 2;
    std::vector<float> full(total * 2);
    for (int i = 0; i < total; ++i) {
        const float s = 0.4f * static_cast<float>(std::sin(2.0 * 3.14159265358979 * 330.0 * i / 48000.0));
        full[2 * i] = s;
        full[2 * i + 1] = -s;
    }

    const char* pFull = "/tmp/saturn_gap_full.wav";
    const char* pA = "/tmp/saturn_gap_a.wav";
    const char* pB = "/tmp/saturn_gap_b.wav";
    writeWavFloatStereo(pFull, full);
    writeWavFloatStereo(pA, std::vector<float>(full.begin(), full.begin() + half * 2));
    writeWavFloatStereo(pB, std::vector<float>(full.begin() + half * 2, full.end()));

    saturn::WavDecoder dFull, dA, dB;
    assert(dFull.openPath(pFull));
    assert(dA.openPath(pA));
    assert(dB.openPath(pB));

    std::vector<float> ref(total * 2), cat(total * 2);
    assert(dFull.read(ref.data(), total) == total);
    assert(dA.read(cat.data(), half) == half);
    assert(dB.read(cat.data() + half * 2, half) == half);

    float maxGapErr = 0.0f;
    for (size_t i = 0; i < ref.size(); ++i) {
        maxGapErr = std::max(maxGapErr, std::fabs(ref[i] - cat[i]));
    }
    assert(maxGapErr == 0.0f);

    // Seek accuracy
    assert(dFull.seek(1234));
    std::vector<float> sk(100 * 2);
    assert(dFull.read(sk.data(), 100) == 100);
    for (int i = 0; i < 100 * 2; ++i) {
        assert(sk[i] == ref[1234 * 2 + i]);
    }

    // Crossfade energy conservation
    for (int i = 0; i <= 100; ++i) {
        float gOut = 0.0f, gIn = 0.0f;
        saturn::Transport::equalPowerGains(i / 100.0f, gOut, gIn);
        const float energy = gOut * gOut + gIn * gIn;
        assert(std::fabs(energy - 1.0f) < 1e-5f);
    }

    // Preset JSON versioning + unknown keys ignored safely
    saturn::ParamStore ps;
    const std::string custom =
        R"({"version":1,"params":{"unknown_future_key":99,"clarity_process":0.82,"limiter_ceiling_db":-1.5}})";
    assert(ps.importJson(custom));
    assert(std::fabs(ps.get(saturn::ParamId::ClarityProcess) - 0.82f) < 1e-4f);
    assert(std::fabs(ps.get(saturn::ParamId::LimiterCeilingDb) - (-1.5f)) < 1e-4f);
    assert(ps.exportJson().find("\"version\":1") != std::string::npos);

    std::remove(pFull);
    std::remove(pA);
    std::remove(pB);
    std::printf("gapless_test: PASS (gapErr=%.2e, seekExact=OK, xfadeEnergy=1.000, jsonV1=OK)\n",
                maxGapErr);
    return 0;
}
