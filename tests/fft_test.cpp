// Host test for Fft (float + double round-trip accuracy and sine bin peak).
#include <cassert>
#include <cmath>
#include <cstdio>
#include <vector>

#include "Fft.h"

int main() {
    const int N = 1024;
    saturn::Fft fft;
    fft.prepare(N);

    std::vector<float> x(N), y(N), re(N / 2 + 1), im(N / 2 + 1);
    const int bin = 37;
    for (int i = 0; i < N; ++i) {
        x[i] = std::sin(2.0f * 3.14159265f * bin * i / N);
    }
    fft.forwardReal(x.data(), re.data(), im.data());
    int peakBin = 0;
    float peakMag = 0.0f;
    for (int k = 0; k <= N / 2; ++k) {
        const float m = std::sqrt(re[k] * re[k] + im[k] * im[k]);
        if (m > peakMag) { peakMag = m; peakBin = k; }
    }
    assert(peakBin == bin);
    assert(std::fabs(peakMag - N * 0.5f) < 0.01f);

    fft.inverseReal(re.data(), im.data(), y.data());
    float maxErr = 0.0f;
    for (int i = 0; i < N; ++i) maxErr = std::max(maxErr, std::fabs(x[i] - y[i]));
    assert(maxErr < 1e-5f);

    // Double FFT round-trip
    saturn::FftD fftd;
    fftd.prepare(N);
    std::vector<double> xd(N), yd(N), red(N / 2 + 1), imd(N / 2 + 1);
    for (int i = 0; i < N; ++i) xd[i] = std::cos(2.0 * 3.14159265358979323 * 19 * i / N);
    fftd.forwardReal(xd.data(), red.data(), imd.data());
    fftd.inverseReal(red.data(), imd.data(), yd.data());
    double maxErrD = 0.0;
    for (int i = 0; i < N; ++i) maxErrD = std::max(maxErrD, std::fabs(xd[i] - yd[i]));
    assert(maxErrD < 1e-12);

    std::printf("fft_test: PASS (peakBin=%d, errF=%.2e, errD=%.2e)\n", peakBin, maxErr, maxErrD);
    return 0;
}
