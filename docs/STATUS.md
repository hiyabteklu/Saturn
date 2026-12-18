# STATUS (keep under ~60 lines; update every session)

**Last updated:** 2026-12-19
**Current phase:** Phase 1 — Native Audio Foundation (code written, awaiting first CI build)

## Next task (single)
Owner (one-time): on github.com/hiyabteklu/Saturn -> Add file -> Create new file, name it `.github/workflows/build-apk.yml`, paste the contents of `docs/ci/build-apk.yml`, commit. That starts the "Build debug APK" run (Actions tab). If it fails, paste the error log to the agent. If it passes, install the `saturn-debug-apk` artifact, press Play, and report: tone clean? xruns = 0?
Agent: fix any build errors first. Then finish Phase 1 by adding a ring-buffer playback path test (producer thread pushes a generated sine into `AudioEngine::ringBuffer()`, `Source::RingBuffer`, confirm `ringUnderruns()` stays 0).

## Verified vs unverified
- VERIFIED (host): `SpscRingBuffer` passes a 5M-sample two-thread test with 0 errors (`tests/ring_buffer_test.cpp`).
- UNVERIFIED: the Android/NDK/Oboe code has **never been compiled** (agent sandbox has no Android SDK/network). Expect possible small compile fixes (Oboe 1.9.3 API names, Gradle/AGP versions).
- UNVERIFIED: audible quality, xruns on device.

## Phase checklist (summary; details in ROADMAP.md)
- [~] P1 Native foundation: skeleton + Oboe sine written; ring buffer done+host-tested; device verification pending
- [ ] P2 FFmpeg decoder, resample to float32, gapless, seek
- [ ] P3 Biquad (double), 20-band EQ, ReplayGain, lookahead limiter
- [ ] P4 Crystalizer/BBE, AM3D bass+widener, Bongiovi compander, convolution
- [ ] P5 Media3 service, Compose UI, spectrum analyzer, presets

## File map
- `ROADMAP.md` — master plan
- `AGENTS.md` — agent rules; `CLAUDE.md` — pointer to it
- `docs/STATUS.md`, `docs/SESSION_LOG.md` — state + history
- `docs/ci/build-apk.yml` — APK workflow template (owner copies to `.github/workflows/`)
- `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/wrapper/gradle-wrapper.properties` — Gradle (AGP 8.5.2, Kotlin 1.9.24, Gradle 8.7; no wrapper jar, CI uses setup-gradle)
- `app/build.gradle.kts` — module config, arm64-v8a only, Oboe 1.9.3 via prefab, CMake 3.22.1
- `app/src/main/AndroidManifest.xml` — single launcher activity
- `app/src/main/cpp/CMakeLists.txt` — builds `libsaturn_engine.so`
- `app/src/main/cpp/engine/SpscRingBuffer.h` — lock-free SPSC ring buffer (decoder -> audio callback)
- `app/src/main/cpp/engine/AudioEngine.h/.cpp` — Oboe float32 stereo stream, sine + ring-buffer sources, smoothed gain, auto-reopen on disconnect
- `app/src/main/cpp/jni_bridge.cpp` — JNI functions for `NativeEngine`
- `app/src/main/java/com/saturn/player/NativeEngine.kt` — Kotlin JNI wrapper
- `app/src/main/java/com/saturn/player/MainActivity.kt` — test screen: play/stop, frequency, volume, sample rate + xruns readout
- `tests/ring_buffer_test.cpp` — host test for the ring buffer

## Decisions / defaults chosen
- Package `com.saturn.player`, minSdk 26, targetSdk 34, arm64-v8a only (phone + fast CI). Add x86_64 only if an emulator is needed.
- Plain Android `Activity` (no Compose yet) to keep Phase 1 minimal; Compose arrives in Phase 5.
- Default gain 0.2, volume slider capped at 0.5 for test tone.

## Known issues
- Agent connector gets 403 writing `.github/workflows/*`; workflow must be added by the owner via the web UI.

## Plan changes (dated)
- 2026-12-19: owner works from a phone, so a GitHub Actions APK build is the build/test loop.
