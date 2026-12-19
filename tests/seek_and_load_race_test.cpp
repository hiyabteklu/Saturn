#include <algorithm>
#include <cassert>
#include <chrono>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <fstream>
#include <string>
#include <thread>
#include <vector>

#include "PlayerCore.h"

namespace {
constexpr double kPi = 3.14159265358979323846;

std::string writeToneWav(const std::string& path, double freqHz, int sampleRate, int frames) {
    std::ofstream out(path, std::ios::binary);
    const uint16_t channels = 2;
    const uint16_t bits = 16;
    const uint32_t dataBytes = static_cast<uint32_t>(frames * channels * sizeof(int16_t));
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

    for (int i = 0; i < frames; ++i) {
        const float s = static_cast<float>(0.5 * std::sin(2.0 * kPi * freqHz * i / sampleRate));
        const int16_t v = static_cast<int16_t>(std::lround(std::clamp(s, -1.0f, 1.0f) * 32767.0f));
        out.write(reinterpret_cast<const char*>(&v), 2);
        out.write(reinterpret_cast<const char*>(&v), 2);
    }
    return path;
}

double estimateFreqHz(const std::vector<float>& stereo, int sampleRate) {
    // Find first active segment after pre-roll silence.
    size_t start = stereo.size();
    for (size_t i = 0; i + 1 < stereo.size(); i += 2) {
        if (std::fabs(stereo[i]) > 0.05f) {
            start = i;
            break;
        }
    }
    if (start >= stereo.size()) return 0.0;

    int crossings = 0;
    const size_t maxSamples = std::min<size_t>(stereo.size(), start + 8192 * 2);
    size_t usedFrames = 0;
    for (size_t i = start + 2; i + 1 < maxSamples; i += 2) {
        const float prev = stereo[i - 2];
        const float cur = stereo[i];
        if (prev <= 0.0f && cur > 0.0f) ++crossings;
        ++usedFrames;
    }
    if (usedFrames == 0) return 0.0;
    return static_cast<double>(crossings) * static_cast<double>(sampleRate) / static_cast<double>(usedFrames);
}
}  // namespace

int main() {
    constexpr int kSr = 48000;
    constexpr int kFrames = 96000;  // 2.0 s per track

    const std::string wavA = writeToneWav("/tmp/saturn_race_a_440.wav", 440.0, kSr, kFrames);
    const std::string wavB = writeToneWav("/tmp/saturn_race_b_880.wav", 880.0, kSr, kFrames);
    const std::string wavX = writeToneWav("/tmp/saturn_race_x_220.wav", 220.0, kSr, kFrames);

    saturn::PlayerCore player;
    player.setOutputSampleRate(static_cast<double>(kSr));
    assert(player.loadTrackPath(wavA));
    assert(player.preloadNextPath(wavB));
    player.play();

    // Let decoder fill both rings A and B completely.
    std::this_thread::sleep_for(std::chrono::milliseconds(50));

    // Test 1: Seek to 50% (half) while B (880 Hz) is preloaded.
    player.seekSeconds(1.0);
    std::vector<float> buf;
    std::vector<float> block(512 * 2, 0.0f);
    for (int i = 0; i < 40; ++i) {
        if (i == 4) std::this_thread::sleep_for(std::chrono::milliseconds(40));
        player.renderFrames(block.data(), 512);
        buf.insert(buf.end(), block.begin(), block.end());
    }
    assert(player.transport().trackTransitionCount() == 0);
    assert(!player.isEndOfTrackReached());
    const double fHalf = estimateFreqHz(buf, kSr);
    assert(std::fabs(fHalf - 440.0) < 25.0);

    // Test 2: Seek to 85% (near end) while B (880 Hz) is preloaded.
    buf.clear();
    player.seekSeconds(1.7);
    for (int i = 0; i < 20; ++i) {
        if (i == 4) std::this_thread::sleep_for(std::chrono::milliseconds(40));
        player.renderFrames(block.data(), 512);
        buf.insert(buf.end(), block.begin(), block.end());
    }
    assert(player.transport().trackTransitionCount() == 0);
    assert(!player.isEndOfTrackReached());
    const double fNearEnd = estimateFreqHz(buf, kSr);
    assert(std::fabs(fNearEnd - 440.0) < 25.0);

    // Test 3: Search & click Track X (220 Hz) while B (880 Hz) is still preloaded.
    buf.clear();
    assert(player.loadTrackPath(wavX));
    player.play();
    for (int i = 0; i < 40; ++i) {
        if (i == 4) std::this_thread::sleep_for(std::chrono::milliseconds(40));
        player.renderFrames(block.data(), 512);
        buf.insert(buf.end(), block.begin(), block.end());
    }
    assert(player.transport().trackTransitionCount() == 0);
    assert(!player.isEndOfTrackReached());
    const double fSwitch = estimateFreqHz(buf, kSr);
    assert(std::fabs(fSwitch - 220.0) < 20.0);

    std::remove(wavA.c_str());
    std::remove(wavB.c_str());
    std::remove(wavX.c_str());
    std::printf("seek_and_load_race_test PASS (half=%.1fHz, nearEnd=%.1fHz, switch=%.1fHz, transitions=0)\n",
                fHalf, fNearEnd, fSwitch);
    return 0;
}
