# SESSION LOG (newest first, max 5 lines per entry, keep latest 15)

## 2026-12-24 (session 9 — Sound V2 & simple navigation: S1, S2, N1, N2)
- Done: implemented S1 (capped auto-preamp, heavy DSP defaults OFF, limiter `-1.0 dBFS / 120 ms`, gain `1.0`, shared normal Oboe stream + `AudioEffect` session broadcasts), S2 (`Saturn V` earphone/speaker 10-band curves, subtle Space off on speaker, bit-exact all-zero Spatial Suite bypass, `engine_state_v2` migration, `autoOutputPreset=false`, route-follow until EQ edit, top-4 preset order), N1 (3-tab nav Library/Sound/Settings, removed drawer/`MoreSheetDialog`/Home/Playing/More, Songs/Albums/Artists/Folders/Playlists with Favourites & Recently added rows, Now Playing overflow Sleep/Car mode, Settings quick cards), N2 (single-page Sound screen + `SoundAdvancedScreen`).
- Verified: `bash tests/run_all.sh` **ALL PASS** (incl. `eq_test`, `effects_defaults_test`, `signature_sound_test` with `allZeroDiff=0.00e+00`, Signature chain **6.33% realtime**); **77/77** `ParamId` parity; **12/12** edited Kotlin files balanced; zero stale nav references.
- Next: commit/push to `main`, run GitHub Actions debug APK build, then run on-device listening & navigation checks.
- Issues: `.git` and Android SDK/NDK/Gradle/Java are absent in sandbox (commit/push, APK build, and device listening/UI checks unverified).

## 2026-12-19 (session 8 — Fix slider lag, wrong track on click/search, and seek skipping tracks)
- Done: fixed 4 root causes — (1) `PlayerCore` never cleared preloaded `mSlotB`/`mRingB`/`mNextReady` on track load and `renderRawFrames()` jumped to `mRingB` on any empty read during load or seek (now gated by atomic `mWaitingForDecoder` + `mCurrentEof`, `clearNextTrack()` wired via JNI, `IDecoder::atEof()` avoids false EOF on `MediaCodec` seek flush, `PlaybackService` syncs `lastTrackTransitions` & clamps seeks to `dur - 500 ms`); (2) `SettingSlider`/`GlassSlider`/`RotaryKnob` had no local drag state, fought `saturnCombinedClickable`, shifted layout on bubble popup, and wrote DataStore JSON + called `refreshDspSnapshot()` (77 JNIs) per drag pixel (now instant local drag state, `onValueCommit` on release, `patchDspSnapshot()` O(1), `pendingSeekSec` hold in `NowPlayingScreen`).
- Verified: added `tests/seek_and_load_race_test.cpp`; `bash tests/run_all.sh` **19/19 PASS** (`half=439.5Hz, nearEnd=439.6Hz, switch=216.8Hz, transitions=0`, Signature chain **4.40% realtime**); **41/41** JNI parity; all 7 modified Kotlin files balanced.
- Next: push to `main`, run GitHub Actions debug arm64 APK build (`build-apk.yml`), and verify sliders, search/track tap, and seeking on device.
- Issues: `.git` absent and no Android SDK/Gradle in sandbox (device verification pending CI build).

## 2026-12-19 (session 7 — Batch U Smooth, Fast, Alive U1–U13)
- Done: implemented U1–U12 (`Motion.kt`, `Press.kt`, global `NoIndication`, `isShrinkResources`, throttled polling/telemetry, EOF replay reset + retry, optimistic favourite/reaction hearts, sliding horizontal capsule nav pill, opaque-enough `MiniPlayer` + 56% modal scrims, pure-vector rotating `SaturnHero`, virtualized/debounced `SettingsScreen`, `TuneGuard.kt` 7-rule amber hint engine, first-ON master effects Signature defaults in `DspChain`, 9-slide `OnboardingScreen.kt`, rewritten `About` with verbatim licences and Wisdom Tower LAB credit) + 4 new tests (`eof_replay_test`, `effects_defaults_test`, `TuneGuardTest`, `ControlsLogicTest`).
- Verified: fixed `eof_replay_test` (`<algorithm>` + `Fft.cpp` link) and `effects_defaults_test` (`OutputClass` PascalCase); `bash tests/run_all.sh` **18/18 PASS** (Signature chain **4.45% realtime**); **77/77** `ParamId` parity (`SATURN_PARAM_LIST(X)` vs `NativeEngine.kt`, 0 mismatches); static audit clean (`41` KT balanced, `17` XML, `56` icons, 0 Compose 1.7 APIs); all About spec lines verified true (incl. 4×2 widget, 0 lines deleted).
- Next: push to `main`, run GitHub Actions debug arm64 APK build (`build-apk.yml`), then run the 10 device checks in `docs/STATUS.md`.
- Issues: `.git` absent in sandbox (commits/pushes skipped); Android SDK/NDK/Gradle absent so Kotlin/Compose/JVM unit tests/device checks remain unverified until CI/device.

## 2026-12-18 (session 6 — Batch N App Shell, Drawers, Settings, Icon & Splash)
- Done: added `copyBrandAssets` Gradle task + `androidx.core:core-splashscreen:1.0.1`, fallback vectors (`saturn_planet.xml`, `ic_launcher_monochrome.xml`, radial starred `ic_launcher_background.xml`), `ic_launcher_round.xml`, `Theme.Saturn.Starting`; built `Branding.kt` (`SaturnMark`, `OrbitLoader`, `TrackCoverFallback`, `SaturnEmptyState`), animated `SplashScreen.kt` (starfield, `SrcAtop` sweep, tracking wordmark, orbit loader, reduce-motion), `ShellComponents.kt` (`GlassTopBar`, tablet `GlassNavRail`, 304 dp `SaturnDrawerContent`, `MoreSheetDialog`, `MiniPlayerSoundPopover`, `QuitConfirmDialog`), 20 new `SaturnIcons`, upgraded 5-tab `GlassNavBar` (bass-reactive Saturn, Signature/scan badges) & swipeable `MiniPlayer`; extended `AppSettings`/`PresetStore` and rebuilt searchable 10-category `SettingsScreen` + `SettingsComponents` (tablet master-detail, Reset page, live charset preview, About); wired all into `MainActivity.kt`, `PlayerViewModel.kt`, `HomeScreen.kt`, `LibraryScreen.kt`, `SecondaryScreens.kt`.
- Verified: root PNGs match spec (`1400x627` / `432x432` RGBA); **17/17** res XML + Manifest valid; **14/14** Kotlin files balanced; **55** `SaturnIcons` defined with **0** missing; **77/77** `ParamId` parity; **28/28** CMake sources; `bash tests/run_all.sh` **16/16 PASS** (zero warnings).
- Next: run GitHub Actions debug APK build (`build-apk.yml`), fix any Gradle/Kotlin/Compose/NDK errors, and test splash/drawers/Settings/Signature listening on device.
- Issues: Android SDK/NDK/Gradle absent in sandbox (Compose, `copyBrandAssets`, `core-splashscreen`, and device UX unverified until CI/device).

## 2026-12-18 (session 5 — Batch S Signature Sound & Effect Modes)
- Done: wired `SignatureTables`, `SaturnPowerDsp`, `SaturnSpatialSuiteDsp`, `SaturnCrystalDsp`, `ReverbDsp`, `AgcDsp`, `LoudnessMatcher`, Balance & Mono into `ParamStore` (77 params), `DspChain`, `CMakeLists.txt` (28 `.cpp`), and `jni_bridge.cpp` (40 JNIs); built `tools/render_wav.cpp` and `tests/signature_sound_test.cpp`; updated `NativeEngine.kt`, `Models.kt`, `PresetStore.kt` (28 EQ presets, 4 slots × 5/10/15/20/31 × X2 ±20 dB), `PlaybackService.kt` (7 `OutputClass`es), `PlayerViewModel.kt`, `SoundScreen.kt` (Signature front sub-tab + loudness-matched A/B + one-tap Signature), `MainActivity.kt`.
- Fixed: added `<algorithm>` to `jni_bridge.cpp`; fixed `ReverbDsp::reset()` wet smoothing; tuned `SaturnSpatialSuiteDsp` ER taps to independent L/R wall arrivals with 7.5 kHz absorption so correlated mono signals externalize cleanly (`IACC mid < 0.90`).
- Verified: `bash tests/run_all.sh` passes **16/16** (zero warnings, full Signature chain **4.98% realtime**); `render_wav` runs **3.22% realtime** with **-0.13 dB** A/B LUFS delta; Python audit passes (77/77 params, 40/40 JNIs, 28/28 `.cpp`, 15/15 XMLs, 28/28 EQ names, zero RT hazards/banned names).
- Next: run GitHub Actions debug APK build (`build-apk.yml`), fix any Kotlin/Compose/Gradle compiler errors, and listening-test Signature presets on device.
- Issues: Android SDK/NDK/Gradle absent in sandbox; Kotlin/Compose compilation and hardware audio listening remain unverified until CI/device.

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
