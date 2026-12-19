# SESSION LOG (newest first, max 5 lines per entry, keep latest 15)

## 2026-12-18 (session 4 — Batches C, D, E)
- Done: added C++ WSOLA `TimeStretch` + `ringFillRatio` profiler + `time_stretch_test`/`gapless_test`; finished Batch C (`PresetStore`, `SaturnPlayer`, `PlaybackService`, `PlayerViewModel`, 3 JUnit tests); built Batch D Silver + Navy Glass Compose UI (`SaturnColors/Type/Theme`, custom `SaturnIcons`, `Glass`, `RotaryKnob`/`GlassSwitch`/`GlassSlider`/`TransportButtons`, `SpectrumView`/`MeterView`/`EqCurveView`, `ChainStrip`/`GlassNavBar`/`MiniPlayer`/`TrackRow`, all screens, adaptive icon + monochrome notification icon + 4×2 `RemoteViews` widget); added Batch E (`build_ffmpeg_android.sh`, `build-ffmpeg.yml`, `RELEASE.md`, `KNOWN_LIMITATIONS.md`, `README.md`).
- Fixed: resized `NativeEngine.outputBuf` to `FloatArray(9)` and added `ringFillRatio` field; added `isSpecified` import in `Visualizers.kt`; used `rememberUpdatedState` in `RotaryKnob`; wired `@style/Theme.Saturn` and `@string/app_name` in manifest.
- Verified: `bash tests/run_all.sh` passes **15/15** (zero warnings); Python static audit passes (38/38 ParamIds, 34/34 JNIs, 22/22 CMake `.cpp`, 15/15 XMLs, zero RT hazards, zero banned M3 hex/deps).
- Next: run GitHub Actions debug APK build (`build-apk.yml`), fix any Kotlin/Compose/Gradle compiler errors pasted by owner, test on device.
- Issues: Android SDK/NDK/Gradle absent in sandbox (all Kotlin/Compose/XML/MediaCodec paths uncompiled until CI); FFmpeg remains stubbed behind `-DSATURN_FFMPEG=ON`.

## 2026-12-18 (session 3 — Batch A + Batch B)
- Done: implemented full native engine core (ParamStore, DspChain, Smoothed, Biquad, ParametricEq, Fft, LookaheadLimiter, Dither, AnalyzerTap, Transport, PlayerCore, WavDecoder, MediaCodecDecoder, FfmpegDecoder stub, Resampler, ReplayGain) and all psychoacoustic modules (ClarityDsp, SubBassDsp, SpatialDsp, DynamicsDsp, ConvolverDsp + async IR worker), plus full JNI bridge, NativeEngine.kt, extended MainActivity debug workbench, and 13 host tests.
- Verified: `bash tests/run_all.sh` passes 13/13 with zero `-Wall -Wextra` warnings; Python checks confirm 38/38 ParamIds, 34/34 JNI symbols, 21/21 CMake `.cpp` sources match.
- Next: owner checks GitHub Actions debug APK build and tests on phone; proceed to Batch C (Media3 PlaybackService, Room/MediaStore, library, playlists, lyrics, speed).
- Issues: Android/NDK/Oboe/Kotlin build still unverified on CI/device; FfmpegDecoder is a stub behind `-DSATURN_FFMPEG=ON`.

## 2026-12-19 (session 2)
- Done: Gradle/CMake/JNI skeleton, Oboe sine engine, SPSC ring buffer (host-tested), test activity, APK workflow template, AGENTS.md updated.
- Next: owner adds workflow via web UI; check first Actions build; fix compile errors; device test; ring-buffer playback path.
- Issues: Android code never compiled yet; connector cannot write .github/workflows (403).

## 2026-12-19 (session 1)
- Done: pushed ROADMAP.md, AGENTS.md, CLAUDE.md, STATUS.md, SESSION_LOG.md.
- Next: Phase 1 skeleton.

## Older
- (none)
