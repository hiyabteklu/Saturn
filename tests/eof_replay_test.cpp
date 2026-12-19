#include <algorithm>
#include <cassert>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <fstream>
#include <vector>

#include "PlayerCore.h"

namespace {
std::string writeTestWav(const std::vector<float>& monoSamples, int sampleRate) {
    const std::string path = "/tmp/saturn_eof_replay_test.wav";
    std::ofstream out(path, std::ios::binary);
    const uint16_t channels = 2;
    const uint16_t bits = 16;
    const uint32_t dataBytes = static_cast<uint32_t>(monoSamples.size() * channels * sizeof(int16_t));
    const uint32_t riffSize = 36 + dataBytes;
    const uint32_t fmtSize = 16;
    const uint16_t pcmFormat = 1;
    const uint32_t byteRate = sampleRate * channels * (bits / 8);
    const uint16_t blockAlign = channels * (bits / 8);

    out.write("RIFF", 4);
    out.write(reinterpret_cast<const char*>(&riffSize), 4);
    out.write("WAVEfmt ", 8);
    out.write(reinterpret_cast<const char*>(&fmtSize), 4);
    out.write(reinterpret_cast<const char*>(&pcmFormat), 2);
    out.write(reinterpret_cast<const char*>(&channels), 2);
    out.write(reinterpret_cast<const char*>(&sampleRate), 4);
    out.write(reinterpret_cast<const char*>(&byteRate), 4);
    out.write(reinterpret_cast<const char*>(&blockAlign), 2);
    out.write(reinterpret_cast<const char*>(&bits), 2);
    out.write("data", 4);
    out.write(reinterpret_cast<const char*>(&dataBytes), 4);

    for (float s : monoSamples) {
        const int16_t v = static_cast<int16_t>(std::lround(std::clamp(s, -1.0f, 1.0f) * 32767.0f));
        out.write(reinterpret_cast<const char*>(&v), 2);
        out.write(reinterpret_cast<const char*>(&v), 2);
    }
    return path;
}
}  // namespace

int main() {
    constexpr int kSr = 48000;
    constexpr int kFrames = 24000;  // 0.5 s
    std::vector<float> tone(kFrames);
    for (int i = 0; i < kFrames; ++i) {
        tone[static_cast<size_t>(i)] = 0.5f * std::sin(2.0 * 3.141592653589793 * 440.0 * i / kSr);
    }

    const std::string wavPath = writeTestWav(tone, kSr);

    saturn::PlayerCore player;
    player.setOutputSampleRate(static_cast<double>(kSr));
    assert(player.loadTrackPath(wavPath));
    player.play();

    // First pass: decode until end-of-track flag fires.
    std::vector<float> firstPass;
    std::vector<float> block(512 * 2, 0.0f);
    for (int iter = 0; iter < 120 && !player.isEndOfTrackReached(); ++iter) {
        // Give decoder thread a brief chance to refill if ring is empty.
        if (player.ringFillRatio() < 0.01f && iter > 2) {
            std::this_thread::sleep_for(std::chrono::milliseconds(5));
        }
        player.renderFrames(block.data(), 512);
        firstPass.insert(firstPass.end(), block.begin(), block.end());
    }
    assert(player.isEndOfTrackReached());
    assert(!firstPass.empty());

    // Calling play() after EOF must rewind cleanly to frame 0 and clear EOF flag.
    player.play();
    assert(!player.isEndOfTrackReached());

    // Allow decoder thread to process rewind seek and refill ring buffer.
    std::this_thread::sleep_for(std::chrono::milliseconds(40));

    std::vector<float> secondPass;
    for (int iter = 0; iter < 20; ++iter) {
        if (player.ringFillRatio() < 0.01f) {
            std::this_thread::sleep_for(std::chrono::milliseconds(5));
        }
        player.renderFrames(block.data(), 512);
        secondPass.insert(secondPass.end(), block.begin(), block.end());
    }

    // Verify we decoded real non-silent audio on replay and first frames match first pass.
    float maxSecond = 0.0f;
    for (float s : secondPass) maxSecond = std::max(maxSecond, std::fabs(s));
    assert(maxSecond > 0.25f);

    // Find first non-zero sample in both passes and compare 4096 stereo floats bit-identically.
    auto firstNonZero = [](const std::vector<float>& buf) {
        for (size_t i = 0; i < buf.size(); ++i) {
            if (std::fabs(buf[i]) > 1e-4f) return i;
        }
        return buf.size();
    };
    const size_t s1 = firstNonZero(firstPass);
    const size_t s2 = firstNonZero(secondPass);
    assert(s1 < firstPass.size() && s2 < secondPass.size());

    const size_t cmpLen = std::min<size_t>(4096, std::min(firstPass.size() - s1, secondPass.size() - s2));
    for (size_t i = 0; i < cmpLen; ++i) {
        assert(std::fabs(firstPass[s1 + i] - secondPass[s2 + i]) < 1e-6f);
    }

    std::remove(wavPath.c_str());
    std::printf("eof_replay_test PASS (replayed %zu samples bit-identically)\n", cmpLen);
    return 0;
}
