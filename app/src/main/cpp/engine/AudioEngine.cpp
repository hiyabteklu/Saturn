#include "AudioEngine.h"

#include <android/log.h>

#include <cmath>
#include <cstring>

#define LOG_TAG "SaturnEngine"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

namespace saturn {

namespace {
constexpr double kTwoPi = 6.283185307179586476925286766559;
constexpr float kGainSmooth = 0.002f;  // ~10 ms one-pole ramp at 48 kHz, avoids clicks
}  // namespace

AudioEngine::AudioEngine() : mRing(1u << 17) {}  // 131072 floats ~ 1.4 s of stereo @ 48 kHz

AudioEngine::~AudioEngine() { stop(); }

bool AudioEngine::open() {
    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
        ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
        ->setSharingMode(oboe::SharingMode::Exclusive)
        ->setFormat(oboe::AudioFormat::Float)
        ->setChannelCount(oboe::ChannelCount::Stereo)
        ->setUsage(oboe::Usage::Media)
        ->setContentType(oboe::ContentType::Music)
        ->setDataCallback(this)
        ->setErrorCallback(this);

    oboe::Result r = builder.openStream(mStream);
    if (r != oboe::Result::OK) {
        LOGE("openStream failed: %s", oboe::convertToText(r));
        mStream.reset();
        return false;
    }
    mSampleRate.store(mStream->getSampleRate());
    mStream->setBufferSizeInFrames(mStream->getFramesPerBurst() * 2);
    LOGI("opened: %d Hz, burst %d, buffer %d", mStream->getSampleRate(),
         mStream->getFramesPerBurst(), mStream->getBufferSizeInFrames());
    return true;
}

bool AudioEngine::start() {
    std::lock_guard<std::mutex> lock(mControlMutex);
    if (mStream) return true;
    mWantPlaying.store(true);
    mPhase = 0.0;
    mGainSmooth = 0.0f;
    if (!open()) return false;
    oboe::Result r = mStream->requestStart();
    if (r != oboe::Result::OK) {
        LOGE("requestStart failed: %s", oboe::convertToText(r));
        mStream->close();
        mStream.reset();
        return false;
    }
    return true;
}

void AudioEngine::stop() {
    mWantPlaying.store(false);
    std::lock_guard<std::mutex> lock(mControlMutex);
    if (mStream) {
        mStream->requestStop();
        mStream->close();
        mStream.reset();
    }
}

int32_t AudioEngine::deviceXruns() {
    std::lock_guard<std::mutex> lock(mControlMutex);
    if (!mStream) return -1;
    auto r = mStream->getXRunCount();
    return r ? r.value() : -1;
}

oboe::DataCallbackResult AudioEngine::onAudioReady(oboe::AudioStream* /*stream*/, void* audioData,
                                                   int32_t numFrames) {
    float* out = static_cast<float*>(audioData);
    const float targetGain = mGain.load(std::memory_order_relaxed);
    float g = mGainSmooth;

    if (mSource.load(std::memory_order_relaxed) == static_cast<int>(Source::Sine)) {
        const double inc =
            kTwoPi * mFreq.load(std::memory_order_relaxed) / static_cast<double>(mSampleRate.load(std::memory_order_relaxed));
        double phase = mPhase;
        for (int32_t i = 0; i < numFrames; ++i) {
            g += (targetGain - g) * kGainSmooth;
            const float s = static_cast<float>(std::sin(phase)) * g;
            out[2 * i] = s;
            out[2 * i + 1] = s;
            phase += inc;
            if (phase >= kTwoPi) phase -= kTwoPi;
        }
        mPhase = phase;
    } else {
        const size_t samples = static_cast<size_t>(numFrames) * 2;
        const size_t got = mRing.pop(out, samples);
        if (got < samples) {
            std::memset(out + got, 0, (samples - got) * sizeof(float));
            mUnderruns.fetch_add(1, std::memory_order_relaxed);
        }
        for (int32_t i = 0; i < numFrames; ++i) {
            g += (targetGain - g) * kGainSmooth;
            out[2 * i] *= g;
            out[2 * i + 1] *= g;
        }
    }
    mGainSmooth = g;
    return oboe::DataCallbackResult::Continue;
}

void AudioEngine::onErrorAfterClose(oboe::AudioStream* /*stream*/, oboe::Result error) {
    // Headphones unplugged / route change: reopen on the new device.
    if (error != oboe::Result::ErrorDisconnected || !mWantPlaying.load()) return;
    std::lock_guard<std::mutex> lock(mControlMutex);
    mStream.reset();
    if (open()) mStream->requestStart();
}

}  // namespace saturn
