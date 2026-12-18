#include <jni.h>

#include <memory>

#include "AudioEngine.h"

namespace {
std::unique_ptr<saturn::AudioEngine> gEngine;
}

extern "C" {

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

JNIEXPORT void JNICALL Java_com_saturn_player_NativeEngine_nativeSetSineHz(JNIEnv*, jobject, jfloat hz) {
    if (gEngine) gEngine->setSineFrequency(hz);
}

JNIEXPORT void JNICALL Java_com_saturn_player_NativeEngine_nativeSetGain(JNIEnv*, jobject, jfloat g) {
    if (gEngine) gEngine->setGain(g);
}

JNIEXPORT jint JNICALL Java_com_saturn_player_NativeEngine_nativeGetSampleRate(JNIEnv*, jobject) {
    return gEngine ? gEngine->sampleRate() : 0;
}

JNIEXPORT jint JNICALL Java_com_saturn_player_NativeEngine_nativeGetXruns(JNIEnv*, jobject) {
    return gEngine ? gEngine->deviceXruns() : -1;
}

}  // extern "C"
