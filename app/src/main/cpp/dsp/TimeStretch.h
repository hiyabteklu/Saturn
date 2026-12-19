#pragma once
// TimeStretch: Pitch-preserving stereo-locked WSOLA (Waveform Similarity Overlap-Add).
// Speed range: 0.5x .. 2.0x (1.0x is strictly bit-transparent).
// Zero allocations after prepare(). Safe on the real-time audio thread.

#include <atomic>
#include <vector>

namespace saturn {

class TimeStretch {
public:
    void prepare(double sampleRate, int maxBlockFrames = 2048);
    void reset();

    // Playback speed factor: 0.5 (half speed, longer) .. 2.0 (double speed, shorter).
    void setSpeed(float speed);
    float speed() const { return mSpeed.load(std::memory_order_relaxed); }

    bool isBypassed() const;

    // Streaming interface:
    // Push interleaved stereo float32 frames into internal input FIFO.
    // Returns number of input frames accepted.
    int pushInput(const float* inStereo, int inFrames);

    // Current buffered input frames ready for stretching.
    int inputAvailable() const { return mInCount; }
    int inputFree() const { return mInCap - mInCount; }

    // Pull stretched stereo float32 frames into outStereo.
    // Returns number of output frames written.
    int pullOutput(float* outStereo, int maxOutFrames);

    // Approximate number of input frames consumed per output frame.
    double ratio() const;

    // Offline / host helper: stretch an entire interleaved stereo buffer.
    static std::vector<float> processBuffer(const float* inStereo, int inFrames,
                                            double sampleRate, float speed);

private:
    void synthesizeGrain();
    int findBestOffset(int nominalPos) const;

    double mSampleRate = 48000.0;
    std::atomic<float> mSpeed{1.0f};

    int mWindowSize = 2048;   // ~42 ms Hann window @ 48 kHz
    int mHopOut = 1024;       // 50% overlap-add hop
    int mSearchRange = 384;   // +-8 ms cross-correlation search window

    std::vector<float> mHann;

    // Input FIFO (interleaved stereo, circular or sliding linear for fast correlation)
    int mInCap = 32768;
    std::vector<float> mInBuf;  // mInCap * 2
    int mInCount = 0;
    double mNominalReadPos = 0.0;

    // Output overlap-add FIFO (interleaved stereo)
    int mOutCap = 16384;
    std::vector<float> mOutBuf;  // mOutCap * 2
    int mOutRead = 0;
    int mOutWrite = 0;
    int mOutCount = 0;

    // Reference template for similarity match (last grain's second half, mono)
    std::vector<float> mRefMono;
    bool mHasRef = false;
};

}  // namespace saturn
