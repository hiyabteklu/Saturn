#pragma once
// TPDF (Triangular Probability Density Function) dither helper.
// Used only when outputting to integer PCM streams (never needed for float32).

#include <algorithm>
#include <cstdint>

namespace saturn {

class TpdfDither {
public:
    explicit TpdfDither(uint32_t seed = 0x9E3779B9u) : mState(seed ? seed : 1u) {}

    void reset(uint32_t seed = 0x9E3779B9u) { mState = seed ? seed : 1u; }

    // Returns uniform noise in [-0.5, +0.5].
    inline float nextUniform() {
        uint32_t x = mState;
        x ^= x << 13;
        x ^= x >> 17;
        x ^= x << 5;
        mState = x;
        return static_cast<float>(x) * (1.0f / 4294967296.0f) - 0.5f;
    }

    // Returns TPDF noise in [-1.0, +1.0] (1 LSB peak-to-peak when scaled).
    inline float nextTpdf() {
        return nextUniform() - nextUniform();
    }

    // Convert float32 stereo in [-1, 1] to int16 with 1 LSB TPDF dither.
    void floatToInt16(const float* src, int16_t* dst, int sampleCount) {
        constexpr float kScale = 32767.0f;
        for (int i = 0; i < sampleCount; ++i) {
            const float d = src[i] * kScale + nextTpdf();
            const float c = std::clamp(d, -32768.0f, 32767.0f);
            dst[i] = static_cast<int16_t>(c >= 0.0f ? c + 0.5f : c - 0.5f);
        }
    }

    // Convert float32 stereo in [-1, 1] to packed 24-bit signed int (in int32 container).
    void floatToInt24(const float* src, int32_t* dst, int sampleCount) {
        constexpr float kScale = 8388607.0f;
        for (int i = 0; i < sampleCount; ++i) {
            const float d = src[i] * kScale + nextTpdf();
            const float c = std::clamp(d, -8388608.0f, 8388607.0f);
            dst[i] = static_cast<int32_t>(c >= 0.0f ? c + 0.5f : c - 0.5f);
        }
    }

private:
    uint32_t mState;
};

}  // namespace saturn
