#pragma once
// Self-contained iterative radix-2 Cooley-Tukey FFT (float & double).
// Zero allocations after prepare(). Safe on the real-time audio thread.

#include <complex>
#include <cstddef>
#include <vector>

namespace saturn {

class Fft {
public:
    Fft() = default;

    // size must be a power of two >= 2.
    void prepare(int size);
    int size() const { return mSize; }

    // In-place complex FFT: forward (inverse=false) or inverse (scaled by 1/N).
    void process(float* real, float* imag, bool inverse) const;

    // Real-to-complex forward FFT.
    // input: N real floats. outRe/outIm: N/2 + 1 bins (DC..Nyquist).
    void forwardReal(const float* input, float* outRe, float* outIm) const;

    // Complex-to-real inverse FFT (scaled by 1/N).
    // inRe/inIm: N/2 + 1 bins (DC..Nyquist). output: N real floats.
    void inverseReal(const float* inRe, const float* inIm, float* output) const;

    // Convenience power-of-two helper.
    static int nextPow2(int v);

private:
    int mSize = 0;
    int mLog2N = 0;
    std::vector<int> mBitRev;
    std::vector<float> mCosTable;
    std::vector<float> mSinTable;
    mutable std::vector<float> mWorkRe;
    mutable std::vector<float> mWorkIm;
};

// Double-precision complex FFT for high-accuracy offline / host / IR design tasks.
class FftD {
public:
    FftD() = default;
    void prepare(int size);
    int size() const { return mSize; }
    void process(double* real, double* imag, bool inverse) const;
    void forwardReal(const double* input, double* outRe, double* outIm) const;
    void inverseReal(const double* inRe, const double* inIm, double* output) const;

private:
    int mSize = 0;
    int mLog2N = 0;
    std::vector<int> mBitRev;
    std::vector<double> mCosTable;
    std::vector<double> mSinTable;
    mutable std::vector<double> mWorkRe;
    mutable std::vector<double> mWorkIm;
};

}  // namespace saturn
