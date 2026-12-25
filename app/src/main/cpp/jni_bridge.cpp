#include <jni.h>
#include <unistd.h>

#include <algorithm>
#include <memory>
#include <sstream>
#include <string>
#include <vector>

#include "AudioEngine.h"

namespace {
std::unique_ptr<saturn::AudioEngine> gEngine;

std::string jstringToStd(JNIEnv* env, jstring js) {
    if (!js) return "";
    const char* chars = env->GetStringUTFChars(js, nullptr);
    if (!chars) return "";
    std::string out(chars);
    env->ReleaseStringUTFChars(js, chars);
    return out;
}

std::string jsonEscape(const std::string& s) {
    std::string out;
    out.reserve(s.size() + 8);
    for (char c : s) {
        if (c == '"' || c == '\\') { out.push_back('\\'); out.push_back(c); }
        else if (c == '\n') out += "\\n";
        else if (c == '\r') out += "\\r";
        else if (c == '\t') out += "\\t";
        else out.push_back(c);
    }
    return out;
}
}  // namespace

extern "C" {

// --- Lifecycle & Tone Test ---

JNIEXPORT void JNICALL Java_com_saturn_player_NativeEngine_nativeCreate(JNIEnv*, jobject) {
    if (!gEngine) gEngine = std::make_unique<saturn::AudioEngine>();
}

JNIEXPORT void JNICALL Java_com_saturn_player_NativeEngine_nativeDestroy(JNIEnv*, jobject) {
    gEngine.reset();
}

JNIEXPORT jboolean JNICALL Java_com_saturn_player_NativeEngine_nativeStart(JNIEnv*, jobject) {
    return gEngine && gEngine->start() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL Java_com_saturn_player_NativeEngine_nativeStop(JNIEnv*, jobject) {
    if (gEngine) gEngine->stop();
}

JNIEXPORT void JNICALL Java_com_saturn_player_NativeEngine_nativeSetSource(JNIEnv*, jobject, jint src) {
    if (!gEngine) return;
    gEngine->setSource(src == 0 ? saturn::AudioEngine::Source::Sine
                                : saturn::AudioEngine::Source::Player);
}

JNIEXPORT void JNICALL Java_com_saturn_player_NativeEngine_nativeSetSineHz(JNIEnv*, jobject, jfloat hz) {
    if (gEngine) gEngine->setSineFrequency(hz);
}

JNIEXPORT void JNICALL Java_com_saturn_player_NativeEngine_nativeSetGain(JNIEnv*, jobject, jfloat g) {
    if (gEngine) gEngine->setGain(g);
}

// --- Track Loading & Transport ---

JNIEXPORT jboolean JNICALL Java_com_saturn_player_NativeEngine_nativeLoadTrackPath(
    JNIEnv* env, jobject, jstring path) {
    if (!gEngine) return JNI_FALSE;
    return gEngine->loadTrackPath(jstringToStd(env, path)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_com_saturn_player_NativeEngine_nativeLoadTrackFd(
    JNIEnv* env, jobject, jint fd, jlong offset, jlong length, jstring hintExt) {
    if (!gEngine || fd < 0) return JNI_FALSE;
    // Duplicate fd so Kotlin can safely close its ParcelFileDescriptor immediately.
    const int dupFd = ::dup(static_cast<int>(fd));
    if (dupFd < 0) return JNI_FALSE;
    const bool ok = gEngine->loadTrackFd(dupFd, static_cast<int64_t>(offset),
                                         static_cast<int64_t>(length), true,
                                         jstringToStd(env, hintExt));
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_com_saturn_player_NativeEngine_nativePreloadNextFd(
    JNIEnv* env, jobject, jint fd, jlong offset, jlong length, jstring hintExt) {
    if (!gEngine || fd < 0) return JNI_FALSE;
    const int dupFd = ::dup(static_cast<int>(fd));
    if (dupFd < 0) return JNI_FALSE;
    const bool ok = gEngine->preloadNextFd(dupFd, static_cast<int64_t>(offset),
                                           static_cast<int64_t>(length), true,
                                           jstringToStd(env, hintExt));
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL Java_com_saturn_player_NativeEngine_nativeClearNextTrack(JNIEnv*, jobject) {
    if (gEngine) gEngine->clearNextTrack();
}

JNIEXPORT void JNICALL Java_com_saturn_player_NativeEngine_nativePlay(JNIEnv*, jobject) {
    if (gEngine) gEngine->playTrack();
}

JNIEXPORT void JNICALL Java_com_saturn_player_NativeEngine_nativePause(JNIEnv*, jobject) {
    if (gEngine) gEngine->pauseTrack();
}

JNIEXPORT void JNICALL Java_com_saturn_player_NativeEngine_nativeSeek(JNIEnv*, jobject, jdouble seconds) {
    if (gEngine) gEngine->seekSeconds(static_cast<double>(seconds));
}

JNIEXPORT void JNICALL Java_com_saturn_player_NativeEngine_nativeSetABLoop(
    JNIEnv*, jobject, jdouble startSec, jdouble endSec) {
    if (!gEngine) return;
    const double sr = gEngine->player().outputSampleRate();
    if (startSec >= 0.0 && endSec > startSec) {
        gEngine->player().transport().setABLoop(static_cast<int64_t>(startSec * sr),
                                                static_cast<int64_t>(endSec * sr));
    } else {
        gEngine->player().transport().clearABLoop();
    }
}

JNIEXPORT void JNICALL Java_com_saturn_player_NativeEngine_nativeGetTransportState(
    JNIEnv* env, jobject, jdoubleArray outArray) {
    // [state(0=stop,1=play,2=pause), posSec, durSec, transitions, endedFlag]
    if (!gEngine || !outArray) return;
    if (env->GetArrayLength(outArray) < 5) return;
    const int latency = gEngine->chain().totalLatencySamples();
    const auto& tr = gEngine->player().transport();
    jdouble vals[5] = {
        static_cast<jdouble>(static_cast<int>(tr.state())),
        tr.positionSeconds(latency),
        tr.durationSeconds(),
        static_cast<jdouble>(tr.trackTransitionCount()),
        gEngine->player().isEndOfTrackReached() ? 1.0 : 0.0
    };
    env->SetDoubleArrayRegion(outArray, 0, 5, vals);
}

// --- ParamStore & Presets ---

JNIEXPORT void JNICALL Java_com_saturn_player_NativeEngine_nativeSetParam(
    JNIEnv*, jobject, jint id, jfloat value) {
    if (gEngine) gEngine->setParam(static_cast<int>(id), static_cast<float>(value));
}

JNIEXPORT jfloat JNICALL Java_com_saturn_player_NativeEngine_nativeGetParam(
    JNIEnv*, jobject, jint id) {
    return gEngine ? gEngine->getParam(static_cast<int>(id)) : 0.0f;
}

JNIEXPORT jint JNICALL Java_com_saturn_player_NativeEngine_nativeGetParamCount(JNIEnv*, jobject) {
    return saturn::ParamStore::kCount;
}

JNIEXPORT jstring JNICALL Java_com_saturn_player_NativeEngine_nativeGetParamName(
    JNIEnv* env, jobject, jint id) {
    return env->NewStringUTF(saturn::ParamStore::metaByIndex(static_cast<int>(id)).key);
}

JNIEXPORT jstring JNICALL Java_com_saturn_player_NativeEngine_nativeExportPresetJson(
    JNIEnv* env, jobject) {
    if (!gEngine) return env->NewStringUTF("{}");
    return env->NewStringUTF(gEngine->params().exportJson().c_str());
}

JNIEXPORT jboolean JNICALL Java_com_saturn_player_NativeEngine_nativeImportPresetJson(
    JNIEnv* env, jobject, jstring json) {
    if (!gEngine) return JNI_FALSE;
    return gEngine->params().importJson(jstringToStd(env, json)) ? JNI_TRUE : JNI_FALSE;
}

// --- EQ ---

JNIEXPORT void JNICALL Java_com_saturn_player_NativeEngine_nativeSetEqBand(
    JNIEnv*, jobject, jint index, jint type, jfloat freqHz, jfloat gainDb, jfloat q, jboolean enabled) {
    if (!gEngine) return;
    gEngine->chain().eq().setBand(
        static_cast<int>(index),
        static_cast<saturn::BiquadType>(type),
        static_cast<float>(freqHz),
        static_cast<float>(gainDb),
        static_cast<float>(q),
        enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL Java_com_saturn_player_NativeEngine_nativeSetGraphicBand(
    JNIEnv*, jobject, jint index10, jfloat gainDb) {
    if (!gEngine) return;
    gEngine->chain().eq().setGraphicBand(static_cast<int>(index10), static_cast<float>(gainDb));
}

JNIEXPORT void JNICALL Java_com_saturn_player_NativeEngine_nativeResetEqFlat(JNIEnv*, jobject) {
    if (gEngine) gEngine->chain().eq().resetBandsFlat();
}

JNIEXPORT void JNICALL Java_com_saturn_player_NativeEngine_nativeGetEqCurve(
    JNIEnv* env, jobject, jfloatArray freqsHz, jfloatArray outDb) {
    if (!gEngine || !freqsHz || !outDb) return;
    const jsize n = env->GetArrayLength(freqsHz);
    if (n <= 0 || env->GetArrayLength(outDb) < n) return;
    std::vector<float> freqs(static_cast<size_t>(n));
    std::vector<float> db(static_cast<size_t>(n));
    env->GetFloatArrayRegion(freqsHz, 0, n, freqs.data());
    gEngine->chain().eq().getResponseCurve(freqs.data(), db.data(), static_cast<int>(n));
    env->SetFloatArrayRegion(outDb, 0, n, db.data());
}

// --- Convolver IR ---

JNIEXPORT void JNICALL Java_com_saturn_player_NativeEngine_nativeLoadConvolverIrFd(
    JNIEnv*, jobject, jint fd, jlong offset, jlong length) {
    if (!gEngine || fd < 0) return;
    gEngine->loadConvolverIrFdAsync(static_cast<int>(fd), static_cast<int64_t>(offset),
                                    static_cast<int64_t>(length));
}

JNIEXPORT void JNICALL Java_com_saturn_player_NativeEngine_nativeClearConvolverIr(JNIEnv*, jobject) {
    if (gEngine) gEngine->clearConvolverIr();
}

JNIEXPORT jboolean JNICALL Java_com_saturn_player_NativeEngine_nativeHasConvolverIr(JNIEnv*, jobject) {
    return gEngine && gEngine->chain().convolver().hasIr() ? JNI_TRUE : JNI_FALSE;
}

// --- Analyzer & Telemetry ---

JNIEXPORT jint JNICALL Java_com_saturn_player_NativeEngine_nativeGetAnalyzer(
    JNIEnv* env, jobject, jfloatArray outBins) {
    if (!gEngine || !outBins) return 0;
    const jsize n = env->GetArrayLength(outBins);
    if (n <= 0) return 0;
    std::vector<float> bins(static_cast<size_t>(n));
    const int written = gEngine->analyzer().computeSpectrumDb(bins.data(), static_cast<int>(n));
    env->SetFloatArrayRegion(outBins, 0, written, bins.data());
    return written;
}

JNIEXPORT void JNICALL Java_com_saturn_player_NativeEngine_nativeGetLevels(
    JNIEnv* env, jobject, jfloatArray out5) {
    // [peakL, peakR, rmsL, rmsR, limiterGrDb]
    if (!gEngine || !out5 || env->GetArrayLength(out5) < 5) return;
    const auto lv = gEngine->analyzer().readLevels();
    jfloat vals[5] = {lv.peakL, lv.peakR, lv.rmsL, lv.rmsR, lv.limiterGrDb};
    env->SetFloatArrayRegion(out5, 0, 5, vals);
}

JNIEXPORT jint JNICALL Java_com_saturn_player_NativeEngine_nativeGetSampleRate(JNIEnv*, jobject) {
    return gEngine ? gEngine->sampleRate() : 0;
}

JNIEXPORT jint JNICALL Java_com_saturn_player_NativeEngine_nativeGetAudioSessionId(JNIEnv*, jobject) {
    return gEngine ? gEngine->audioSessionId() : 0;
}

JNIEXPORT jint JNICALL Java_com_saturn_player_NativeEngine_nativeGetXruns(JNIEnv*, jobject) {
    return gEngine ? gEngine->deviceXruns() : -1;
}

JNIEXPORT void JNICALL Java_com_saturn_player_NativeEngine_nativeGetOutputInfo(
    JNIEnv* env, jobject, jfloatArray outArr) {
    // [sr, burst, bufSize, sharing(0=excl,1=shared), xruns, underruns, latencyFrames, perfLoad, ringFill]
    if (!gEngine || !outArr) return;
    const jsize len = env->GetArrayLength(outArr);
    if (len < 8) return;
    const auto oi = gEngine->outputInfo();
    jfloat vals[9] = {
        static_cast<float>(oi.sampleRate),
        static_cast<float>(oi.framesPerBurst),
        static_cast<float>(oi.bufferSizeFrames),
        static_cast<float>(oi.sharingMode),
        static_cast<float>(oi.xruns),
        static_cast<float>(oi.ringUnderruns),
        static_cast<float>(oi.latencyFrames),
        oi.perfLoad,
        oi.ringFillRatio
    };
    env->SetFloatArrayRegion(outArr, 0, len >= 9 ? 9 : 8, vals);
}

JNIEXPORT jstring JNICALL Java_com_saturn_player_NativeEngine_nativeGetTrackInfoJson(
    JNIEnv* env, jobject) {
    if (!gEngine) return env->NewStringUTF("{}");
    const auto info = gEngine->player().currentTrackInfo();
    std::ostringstream oss;
    oss << "{\"sampleRate\":" << info.sampleRate
        << ",\"channels\":" << info.channels
        << ",\"bits\":" << info.bitsPerSample
        << ",\"durationSec\":" << info.durationSeconds()
        << ",\"codec\":\"" << jsonEscape(info.codecName) << "\""
        << ",\"title\":\"" << jsonEscape(info.title) << "\""
        << ",\"artist\":\"" << jsonEscape(info.artist) << "\""
        << ",\"album\":\"" << jsonEscape(info.album) << "\""
        << ",\"rgTrackDb\":" << info.replayGainTrackDb
        << ",\"hasRgTrack\":" << (info.hasTrackGain ? "true" : "false")
        << "}";
    return env->NewStringUTF(oss.str().c_str());
}

// --- Signature Sound & Authored EQ Presets ---

JNIEXPORT void JNICALL Java_com_saturn_player_NativeEngine_nativeApplySignaturePreset(
    JNIEnv*, jobject, jint outputClass) {
    if (!gEngine) return;
    const int idx = std::clamp(static_cast<int>(outputClass), 0, static_cast<int>(saturn::OutputClass::Count) - 1);
    saturn::DspChain::applySignatureToParams(gEngine->params(), static_cast<saturn::OutputClass>(idx));
}

JNIEXPORT jfloat JNICALL Java_com_saturn_player_NativeEngine_nativeGetAbCompDb(JNIEnv*, jobject) {
    return gEngine ? gEngine->chain().loudnessMatcher().compensationGainDb() : 0.0f;
}

JNIEXPORT jfloat JNICALL Java_com_saturn_player_NativeEngine_nativeGetDetectedCliff(JNIEnv*, jobject) {
    return gEngine ? gEngine->chain().crystal().detectedCliffFactor() : 0.0f;
}

JNIEXPORT jint JNICALL Java_com_saturn_player_NativeEngine_nativeGetEqPresetCount(JNIEnv*, jobject) {
    return static_cast<jint>(saturn::getAllEqPresets10().size());
}

JNIEXPORT jstring JNICALL Java_com_saturn_player_NativeEngine_nativeGetEqPresetName(
    JNIEnv* env, jobject, jint index) {
    const auto& presets = saturn::getAllEqPresets10();
    if (index < 0 || static_cast<size_t>(index) >= presets.size()) {
        return env->NewStringUTF("Flat");
    }
    return env->NewStringUTF(presets[static_cast<size_t>(index)].name);
}

JNIEXPORT void JNICALL Java_com_saturn_player_NativeEngine_nativeApplyEqPreset(
    JNIEnv*, jobject, jint index) {
    if (!gEngine) return;
    const auto& presets = saturn::getAllEqPresets10();
    if (index < 0 || static_cast<size_t>(index) >= presets.size()) return;
    const auto& pr = presets[static_cast<size_t>(index)];
    auto& eq = gEngine->chain().eq();
    eq.resetBandsFlat();
    for (int i = 0; i < 10; ++i) {
        const saturn::BiquadType type = (i == 0) ? saturn::BiquadType::LowShelf
                                      : (i == 9) ? saturn::BiquadType::HighShelf
                                                 : saturn::BiquadType::Peaking;
        const float q = (type == saturn::BiquadType::Peaking) ? 1.414f : 0.707f;
        eq.setBand(i, type, saturn::kDefaultEq10Freqs[static_cast<size_t>(i)],
                   pr.gainsDb[static_cast<size_t>(i)], q, true);
    }
}

}  // extern "C"
