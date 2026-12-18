#include "Fft.h"

#include <algorithm>
#include <cmath>

namespace saturn {

namespace {
constexpr double kTwoPi = 6.283185307179586476925286766559;

template <typename T>
void buildTables(int size, int& log2N, std::vector<int>& bitRev,
                 std::vector<T>& cosTable, std::vector<T>& sinTable) {
    log2N = 0;
    for (int s = size; s > 1; s >>= 1) ++log2N;

    bitRev.resize(static_cast<size_t>(size));
    for (int i = 0; i < size; ++i) {
        int r = 0;
        int x = i;
        for (int b = 0; b < log2N; ++b) {
            r = (r << 1) | (x & 1);
            x >>= 1;
        }
        bitRev[static_cast<size_t>(i)] = r;
    }

    const int half = size / 2;
    cosTable.resize(static_cast<size_t>(half));
    sinTable.resize(static_cast<size_t>(half));
    for (int k = 0; k < half; ++k) {
        const double angle = -kTwoPi * static_cast<double>(k) / static_cast<double>(size);
        cosTable[static_cast<size_t>(k)] = static_cast<T>(std::cos(angle));
        sinTable[static_cast<size_t>(k)] = static_cast<T>(std::sin(angle));
    }
}

template <typename T>
void radix2Process(int size, const int* bitRev, const T* cosTable, const T* sinTable,
                   T* real, T* imag, bool inverse) {
    if (size < 2) return;

    // Bit-reversal permutation
    for (int i = 0; i < size; ++i) {
        const int j = bitRev[i];
        if (i < j) {
            std::swap(real[i], real[j]);
            std::swap(imag[i], imag[j]);
        }
    }

    const T sign = inverse ? static_cast<T>(-1) : static_cast<T>(1);
    for (int len = 2; len <= size; len <<= 1) {
        const int half = len >> 1;
        const int stride = size / len;
        for (int i = 0; i < size; i += len) {
            for (int k = 0; k < half; ++k) {
                const int tw = k * stride;
                const T wr = cosTable[tw];
                const T wi = sign * sinTable[tw];
                const int even = i + k;
                const int odd = even + half;
                const T orv = real[odd];
                const T oiv = imag[odd];
                const T tr = wr * orv - wi * oiv;
                const T ti = wr * oiv + wi * orv;
                real[odd] = real[even] - tr;
                imag[odd] = imag[even] - ti;
                real[even] += tr;
                imag[even] += ti;
            }
        }
    }

    if (inverse) {
        const T invN = static_cast<T>(1.0) / static_cast<T>(size);
        for (int i = 0; i < size; ++i) {
            real[i] *= invN;
            imag[i] *= invN;
        }
    }
}

}  // namespace

int Fft::nextPow2(int v) {
    int p = 2;
    while (p < v) p <<= 1;
    return p;
}

void Fft::prepare(int size) {
    mSize = nextPow2(size);
    buildTables(mSize, mLog2N, mBitRev, mCosTable, mSinTable);
    mWorkRe.assign(static_cast<size_t>(mSize), 0.0f);
    mWorkIm.assign(static_cast<size_t>(mSize), 0.0f);
}

void Fft::process(float* real, float* imag, bool inverse) const {
    radix2Process(mSize, mBitRev.data(), mCosTable.data(), mSinTable.data(), real, imag, inverse);
}

void Fft::forwardReal(const float* input, float* outRe, float* outIm) const {
    if (mSize < 2) return;
    for (int i = 0; i < mSize; ++i) {
        mWorkRe[static_cast<size_t>(i)] = input[i];
        mWorkIm[static_cast<size_t>(i)] = 0.0f;
    }
    process(mWorkRe.data(), mWorkIm.data(), false);
    const int bins = mSize / 2 + 1;
    for (int k = 0; k < bins; ++k) {
        outRe[k] = mWorkRe[static_cast<size_t>(k)];
        outIm[k] = mWorkIm[static_cast<size_t>(k)];
    }
}

void Fft::inverseReal(const float* inRe, const float* inIm, float* output) const {
    if (mSize < 2) return;
    const int half = mSize / 2;
    mWorkRe[0] = inRe[0];
    mWorkIm[0] = 0.0f;
    mWorkRe[static_cast<size_t>(half)] = inRe[half];
    mWorkIm[static_cast<size_t>(half)] = 0.0f;
    for (int k = 1; k < half; ++k) {
        mWorkRe[static_cast<size_t>(k)] = inRe[k];
        mWorkIm[static_cast<size_t>(k)] = inIm[k];
        mWorkRe[static_cast<size_t>(mSize - k)] = inRe[k];
        mWorkIm[static_cast<size_t>(mSize - k)] = -inIm[k];
    }
    process(mWorkRe.data(), mWorkIm.data(), true);
    for (int i = 0; i < mSize; ++i) {
        output[i] = mWorkRe[static_cast<size_t>(i)];
    }
}

void FftD::prepare(int size) {
    mSize = Fft::nextPow2(size);
    buildTables(mSize, mLog2N, mBitRev, mCosTable, mSinTable);
    mWorkRe.assign(static_cast<size_t>(mSize), 0.0);
    mWorkIm.assign(static_cast<size_t>(mSize), 0.0);
}

void FftD::process(double* real, double* imag, bool inverse) const {
    radix2Process(mSize, mBitRev.data(), mCosTable.data(), mSinTable.data(), real, imag, inverse);
}

void FftD::forwardReal(const double* input, double* outRe, double* outIm) const {
    if (mSize < 2) return;
    for (int i = 0; i < mSize; ++i) {
        mWorkRe[static_cast<size_t>(i)] = input[i];
        mWorkIm[static_cast<size_t>(i)] = 0.0;
    }
    process(mWorkRe.data(), mWorkIm.data(), false);
    const int bins = mSize / 2 + 1;
    for (int k = 0; k < bins; ++k) {
        outRe[k] = mWorkRe[static_cast<size_t>(k)];
        outIm[k] = mWorkIm[static_cast<size_t>(k)];
    }
}

void FftD::inverseReal(const double* inRe, const double* inIm, double* output) const {
    if (mSize < 2) return;
    const int half = mSize / 2;
    mWorkRe[0] = inRe[0];
    mWorkIm[0] = 0.0;
    mWorkRe[static_cast<size_t>(half)] = inRe[half];
    mWorkIm[static_cast<size_t>(half)] = 0.0;
    for (int k = 1; k < half; ++k) {
        mWorkRe[static_cast<size_t>(k)] = inRe[k];
        mWorkIm[static_cast<size_t>(k)] = inIm[k];
        mWorkRe[static_cast<size_t>(mSize - k)] = inRe[k];
        mWorkIm[static_cast<size_t>(mSize - k)] = -inIm[k];
    }
    process(mWorkRe.data(), mWorkIm.data(), true);
    for (int i = 0; i < mSize; ++i) {
        output[i] = mWorkRe[static_cast<size_t>(i)];
    }
}

}  // namespace saturn
