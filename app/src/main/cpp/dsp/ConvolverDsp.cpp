#include "ConvolverDsp.h"

#include <algorithm>
#include <cmath>
#include <cstring>

#include "../decode/Resampler.h"
#include "../decode/WavDecoder.h"

namespace saturn {

ConvolverDsp::ConvolverDsp() {
    mFft.prepare(kFftSize);
}

ConvolverDsp::~ConvolverDsp() {
    delete mActiveIr;
    mActiveIr = nullptr;
    delete mPendingIr.exchange(nullptr, std::memory_order_acq_rel);
    delete mRetiredIr.exchange(nullptr, std::memory_order_acq_rel);
}

void ConvolverDsp::prepare(double sampleRate, int maxFrames) {
    mSampleRate = sampleRate > 1.0 ? sampleRate : 48000.0;
    mMaxFrames = maxFrames > 0 ? maxFrames : 512;
    mFft.prepare(kFftSize);

    mTimeBuf.assign(kFftSize, 0.0f);
    mInAccumL.assign(kBlockSize, 0.0f);
    mInAccumR.assign(kBlockSize, 0.0f);
    mOutQueueL.assign(kBlockSize, 0.0f);
    mOutQueueR.assign(kBlockSize, 0.0f);
    mOverlapL.assign(kBlockSize, 0.0f);
    mOverlapR.assign(kBlockSize, 0.0f);
    mSpecReL.assign(kBins, 0.0f); mSpecImL.assign(kBins, 0.0f);
    mSpecReR.assign(kBins, 0.0f); mSpecImR.assign(kBins, 0.0f);
    mAccReL.assign(kBins, 0.0f);  mAccImL.assign(kBins, 0.0f);
    mAccReR.assign(kBins, 0.0f);  mAccImR.assign(kBins, 0.0f);

    mPreDelayCap = std::max(512, static_cast<int>(std::ceil(0.220 * mSampleRate)) + 8);
    mPreDelayL.assign(static_cast<size_t>(mPreDelayCap), 0.0f);
    mPreDelayR.assign(static_cast<size_t>(mPreDelayCap), 0.0f);

    mWetSmooth.prepare(mSampleRate, 20.0);
    mPreDelaySamplesSmooth.prepare(mSampleRate, 25.0);
    mBypassFader.prepare(mSampleRate, 10.0);

    mWetSmooth.reset(mWetMix.load(std::memory_order_relaxed));
    mPreDelaySamplesSmooth.reset(mPreDelayMs.load(std::memory_order_relaxed) * 0.001 * mSampleRate);
    mBypassFader.reset(isBypassed());

    reset();
}

void ConvolverDsp::reset() {
    std::fill(mInAccumL.begin(), mInAccumL.end(), 0.0f);
    std::fill(mInAccumR.begin(), mInAccumR.end(), 0.0f);
    std::fill(mOutQueueL.begin(), mOutQueueL.end(), 0.0f);
    std::fill(mOutQueueR.begin(), mOutQueueR.end(), 0.0f);
    std::fill(mOverlapL.begin(), mOverlapL.end(), 0.0f);
    std::fill(mOverlapR.begin(), mOverlapR.end(), 0.0f);
    std::fill(mPreDelayL.begin(), mPreDelayL.end(), 0.0f);
    std::fill(mPreDelayR.begin(), mPreDelayR.end(), 0.0f);
    mBlockPos = 0;
    mPreDelayWrite = 0;
    if (mActiveIr) {
        std::fill(mActiveIr->fdlReL.begin(), mActiveIr->fdlReL.end(), 0.0f);
        std::fill(mActiveIr->fdlImL.begin(), mActiveIr->fdlImL.end(), 0.0f);
        std::fill(mActiveIr->fdlReR.begin(), mActiveIr->fdlReR.end(), 0.0f);
        std::fill(mActiveIr->fdlImR.begin(), mActiveIr->fdlImR.end(), 0.0f);
        mActiveIr->fdlPos = 0;
    }
    mBypassFader.reset(isBypassed());
}

int ConvolverDsp::latencySamples() const {
    return (isBypassed() || !mHasIr.load(std::memory_order_relaxed)) ? 0 : kBlockSize;
}

void ConvolverDsp::setWetMix(float wet) {
    mWetMix.store(std::clamp(wet, 0.0f, 1.0f), std::memory_order_relaxed);
}

void ConvolverDsp::setPreDelayMs(float ms) {
    mPreDelayMs.store(std::clamp(ms, 0.0f, 200.0f), std::memory_order_relaxed);
}

std::string ConvolverDsp::irLabel() const {
    std::lock_guard<std::mutex> lock(mLoaderMutex);
    return mHasIr.load(std::memory_order_relaxed) ? mActiveLabel : "";
}

void ConvolverDsp::reclaimRetired() {
    IrSet* old = mRetiredIr.exchange(nullptr, std::memory_order_acq_rel);
    delete old;
}

void ConvolverDsp::installIrSet(std::unique_ptr<IrSet> set) {
    std::lock_guard<std::mutex> lock(mLoaderMutex);
    reclaimRetired();
    mActiveLabel = set->label;
    IrSet* prevPending = mPendingIr.exchange(set.release(), std::memory_order_acq_rel);
    delete prevPending;
    mPendingClear.store(false, std::memory_order_release);
}

void ConvolverDsp::clearIr() {
    std::lock_guard<std::mutex> lock(mLoaderMutex);
    reclaimRetired();
    delete mPendingIr.exchange(nullptr, std::memory_order_acq_rel);
    mPendingClear.store(true, std::memory_order_release);
    mActiveLabel.clear();
    mHasIr.store(false, std::memory_order_relaxed);
    mIrPartitions.store(0, std::memory_order_relaxed);
    mIrChannels.store(0, std::memory_order_relaxed);
}

bool ConvolverDsp::loadIrPath(const std::string& path) {
    WavBufferData wav;
    if (!WavDecoder::loadWavFile(path, wav)) return false;
    return loadIrSamples(wav.interleaved.data(), static_cast<int>(wav.frames),
                         wav.channels, static_cast<double>(wav.sampleRate), path);
}

bool ConvolverDsp::loadIrFd(int fd, int64_t offset, int64_t length, bool takeOwnership) {
    WavBufferData wav;
    if (!WavDecoder::loadWavFd(fd, offset, length, takeOwnership, wav)) return false;
    return loadIrSamples(wav.interleaved.data(), static_cast<int>(wav.frames),
                         wav.channels, static_cast<double>(wav.sampleRate), "Custom IR");
}

bool ConvolverDsp::loadIrSamples(const float* interleaved, int frames, int channels,
                                 double irSampleRate, const std::string& label) {
    if (!interleaved || frames <= 0 || channels <= 0 || irSampleRate <= 1.0) return false;

    const double targetRate = mSampleRate > 1.0 ? mSampleRate : 48000.0;
    const int irCh = (channels >= 4) ? 4 : (channels >= 2 ? 2 : 1);

    // Split channels into planar float arrays and resample to device rate if needed.
    auto extractAndResample = [&](int chIdx) -> std::vector<float> {
        std::vector<float> stereoTmp(static_cast<size_t>(frames) * 2, 0.0f);
        for (int i = 0; i < frames; ++i) {
            const float s = interleaved[i * channels + chIdx];
            stereoTmp[i * 2] = s;
            stereoTmp[i * 2 + 1] = 0.0f;
        }
        std::vector<float> res = Resampler::resampleBuffer(stereoTmp.data(), frames, irSampleRate, targetRate);
        const int maxFrames = static_cast<int>(std::llround(kMaxIrSeconds * targetRate));
        const int outFrames = std::min(static_cast<int>(res.size() / 2), maxFrames);
        std::vector<float> mono(static_cast<size_t>(outFrames), 0.0f);
        for (int i = 0; i < outFrames; ++i) {
            mono[static_cast<size_t>(i)] = res[static_cast<size_t>(i) * 2];
        }
        return mono;
    };

    std::vector<float> chLL = extractAndResample(0);
    std::vector<float> chLR, chRL, chRR;
    if (irCh == 2) {
        chRR = extractAndResample(1);
    } else if (irCh == 4) {
        chLR = extractAndResample(1);
        chRL = extractAndResample(2);
        chRR = extractAndResample(3);
    }

    const int nFrames = static_cast<int>(chLL.size());
    if (nFrames <= 0) return false;

    // Gentle energy normalization so long hall IRs and dry dirac IRs behave consistently.
    double energy = 0.0;
    for (float s : chLL) energy += static_cast<double>(s) * static_cast<double>(s);
    if (irCh >= 2) {
        for (float s : chRR) energy += static_cast<double>(s) * static_cast<double>(s);
        energy *= 0.5;
    }
    const float normScale = (energy > 1e-12) ? static_cast<float>(1.0 / std::sqrt(energy)) : 1.0f;

    const int numParts = (nFrames + kBlockSize - 1) / kBlockSize;
    auto set = std::make_unique<IrSet>();
    set->channels = irCh;
    set->numPartitions = numParts;
    set->label = label;

    Fft workerFft;
    workerFft.prepare(kFftSize);
    std::vector<float> tmpTime(kFftSize, 0.0f);

    auto partitionChannel = [&](const std::vector<float>& src,
                                std::vector<float>& outRe, std::vector<float>& outIm) {
        outRe.assign(static_cast<size_t>(numParts) * kBins, 0.0f);
        outIm.assign(static_cast<size_t>(numParts) * kBins, 0.0f);
        for (int p = 0; p < numParts; ++p) {
            std::fill(tmpTime.begin(), tmpTime.end(), 0.0f);
            const int start = p * kBlockSize;
            const int copyN = std::min(kBlockSize, static_cast<int>(src.size()) - start);
            for (int i = 0; i < copyN; ++i) {
                tmpTime[static_cast<size_t>(i)] = src[static_cast<size_t>(start + i)] * normScale;
            }
            workerFft.forwardReal(tmpTime.data(),
                                  outRe.data() + static_cast<size_t>(p) * kBins,
                                  outIm.data() + static_cast<size_t>(p) * kBins);
        }
    };

    partitionChannel(chLL, set->hReLL, set->hImLL);
    if (irCh == 2) {
        partitionChannel(chRR, set->hReRR, set->hImRR);
    } else if (irCh == 4) {
        partitionChannel(chLR, set->hReLR, set->hImLR);
        partitionChannel(chRL, set->hReRL, set->hImRL);
        partitionChannel(chRR, set->hReRR, set->hImRR);
    }

    const size_t fdlTotal = static_cast<size_t>(numParts) * kBins;
    set->fdlReL.assign(fdlTotal, 0.0f);
    set->fdlImL.assign(fdlTotal, 0.0f);
    set->fdlReR.assign(fdlTotal, 0.0f);
    set->fdlImR.assign(fdlTotal, 0.0f);
    set->fdlPos = 0;

    mActiveLabel = label;
    mIrPartitions.store(numParts, std::memory_order_relaxed);
    mIrChannels.store(irCh, std::memory_order_relaxed);
    mHasIr.store(true, std::memory_order_relaxed);
    installIrSet(std::move(set));
    return true;
}

void ConvolverDsp::processPartitionBlock(IrSet* ir) {
    if (!ir || ir->numPartitions <= 0) return;

    const int numP = ir->numPartitions;
    const int pos = ir->fdlPos;

    // Forward FFT of L input block (zero-padded to kFftSize)
    std::memcpy(mTimeBuf.data(), mInAccumL.data(), kBlockSize * sizeof(float));
    std::memset(mTimeBuf.data() + kBlockSize, 0, kBlockSize * sizeof(float));
    mFft.forwardReal(mTimeBuf.data(),
                     ir->fdlReL.data() + static_cast<size_t>(pos) * kBins,
                     ir->fdlImL.data() + static_cast<size_t>(pos) * kBins);

    // Forward FFT of R input block
    std::memcpy(mTimeBuf.data(), mInAccumR.data(), kBlockSize * sizeof(float));
    std::memset(mTimeBuf.data() + kBlockSize, 0, kBlockSize * sizeof(float));
    mFft.forwardReal(mTimeBuf.data(),
                     ir->fdlReR.data() + static_cast<size_t>(pos) * kBins,
                     ir->fdlImR.data() + static_cast<size_t>(pos) * kBins);

    std::fill(mAccReL.begin(), mAccReL.end(), 0.0f);
    std::fill(mAccImL.begin(), mAccImL.end(), 0.0f);
    std::fill(mAccReR.begin(), mAccReR.end(), 0.0f);
    std::fill(mAccImR.begin(), mAccImR.end(), 0.0f);

    // Complex MAC across partitions
    for (int p = 0; p < numP; ++p) {
        int slot = pos - p;
        if (slot < 0) slot += numP;
        const size_t xOff = static_cast<size_t>(slot) * kBins;
        const size_t hOff = static_cast<size_t>(p) * kBins;

        const float* xReL = ir->fdlReL.data() + xOff;
        const float* xImL = ir->fdlImL.data() + xOff;
        const float* xReR = ir->fdlReR.data() + xOff;
        const float* xImR = ir->fdlImR.data() + xOff;

        const float* hReLL = ir->hReLL.data() + hOff;
        const float* hImLL = ir->hImLL.data() + hOff;

        if (ir->channels == 1) {
            for (int k = 0; k < kBins; ++k) {
                const float hr = hReLL[k], hi = hImLL[k];
                mAccReL[k] += xReL[k] * hr - xImL[k] * hi;
                mAccImL[k] += xReL[k] * hi + xImL[k] * hr;
                mAccReR[k] += xReR[k] * hr - xImR[k] * hi;
                mAccImR[k] += xReR[k] * hi + xImR[k] * hr;
            }
        } else if (ir->channels == 2) {
            const float* hReRR = ir->hReRR.data() + hOff;
            const float* hImRR = ir->hImRR.data() + hOff;
            for (int k = 0; k < kBins; ++k) {
                mAccReL[k] += xReL[k] * hReLL[k] - xImL[k] * hImLL[k];
                mAccImL[k] += xReL[k] * hImLL[k] + xImL[k] * hReLL[k];
                mAccReR[k] += xReR[k] * hReRR[k] - xImR[k] * hImRR[k];
                mAccImR[k] += xReR[k] * hImRR[k] + xImR[k] * hReRR[k];
            }
        } else {
            // True-stereo 4-channel matrix: outL = L*LL + R*RL, outR = L*LR + R*RR
            const float* hReLR = ir->hReLR.data() + hOff;
            const float* hImLR = ir->hImLR.data() + hOff;
            const float* hReRL = ir->hReRL.data() + hOff;
            const float* hImRL = ir->hImRL.data() + hOff;
            const float* hReRR = ir->hReRR.data() + hOff;
            const float* hImRR = ir->hImRR.data() + hOff;
            for (int k = 0; k < kBins; ++k) {
                mAccReL[k] += (xReL[k] * hReLL[k] - xImL[k] * hImLL[k]) +
                              (xReR[k] * hReRL[k] - xImR[k] * hImRL[k]);
                mAccImL[k] += (xReL[k] * hImLL[k] + xImL[k] * hReLL[k]) +
                              (xReR[k] * hImRL[k] + xImR[k] * hReRL[k]);
                mAccReR[k] += (xReL[k] * hReLR[k] - xImL[k] * hImLR[k]) +
                              (xReR[k] * hReRR[k] - xImR[k] * hImRR[k]);
                mAccImR[k] += (xReL[k] * hImLR[k] + xImL[k] * hReLR[k]) +
                              (xReR[k] * hImRR[k] + xImR[k] * hReRR[k]);
            }
        }
    }

    // Inverse FFT + overlap-add L
    mFft.inverseReal(mAccReL.data(), mAccImL.data(), mTimeBuf.data());
    for (int i = 0; i < kBlockSize; ++i) {
        mOutQueueL[static_cast<size_t>(i)] = mTimeBuf[static_cast<size_t>(i)] + mOverlapL[static_cast<size_t>(i)];
        mOverlapL[static_cast<size_t>(i)] = mTimeBuf[static_cast<size_t>(kBlockSize + i)];
    }

    // Inverse FFT + overlap-add R
    mFft.inverseReal(mAccReR.data(), mAccImR.data(), mTimeBuf.data());
    for (int i = 0; i < kBlockSize; ++i) {
        mOutQueueR[static_cast<size_t>(i)] = mTimeBuf[static_cast<size_t>(i)] + mOverlapR[static_cast<size_t>(i)];
        mOverlapR[static_cast<size_t>(i)] = mTimeBuf[static_cast<size_t>(kBlockSize + i)];
    }

    ir->fdlPos = (pos + 1) % numP;
}

void ConvolverDsp::process(float* interleavedStereo, int frames) {
    if (!interleavedStereo || frames <= 0) return;

    // Lock-free atomic IR swap (only retire if worker already collected the previous retired ptr)
    if (mPendingClear.exchange(false, std::memory_order_acq_rel) && mActiveIr) {
        IrSet* expectedNull = nullptr;
        if (mRetiredIr.compare_exchange_strong(expectedNull, mActiveIr, std::memory_order_acq_rel)) {
            mActiveIr = nullptr;
            std::fill(mOverlapL.begin(), mOverlapL.end(), 0.0f);
            std::fill(mOverlapR.begin(), mOverlapR.end(), 0.0f);
            std::fill(mOutQueueL.begin(), mOutQueueL.end(), 0.0f);
            std::fill(mOutQueueR.begin(), mOutQueueR.end(), 0.0f);
            mBlockPos = 0;
        }
    } else if (mPendingIr.load(std::memory_order_acquire) != nullptr) {
        IrSet* expectedNull = nullptr;
        if (mRetiredIr.compare_exchange_strong(expectedNull, mActiveIr, std::memory_order_acq_rel)) {
            mActiveIr = mPendingIr.exchange(nullptr, std::memory_order_acq_rel);
            std::fill(mOverlapL.begin(), mOverlapL.end(), 0.0f);
            std::fill(mOverlapR.begin(), mOverlapR.end(), 0.0f);
            std::fill(mOutQueueL.begin(), mOutQueueL.end(), 0.0f);
            std::fill(mOutQueueR.begin(), mOutQueueR.end(), 0.0f);
            mBlockPos = 0;
        }
    }

    mWetSmooth.setTarget(mWetMix.load(std::memory_order_relaxed));
    mPreDelaySamplesSmooth.setTarget(mPreDelayMs.load(std::memory_order_relaxed) * 0.001 * mSampleRate);
    mBypassFader.setBypass(isBypassed() || !mActiveIr);

    if (mBypassFader.isFullyBypassed()) {
        mWetSmooth.skip(frames);
        mPreDelaySamplesSmooth.skip(frames);
        return;
    }

    for (int i = 0; i < frames; ++i) {
        const float dryL = interleavedStereo[2 * i];
        const float dryR = interleavedStereo[2 * i + 1];

        const float wetMix = mWetSmooth.nextF();
        const float bypassWet = mBypassFader.nextWet();
        const double pdSamples = std::clamp(mPreDelaySamplesSmooth.next(),
                                            0.0, static_cast<double>(mPreDelayCap - 2));

        // Feed pre-delay line with dry input
        mPreDelayL[static_cast<size_t>(mPreDelayWrite)] = dryL;
        mPreDelayR[static_cast<size_t>(mPreDelayWrite)] = dryR;

        double rPos = static_cast<double>(mPreDelayWrite) - pdSamples;
        while (rPos < 0.0) rPos += static_cast<double>(mPreDelayCap);
        const int i0 = static_cast<int>(rPos) % mPreDelayCap;
        const int i1 = (i0 + 1) % mPreDelayCap;
        const float frac = static_cast<float>(rPos - std::floor(rPos));
        const float pdL = mPreDelayL[static_cast<size_t>(i0)] +
                          frac * (mPreDelayL[static_cast<size_t>(i1)] - mPreDelayL[static_cast<size_t>(i0)]);
        const float pdR = mPreDelayR[static_cast<size_t>(i0)] +
                          frac * (mPreDelayR[static_cast<size_t>(i1)] - mPreDelayR[static_cast<size_t>(i0)]);
        if (++mPreDelayWrite >= mPreDelayCap) mPreDelayWrite = 0;

        // Read current wet sample from output queue, push pre-delayed input into accumulator
        const float wetL = mOutQueueL[static_cast<size_t>(mBlockPos)];
        const float wetR = mOutQueueR[static_cast<size_t>(mBlockPos)];
        mInAccumL[static_cast<size_t>(mBlockPos)] = pdL;
        mInAccumR[static_cast<size_t>(mBlockPos)] = pdR;

        if (++mBlockPos >= kBlockSize) {
            mBlockPos = 0;
            if (mActiveIr) {
                processPartitionBlock(mActiveIr);
            }
        }

        const float effWet = wetMix * bypassWet;
        const float dryGain = 1.0f - effWet * 0.5f;  // smooth constant-feel blend
        interleavedStereo[2 * i] = dryL * dryGain + wetL * effWet;
        interleavedStereo[2 * i + 1] = dryR * dryGain + wetR * effWet;
    }

    if (!sanitizeStereoBlock(interleavedStereo, frames)) {
        reset();
    }
}

}  // namespace saturn
