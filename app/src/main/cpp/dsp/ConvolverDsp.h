#pragma once
// ConvolverDsp: Uniform-partitioned FFT overlap-add convolution reverb.
// Supports mono (1 ch), stereo (2 ch), and true-stereo (4 ch: LL/LR/RL/RR) WAV IRs.
// IR loading, resampling (to device rate), normalization, and FFT partitioning happen
// on a worker thread and swap into the real-time audio callback lock-free via atomic ptr.
// Zero allocations, locks, or deletes inside process().

#include <atomic>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

#include "DspModule.h"
#include "Fft.h"
#include "Smoothed.h"

namespace saturn {

class ConvolverDsp : public DspModule {
public:
    static constexpr int kBlockSize = 512;
    static constexpr int kFftSize = kBlockSize * 2;
    static constexpr int kBins = kFftSize / 2 + 1;
    static constexpr double kMaxIrSeconds = 8.0;

    ConvolverDsp();
    ~ConvolverDsp() override;

    void prepare(double sampleRate, int maxFrames) override;
    void process(float* interleavedStereo, int frames) override;
    void reset() override;
    int latencySamples() const override;
    const char* name() const override { return "ConvolverDsp"; }

    // Parameters (thread-safe).
    void setWetMix(float wet);         // 0.0 .. 1.0 (default 0.25)
    void setPreDelayMs(float ms);      // 0.0 .. 200.0 ms (default 0.0)
    float wetMix() const { return mWetMix.load(std::memory_order_relaxed); }
    float preDelayMs() const { return mPreDelayMs.load(std::memory_order_relaxed); }

    // IR loaders (call from worker/control thread, NEVER the audio callback).
    bool loadIrPath(const std::string& path);
    bool loadIrFd(int fd, int64_t offset, int64_t length, bool takeOwnership);
    bool loadIrSamples(const float* interleaved, int frames, int channels, double irSampleRate,
                       const std::string& label = "Memory IR");
    void clearIr();

    bool hasIr() const { return mHasIr.load(std::memory_order_relaxed); }
    int irPartitions() const { return mIrPartitions.load(std::memory_order_relaxed); }
    int irChannels() const { return mIrChannels.load(std::memory_order_relaxed); }
    std::string irLabel() const;

private:
    struct IrSet {
        int channels = 0;       // 1 = mono, 2 = stereo, 4 = true-stereo
        int numPartitions = 0;
        std::string label;

        // Partitioned spectra: [partition][bin]
        // 1ch -> Hll only; 2ch -> Hll, Hrr; 4ch -> Hll, Hlr, Hrl, Hrr
        std::vector<float> hReLL, hImLL;
        std::vector<float> hReLR, hImLR;
        std::vector<float> hReRL, hImRL;
        std::vector<float> hReRR, hImRR;

        // Preallocated Frequency-Domain Delay Line owned by this IrSet
        std::vector<float> fdlReL, fdlImL;
        std::vector<float> fdlReR, fdlImR;
        int fdlPos = 0;
    };

    void reclaimRetired();
    void installIrSet(std::unique_ptr<IrSet> set);
    void processPartitionBlock(IrSet* ir);

    std::atomic<float> mWetMix{0.25f};
    std::atomic<float> mPreDelayMs{0.0f};
    std::atomic<bool> mHasIr{false};
    std::atomic<int> mIrPartitions{0};
    std::atomic<int> mIrChannels{0};

    // Lock-free handoff: worker writes mPendingIr, audio thread takes ownership of swap,
    // puts old ptr in mRetiredIr (garbage-collected on next worker call / destructor).
    mutable std::mutex mLoaderMutex;
    std::atomic<IrSet*> mPendingIr{nullptr};
    std::atomic<bool> mPendingClear{false};
    std::atomic<IrSet*> mRetiredIr{nullptr};
    IrSet* mActiveIr = nullptr;  // audio thread only (except dtor)
    std::string mActiveLabel;

    Fft mFft;
    std::vector<float> mTimeBuf;      // kFftSize
    std::vector<float> mInAccumL;     // kBlockSize
    std::vector<float> mInAccumR;     // kBlockSize
    std::vector<float> mOutQueueL;    // kBlockSize
    std::vector<float> mOutQueueR;    // kBlockSize
    std::vector<float> mOverlapL;     // kBlockSize
    std::vector<float> mOverlapR;     // kBlockSize
    std::vector<float> mSpecReL, mSpecImL;
    std::vector<float> mSpecReR, mSpecImR;
    std::vector<float> mAccReL, mAccImL;
    std::vector<float> mAccReR, mAccImR;
    int mBlockPos = 0;

    // Pre-delay ring buffer (up to 200 ms)
    int mPreDelayCap = 10240;
    int mPreDelayWrite = 0;
    std::vector<float> mPreDelayL, mPreDelayR;

    LinearSmoothed mWetSmooth;
    LinearSmoothed mPreDelaySamplesSmooth;
    BypassFader mBypassFader;
};

}  // namespace saturn
