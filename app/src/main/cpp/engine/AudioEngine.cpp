#include "AudioEngine.h"

#include <android/log.h>
#include <unistd.h>

#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstring>

#include "../dsp/DspModule.h"

#define LOG_TAG "SaturnEngine"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

namespace saturn {

namespace {
constexpr double kTwoPi = 6.283185307179586476925286766559;
constexpr int kPrepareMaxFrames = 2048;
}  // namespace

AudioEngine::AudioEngine() {
    mChain.prepare(48000.0, kPrepareMaxFrames);
    mAnalyzer.prepare(48000.0);
    mPlayer.setOutputSampleRate(48000.0);
    applyReplayGainConfig();
}

AudioEngine::~AudioEngine() {
    stop();
    std::lock_guard<std::mutex> lock(mIrThreadMutex);
    if (mIrThread.joinable()) mIrThread.join();
}

bool AudioEngine::open(int32_t preferredSampleRate) {
    const bool bitPerfect = mParams.getBool(ParamId::BitPerfectMode) &&
                            !mParams.getBool(ParamId::EnhancementEnabled);

    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
        ->setFormat(oboe::AudioFormat::Float)
        ->setChannelCount(oboe::ChannelCount::Stereo)
        ->setUsage(oboe::Usage::Media)
        ->setContentType(oboe::ContentType::Music)
        ->setDataCallback(this)
        ->setErrorCallback(this);

    if (bitPerfect) {
        builder.setPerformanceMode(oboe::PerformanceMode::LowLatency)
            ->setSharingMode(oboe::SharingMode::Exclusive);
    } else {
        builder.setPerformanceMode(oboe::PerformanceMode::None)
            ->setSharingMode(oboe::SharingMode::Shared)
            ->setSessionId(oboe::SessionId::Allocate);
    }

    if (preferredSampleRate > 0) {
        builder.setSampleRate(preferredSampleRate);
    }

    oboe::Result r = builder.openStream(mStream);
    if (r != oboe::Result::OK) {
        LOGE("openStream failed: %s", oboe::convertToText(r));
        mStream.reset();
        return false;
    }

    const int32_t sr = mStream->getSampleRate();
    const int32_t burst = std::max(1, mStream->getFramesPerBurst());
    mStream->setBufferSizeInFrames(burst * 2);
    const int32_t bufSize = mStream->getBufferSizeInFrames();
    const int32_t sharing = (mStream->getSharingMode() == oboe::SharingMode::Exclusive) ? 0 : 1;
    const int32_t sessionRaw = static_cast<int32_t>(mStream->getSessionId());
    const int32_t sessionId = (!bitPerfect && sessionRaw > 0) ? sessionRaw : 0;

    mSampleRate.store(sr, std::memory_order_relaxed);
    mFramesPerBurst.store(burst, std::memory_order_relaxed);
    mBufferSizeFrames.store(bufSize, std::memory_order_relaxed);
    mSharingMode.store(sharing, std::memory_order_relaxed);
    mAudioSessionId.store(sessionId, std::memory_order_relaxed);
    mStreamIsBitPerfect.store(bitPerfect, std::memory_order_relaxed);
    mFtZInitialized.store(false, std::memory_order_relaxed);

    mChain.prepare(static_cast<double>(sr), kPrepareMaxFrames);
    mAnalyzer.prepare(static_cast<double>(sr));
    mPlayer.setOutputSampleRate(static_cast<double>(sr));

    LOGI("opened: %d Hz, burst %d, buffer %d, sharing=%s, session=%d, bitPerfect=%d",
         sr, burst, bufSize, sharing == 0 ? "exclusive" : "shared", sessionId, bitPerfect ? 1 : 0);
    return true;
}

bool AudioEngine::start() {
    std::lock_guard<std::mutex> lock(mControlMutex);
    const bool wantBitPerfect = mParams.getBool(ParamId::BitPerfectMode) &&
                                !mParams.getBool(ParamId::EnhancementEnabled);
    if (mStream && mStreamIsBitPerfect.load(std::memory_order_relaxed) == wantBitPerfect) {
        return true;
    }
    if (mStream) {
        mStream->requestStop();
        mStream->close();
        mStream.reset();
        mAudioSessionId.store(0, std::memory_order_relaxed);
    }
    mWantPlaying.store(true);
    mPhase = 0.0;

    int32_t desiredRate = 0;
    if (wantBitPerfect) {
        const auto info = mPlayer.currentTrackInfo();
        if (info.sampleRate >= 44100 && info.sampleRate <= 192000) {
            desiredRate = info.sampleRate;
        }
    }

    if (!open(desiredRate)) return false;
    oboe::Result r = mStream->requestStart();
    if (r != oboe::Result::OK) {
        LOGE("requestStart failed: %s", oboe::convertToText(r));
        mStream->close();
        mStream.reset();
        mAudioSessionId.store(0, std::memory_order_relaxed);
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
    mAudioSessionId.store(0, std::memory_order_relaxed);
}

void AudioEngine::setGain(float g) {
    mParams.set(ParamId::OutputGain, g);
}

void AudioEngine::setParam(int id, float value) {
    if (id == static_cast<int>(ParamId::EnhancementEnabled)) {
        const bool wantOn = value >= 0.5f;
        const bool currentlyOn = mParams.getBool(ParamId::EnhancementEnabled);
        if (wantOn != currentlyOn || (wantOn && !mChain.effectsSeeded())) {
            const int outIdx = std::clamp(
                static_cast<int>(std::llround(mParams.get(ParamId::OutputClass))),
                0, static_cast<int>(OutputClass::Count) - 1);
            mChain.toggleMasterEffects(mParams, wantOn, static_cast<OutputClass>(outIdx));
        } else {
            mParams.setByIndex(id, value);
        }
        return;
    }

    mParams.setByIndex(id, value);
    // Editing any effect control directly marks user-owned state so future OFF/ON keeps edits.
    if (id == static_cast<int>(ParamId::PowerEnabled) ||
        id == static_cast<int>(ParamId::SpatialSuiteEnabled) ||
        id == static_cast<int>(ParamId::CrystalEnabled) ||
        id == static_cast<int>(ParamId::PowerAmount) ||
        id == static_cast<int>(ParamId::ZBass) ||
        id == static_cast<int>(ParamId::CrystalAmount)) {
        mChain.markEffectsSeeded(true);
    }

    if (id == static_cast<int>(ParamId::ReplayGainMode) ||
        id == static_cast<int>(ParamId::ReplayGainPreampDb) ||
        id == static_cast<int>(ParamId::ReplayGainFallbackDb) ||
        id == static_cast<int>(ParamId::ReplayGainPreventClip)) {
        applyReplayGainConfig();
    } else if (id == static_cast<int>(ParamId::CrossfadeSeconds)) {
        mPlayer.transport().setCrossfadeSeconds(mParams.get(ParamId::CrossfadeSeconds));
    } else if (id == static_cast<int>(ParamId::PlaybackSpeed)) {
        mPlayer.transport().setSpeed(mParams.get(ParamId::PlaybackSpeed));
    }
}

float AudioEngine::getParam(int id) const {
    return mParams.getByIndex(id);
}

void AudioEngine::applyReplayGainConfig() {
    ReplayGainConfig cfg;
    const int mode = std::clamp(static_cast<int>(std::llround(mParams.get(ParamId::ReplayGainMode))), 0, 2);
    cfg.mode = static_cast<ReplayGainMode>(mode);
    cfg.preampDb = mParams.get(ParamId::ReplayGainPreampDb);
    cfg.fallbackPreampDb = mParams.get(ParamId::ReplayGainFallbackDb);
    cfg.preventClipping = mParams.getBool(ParamId::ReplayGainPreventClip);
    mPlayer.setReplayGainConfig(cfg);
}

bool AudioEngine::loadTrackPath(const std::string& path) {
    if (!mPlayer.loadTrackPath(path)) return false;
    setSource(Source::Player);
    mChain.requestReset();
    return true;
}

bool AudioEngine::loadTrackFd(int fd, int64_t offset, int64_t length, bool takeOwnership,
                              const std::string& hintExt) {
    if (!mPlayer.loadTrackFd(fd, offset, length, takeOwnership, hintExt)) return false;
    setSource(Source::Player);
    mChain.requestReset();
    return true;
}

bool AudioEngine::preloadNextFd(int fd, int64_t offset, int64_t length, bool takeOwnership,
                                const std::string& hintExt) {
    return mPlayer.preloadNextFd(fd, offset, length, takeOwnership, hintExt);
}

void AudioEngine::clearNextTrack() {
    mPlayer.clearNextTrack();
}

void AudioEngine::playTrack() {
    setSource(Source::Player);
    if (mPlayer.isEndOfTrackReached()) {
        mPlayer.seekFrames(0);
        mChain.requestReset();
    }
    mPlayer.play();
    start();
}

void AudioEngine::pauseTrack() {
    mPlayer.pause();
}

void AudioEngine::stopTrack() {
    mPlayer.stop();
    mChain.requestReset();
}

void AudioEngine::seekSeconds(double seconds) {
    const bool fromEof = mPlayer.isEndOfTrackReached();
    mPlayer.seekSeconds(seconds);
    if (fromEof) {
        mChain.requestReset();
    }
}

void AudioEngine::loadConvolverIrPathAsync(const std::string& path) {
    std::lock_guard<std::mutex> lock(mIrThreadMutex);
    if (mIrThread.joinable()) mIrThread.join();
    mIrThread = std::thread([this, path]() {
        const bool ok = mChain.convolver().loadIrPath(path);
        LOGI("IR path load %s: %s", ok ? "OK" : "FAILED", path.c_str());
    });
}

void AudioEngine::loadConvolverIrFdAsync(int fd, int64_t offset, int64_t length) {
    if (fd < 0) return;
    const int dupFd = ::dup(fd);
    if (dupFd < 0) return;

    std::lock_guard<std::mutex> lock(mIrThreadMutex);
    if (mIrThread.joinable()) mIrThread.join();
    mIrThread = std::thread([this, dupFd, offset, length]() {
        const bool ok = mChain.convolver().loadIrFd(dupFd, offset, length, true);
        LOGI("IR fd load %s (parts=%d, ch=%d)", ok ? "OK" : "FAILED",
             mChain.convolver().irPartitions(), mChain.convolver().irChannels());
    });
}

void AudioEngine::clearConvolverIr() {
    mChain.convolver().clearIr();
}

int32_t AudioEngine::deviceXruns() {
    std::lock_guard<std::mutex> lock(mControlMutex);
    if (!mStream) return -1;
    auto r = mStream->getXRunCount();
    return r ? r.value() : -1;
}

OutputInfo AudioEngine::outputInfo() {
    OutputInfo info;
    info.sampleRate = mSampleRate.load(std::memory_order_relaxed);
    info.framesPerBurst = mFramesPerBurst.load(std::memory_order_relaxed);
    info.bufferSizeFrames = mBufferSizeFrames.load(std::memory_order_relaxed);
    info.sharingMode = mSharingMode.load(std::memory_order_relaxed);
    info.xruns = deviceXruns();
    info.ringUnderruns = mPlayer.underruns();
    info.latencyFrames = mChain.totalLatencySamples();
    info.perfLoad = mPerfLoad.load(std::memory_order_relaxed);
    info.ringFillRatio = mPlayer.ringFillRatio();
    return info;
}

oboe::DataCallbackResult AudioEngine::onAudioReady(oboe::AudioStream* /*stream*/, void* audioData,
                                                   int32_t numFrames) {
    if (!mFtZInitialized.exchange(true, std::memory_order_relaxed)) {
        enableFlushToZero();
    }

    const auto tStart = std::chrono::steady_clock::now();
    float* out = static_cast<float*>(audioData);

    // 1. Pull audio source into interleaved stereo float32 buffer
    if (mSource.load(std::memory_order_relaxed) == static_cast<int>(Source::Sine)) {
        const double sr = static_cast<double>(std::max(1, mSampleRate.load(std::memory_order_relaxed)));
        const double inc = kTwoPi * mFreq.load(std::memory_order_relaxed) / sr;
        double phase = mPhase;
        for (int32_t i = 0; i < numFrames; ++i) {
            const float s = static_cast<float>(std::sin(phase));
            out[2 * i] = s;
            out[2 * i + 1] = s;
            phase += inc;
            if (phase >= kTwoPi) phase -= kTwoPi;
        }
        mPhase = phase;
        mChain.setReplayGainLinear(1.0f);
    } else {
        mPlayer.renderFrames(out, numFrames);
        mChain.setReplayGainLinear(mPlayer.currentReplayGainLinear());
    }

    // 2. Sync parameters once per block & run full 8-stage DSP chain
    mChain.applyParams(mParams);
    mChain.process(out, numFrames);

    // 3. Push post-DSP signal to lock-free analyzer/meter tap
    mAnalyzer.pushStereo(out, numFrames, mChain.limiter().gainReductionDb());

    // 4. Measure callback duration vs buffer budget
    const auto tEnd = std::chrono::steady_clock::now();
    const double elapsedUs =
        std::chrono::duration<double, std::micro>(tEnd - tStart).count();
    const double sr = static_cast<double>(std::max(1, mSampleRate.load(std::memory_order_relaxed)));
    const double budgetUs = (static_cast<double>(numFrames) / sr) * 1e6;
    const float load = budgetUs > 1.0 ? static_cast<float>(elapsedUs / budgetUs) : 0.0f;
    const float prevLoad = mPerfLoad.load(std::memory_order_relaxed);
    mPerfLoad.store(prevLoad + (load - prevLoad) * 0.15f, std::memory_order_relaxed);

    return oboe::DataCallbackResult::Continue;
}

void AudioEngine::onErrorAfterClose(oboe::AudioStream* /*stream*/, oboe::Result error) {
    // Headphones unplugged / Bluetooth route change: reopen on the new device.
    if (error != oboe::Result::ErrorDisconnected || !mWantPlaying.load()) return;
    std::lock_guard<std::mutex> lock(mControlMutex);
    mStream.reset();
    if (open()) mStream->requestStart();
}

}  // namespace saturn
