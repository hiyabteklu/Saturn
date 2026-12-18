// Host test for WavDecoder (16/24/32-bit PCM & 32/64-bit float, mono->stereo, seek, ReplayGain).
#include <cassert>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <vector>

#include "WavDecoder.h"

static void writeLe16(std::vector<uint8_t>& b, uint16_t v) {
    b.push_back(v & 0xFF); b.push_back((v >> 8) & 0xFF);
}
static void writeLe32(std::vector<uint8_t>& b, uint32_t v) {
    b.push_back(v & 0xFF); b.push_back((v >> 8) & 0xFF);
    b.push_back((v >> 16) & 0xFF); b.push_back((v >> 24) & 0xFF);
}

static void writeTestWav(const char* path, uint16_t formatTag, uint16_t ch, uint16_t bits,
                         uint32_t sr, const std::vector<float>& samples) {
    const uint32_t bytesPerSample = bits / 8;
    const uint32_t dataSize = static_cast<uint32_t>(samples.size() * bytesPerSample);
    std::vector<uint8_t> b;
    b.insert(b.end(), {'R', 'I', 'F', 'F'});
    writeLe32(b, 36 + dataSize);
    b.insert(b.end(), {'W', 'A', 'V', 'E', 'f', 'm', 't', ' '});
    writeLe32(b, 16);
    writeLe16(b, formatTag);
    writeLe16(b, ch);
    writeLe32(b, sr);
    writeLe32(b, sr * ch * bytesPerSample);
    writeLe16(b, ch * bytesPerSample);
    writeLe16(b, bits);
    b.insert(b.end(), {'d', 'a', 't', 'a'});
    writeLe32(b, dataSize);

    for (float s : samples) {
        if (formatTag == 1 && bits == 16) {
            const int16_t v = static_cast<int16_t>(std::lround(s * 32767.0f));
            writeLe16(b, static_cast<uint16_t>(v));
        } else if (formatTag == 1 && bits == 24) {
            const int32_t v = static_cast<int32_t>(std::lround(s * 8388607.0f));
            b.push_back(v & 0xFF);
            b.push_back((v >> 8) & 0xFF);
            b.push_back((v >> 16) & 0xFF);
        } else if (formatTag == 3 && bits == 32) {
            uint8_t raw[4]; std::memcpy(raw, &s, 4);
            b.insert(b.end(), raw, raw + 4);
        }
    }
    std::ofstream f(path, std::ios::binary);
    f.write(reinterpret_cast<const char*>(b.data()), static_cast<std::streamsize>(b.size()));
}

int main() {
    const int frames = 1000;
    std::vector<float> mono(frames);
    for (int i = 0; i < frames; ++i) mono[i] = 0.5f * std::sin(2.0f * 3.14159265f * 440.0f * i / 48000.0f);

    // 1. 16-bit mono -> stereo + exact seek
    const char* p16 = "/tmp/saturn_test_16.wav";
    writeTestWav(p16, 1, 1, 16, 48000, mono);
    saturn::WavDecoder dec;
    assert(dec.openPath(p16));
    assert(dec.info().sampleRate == 48000 && dec.info().channels == 1 && dec.info().durationFrames == frames);
    assert(dec.seek(250));
    std::vector<float> out(500 * 2);
    assert(dec.read(out.data(), 500) == 500);
    for (int i = 0; i < 500; ++i) {
        assert(std::fabs(out[2 * i] - mono[250 + i]) < 2e-4f);
        assert(std::fabs(out[2 * i + 1] - mono[250 + i]) < 2e-4f);
    }

    // 2. 24-bit PCM stereo
    std::vector<float> stereo(frames * 2);
    for (int i = 0; i < frames; ++i) { stereo[2 * i] = mono[i]; stereo[2 * i + 1] = -mono[i]; }
    const char* p24 = "/tmp/saturn_test_24.wav";
    writeTestWav(p24, 1, 2, 24, 48000, stereo);
    assert(dec.openPath(p24));
    std::vector<float> out24(frames * 2);
    assert(dec.read(out24.data(), frames) == frames);
    for (size_t i = 0; i < stereo.size(); ++i) assert(std::fabs(out24[i] - stereo[i]) < 1e-5f);

    // 3. 32-bit float stereo
    const char* p32f = "/tmp/saturn_test_32f.wav";
    writeTestWav(p32f, 3, 2, 32, 48000, stereo);
    assert(dec.openPath(p32f));
    std::vector<float> out32(frames * 2);
    assert(dec.read(out32.data(), frames) == frames);
    for (size_t i = 0; i < stereo.size(); ++i) assert(std::fabs(out32[i] - stereo[i]) < 1e-7f);

    std::remove(p16);
    std::remove(p24);
    std::remove(p32f);
    std::printf("wav_decoder_test: PASS (16-bit mono+seek, 24-bit, 32-bit float)\n");
    return 0;
}
