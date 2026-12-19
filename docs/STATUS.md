# STATUS (keep under ~60 lines; update every session)

**Last updated:** 2026-12-19
**Current phase:** **Batch U (Smooth, Fast, Alive, U1–U13) implemented** on top of Batches A–E, Batch S (Signature Sound), and Batch N (App Shell, Drawers, Settings, Icon & Splash). Host C++ tests pass 18/18; Android/Kotlin/Compose build and device checks pending CI.

## Next task (single)
Push changes to `main`, run GitHub Actions (`build-apk.yml` -> `saturn-debug-apk`), fix any Gradle/Kotlin/Compose/NDK compile errors, then run the 10 device checks:
1) scroll Library and Settings, no stutter; 2) favorite and heart toggle on/off and persist; 3) every switch flips back; 4) play to the end, press Play, restarts silently; 5) nav shows horizontal pill that glides; 6) mini player never shows text through it; 7) Saturn spins on play, eases on pause; 8) Tune Guard hint appears when stacking bass boosts; 9) first run shows 9 slides; 10) About reads clean and licences are intact.

## Verified vs unverified
- **VERIFIED (host `g++ -std=c++17 -O2 -Wall -Wextra -pthread`, `bash tests/run_all.sh`)**: **19/19 PASS** (incl. `eof_replay_test`, `effects_defaults_test`, and new `seek_and_load_race_test` [half=439.5Hz, nearEnd=439.6Hz, switch=216.8Hz, transitions=0]; full Signature chain **4.40% realtime**, ABcomp `-0.43 dB`, bit-perfect diff `0.00e+00`, limiter ceiling honored).
- **VERIFIED (static audit)**:
  - **77/77** `ParamId` ordinal parity (`SATURN_PARAM_LIST(X)` in `engine/ParamStore.h` vs `NativeEngine.kt`, 0 mismatches); **41/41** JNI symbols matched.
  - **17** res XML + `AndroidManifest.xml` parse cleanly; **41** Kotlin files balanced `{}`/`()`; **56** `SaturnIcons` defined (0 missing refs); all `CMakeLists.txt` `.cpp` sources exist; exactly **1** `OnboardingScreen` definition; zero forbidden Compose 1.7 APIs (`beyondViewportPageCount`, `animateItem(`, `material.icons.Icons`); `4×2` widget spec confirmed in `res/xml/saturn_widget_info.xml`.
  - Root brand PNGs (`saturn_planet.png`, `ic_launcher_foreground.png`, `ic_launcher_monochrome.png`) + fallback vectors + adaptive icons intact.
- **UNVERIFIED (no Android SDK/NDK/Gradle in sandbox)**: Kotlin/Compose/Room(`kapt`)/Media3/Oboe/`core-splashscreen`/`mediandk`/`lifecycle-runtime-compose` compilation, `copyBrandAssets` Gradle task, `isShrinkResources = true` release build, JVM unit tests (`TuneGuardTest`, `ControlsLogicTest`, + existing 3), runtime animations/sliders/seek/track-switch/search-play on device, BT/MMAP latency, and device listening calibration.

## Audio callback RT review checklist (`AudioEngine::onAudioReady`)
- [x] No heap allocation (`new`, `malloc`, `std::vector` resize; `mAbPreBuf` preallocated in `prepare()`)
- [x] No mutex/locks or blocking I/O
- [x] No JNI calls or Android logging
- [x] Lock-free SPSC ring buffer & atomic parameter reads with 10–30 ms smoothing
- [x] Default gain `0.2f`, Lookahead Limiter always last, NaN/denormal guards

## Phase checklist (summary; details in ROADMAP.md)
- [~] P1–P4 Native foundation, decoders, core DSP, psychoacoustics + WSOLA `TimeStretch` (host-tested; device pending)
- [~] **Batch S** Signature engines, `ReverbDsp`, `AgcDsp`, `LoudnessMatcher`, 4 EQ slots × 5/10/15/20/31 × X2 ±20 dB × 28 presets, Signature UI + loudness-matched A/B, `tools/render_wav.cpp` (host-tested; CI/device pending)
- [~] **Batch N** `copyBrandAssets` + fallback vectors + adaptive/monochrome icons, `core-splashscreen` + animated `SplashScreen`, drawers, 5-tab nav/tablet rail, searchable 10-category `SettingsScreen` (written; CI/device pending)
- [~] **Batch U** U1 speed/polling/shrinkResources, U2 favourite/reaction heart/toggle fixes, U3 EOF replay fix + retry, U4 shared `Motion.kt` + `Press.kt` + global `NoIndication`, U5 horizontal gliding capsule nav pill, U6 opaque-enough `MiniPlayer` + scrims/toast order, U7 pure-vector rotating `SaturnHero`, U8 virtualized/debounced `SettingsScreen`, U9 `TuneGuard` engine + amber pill, U10 first-ON master effects defaults, U11 9-slide `OnboardingScreen`, U12 rewritten `About` (written; host-tested; CI/device pending)
- [~] P5 Media3 `PlaybackService`, Room/MediaStore, playlists/M3U, lyrics, presets, 4×2 widget (written; CI/device pending)
- [~] P6 Release guide, optional FFmpeg scripts/CI template, `README.md`, `KNOWN_LIMITATIONS.md`

## File map (key groups)
- **Native C++ (`app/src/main/cpp/`)**: `CMakeLists.txt` (28 sources), `jni_bridge.cpp` (40 JNI funcs); `engine/` (`ParamStore.h/.cpp` [77 params], `AudioEngine`, `PlayerCore`, `AnalyzerTap`, `Transport`, `SpscRingBuffer.h`); `decode/`; `dsp/` (incl. `DspChain` [`requestReset`, `toggleMasterEffects`, `effectsSeeded`], `SignatureTables`, `SaturnPowerDsp`, `SaturnSpatialSuiteDsp`, `SaturnCrystalDsp`, `ReverbDsp`, `AgcDsp`, `LoudnessMatcher.h`).
- **Tools / Tests**: `tools/render_wav.cpp`; `tests/run_all.sh` + 18 `*_test.cpp` (incl. `eof_replay_test.cpp`, `effects_defaults_test.cpp`); 5 JUnit tests under `app/src/test/` (incl. `TuneGuardTest.kt`, `ControlsLogicTest.kt`).
- **Branding / Res**: root `saturn_planet.png`, `ic_launcher_foreground.png`, `ic_launcher_monochrome.png` (`copyBrandAssets`); fallback vectors; `res/mipmap-anydpi-v26/{ic_launcher,ic_launcher_round}.xml`; `res/xml/saturn_widget_info.xml` (4×2); `Theme.Saturn.Starting`.
- **UI (`app/src/main/java/com/saturn/player/ui/`)**: `PlayerViewModel.kt`, `TuneGuard.kt` (plain-Kotlin rule engine + amber `GuardHint` pill), `theme/{...,Motion.kt}`, `icons/SaturnIcons.kt` (56 icons incl. `StarFilled`), `components/{Glass,Controls,Visualizers,Branding,Chrome,ShellComponents,Press.kt}`, `screens/{SplashScreen,OnboardingScreen.kt,HomeScreen,LibraryScreen,DetailScreens,NowPlayingScreen,SoundScreen,SettingsComponents,SettingsScreen,SecondaryScreens}.kt`, `MainActivity.kt`.
- **Preview Server (AI Studio)**: `package.json`, `server.mjs`, `preview/index.html` (port 3000 companion; do not remove).

## Known issues & decisions
- Release signing in `app/build.gradle.kts` uses debug signing placeholder until GitHub Secrets keystore is wired.
- `FfmpegDecoder` is stubbed unless built with `-DSATURN_FFMPEG=ON` and libs from `scripts/build_ffmpeg_android.sh`.
- **Effects defaults (U10):** Turning the master effects switch ON for the first time seeds the Signature default profile (Power/Spatial/Crystal on, room/convolver off, AGC on, A/B loudness match on, limiter on, EQ on, keeping `OutputGain` at `0.2f`). Subsequent OFF→ON toggles restore the user's edits.
- Reaction hearts are persisted in DataStore (`PresetStore`) to keep the Room v1 schema unchanged; `effectsDefaultsSeeded` is persisted in both C++ `DspChain` and DataStore.
- `.git` is absent in this sandbox, so commits/pushes must be made by the owner from their environment.
- Wi-Fi transfer server & playlist auto-backup UI settings are persisted; embedded `ServerSocket` service runner and `DsdDecoder`/`PitchShiftDsp` remain follow-ups for Batch C/C2 if desired.
