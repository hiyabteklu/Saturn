# STATUS (keep under ~60 lines; update every session)

**Last updated:** 2026-12-19
**Current phase:** Batches A–E + **Batch S (Signature Sound)** + **Batch N (App Shell, Drawers, Complete Settings, Saturn Icon & Animated Splash)** implemented and host-verified. **Batch U (Smooth, Fast, Alive) is planned and ready to implement in one pass.**

## Next task (single)
Implement **Batch U** exactly as written in `docs/BATCH_U_PLAN.md` (work items U1 to U13, in the priority order given there, one commit per work item). The owner authorized a single pass: the "about 5 files per task" limit is lifted for this batch only. Read that plan file fully, then work. Afterwards: push, run GitHub Actions (`build-apk.yml` -> `saturn-debug-apk`), fix any compile errors, and do the device checks listed at the end of the plan.

## Verified vs unverified
- **VERIFIED (host `g++ -std=c++17 -O2 -Wall -Wextra -pthread`, `bash tests/run_all.sh`)**: **16/16 PASS**, zero warnings (full Signature chain **5.75% realtime**, ABcomp `-0.43 dB`, bit-perfect diff `0.00e+00`, limiter ceiling honored).
- **VERIFIED (Batch N assets & static audit)**:
  - Root brand PNGs verified: `saturn_planet.png` (`1400x627` RGBA), `ic_launcher_foreground.png` (`432x432` RGBA), `ic_launcher_monochrome.png` (`432x432` RGBA). Fallback vector drawables (`saturn_planet.xml`, `ic_launcher_foreground.xml`, `ic_launcher_monochrome.xml`, `ic_launcher_background.xml`) + adaptive icons (`ic_launcher.xml`, `ic_launcher_round.xml`) verified.
  - **17/17** res XML + `AndroidManifest.xml` parse cleanly; **14/14** Kotlin files have balanced `{}`/`()`; **55** `SaturnIcons` defined with **0** missing references; **77/77** `ParamId` parity; **28/28** `CMakeLists.txt` `.cpp` sources exist.
- **UNVERIFIED (no Android SDK/NDK/Gradle in sandbox)**: Kotlin/Compose/Room(`kapt`)/Media3/Oboe/`core-splashscreen`/`mediandk` compilation, `copyBrandAssets` Gradle task execution, JVM unit tests, runtime splash handoff/drawer/tablet layout/contrast/60 fps smoothness, BT/exclusive MMAP latency, and device listening calibration.
- **Reported by owner on device (2026-12-19, to be fixed by Batch U)**: laggy UI; favorite and reaction heart do nothing; some toggles do not flip back; nav items render as tall circles; hard square press highlight; mini player text overlaps content beneath; red decoding error when pressing Play after a track ended; Settings feels heavy.

## Audio callback RT review checklist (`AudioEngine::onAudioReady`)
- [x] No heap allocation (`new`, `malloc`, `std::vector` resize; `mAbPreBuf` preallocated in `prepare()`)
- [x] No mutex/locks or blocking I/O
- [x] No JNI calls or Android logging
- [x] Lock-free SPSC ring buffer & atomic parameter reads with 10–30 ms smoothing
- [x] Default gain `0.2f`, Lookahead Limiter always last, NaN/denormal guards

## Phase checklist (summary; details in ROADMAP.md)
- [~] P1–P4 Native foundation, decoders, core DSP, psychoacoustics + WSOLA `TimeStretch` (host-tested; device pending)
- [~] **Batch S** `SignatureTables`, `SaturnPowerDsp`, `SaturnSpatialSuiteDsp`, `SaturnCrystalDsp`, `ReverbDsp`, `AgcDsp`, `LoudnessMatcher`, 4 EQ slots × 5/10/15/20/31 × X2 ±20 dB × 28 presets, Signature UI + loudness-matched A/B, `tools/render_wav.cpp` (host-tested; CI/device pending)
- [~] **Batch N** `copyBrandAssets` + fallback vectors + adaptive/monochrome icons, `core-splashscreen` + animated `SplashScreen`, `SaturnMark`/`OrbitLoader`/`TrackCoverFallback`, `GlassTopBar`, 5-tab `GlassNavBar` (bass-reactive Saturn, Signature dot, More sheet), tablet `GlassNavRail`, `MiniPlayer` (swipes + long-press popover), left `ModalNavigationDrawer` + Quit confirm, searchable 10-category `SettingsScreen` (written; CI/device pending)
- [ ] **Batch U** (see `docs/BATCH_U_PLAN.md`): U1 speed, U2 broken controls, U3 end-of-track replay, U4 iOS-like press/motion, U5 capsule nav, U6 overlay fix, U7 vector Saturn hero, U8 Settings, U9 Tune Guard, U10 effects-on defaults, U11 onboarding, U12 About rewrite
- [~] P5 Media3 `PlaybackService`, Room/MediaStore, playlists/M3U, lyrics, presets, 4×2 widget (written; CI/device pending)
- [~] P6 Release guide, optional FFmpeg scripts/CI template, `README.md`, `KNOWN_LIMITATIONS.md`

## File map (key groups)
- **Native C++ (`app/src/main/cpp/`)**: `CMakeLists.txt` (28 sources), `jni_bridge.cpp` (40 JNI funcs); `engine/` (`ParamStore` [77 params], `AudioEngine`, `PlayerCore`, `AnalyzerTap`, `Transport`, `SpscRingBuffer.h`); `decode/`; `dsp/` (incl. `SignatureTables`, `SaturnPowerDsp`, `SaturnSpatialSuiteDsp`, `SaturnCrystalDsp`, `ReverbDsp`, `AgcDsp`, `LoudnessMatcher.h`).
- **Tools / Tests**: `tools/render_wav.cpp`; `tests/run_all.sh` + 16 `*_test.cpp`; 3 JUnit tests under `app/src/test/`.
- **Branding / Res**: root `saturn_planet.png`, `ic_launcher_foreground.png`, `ic_launcher_monochrome.png` copied by `copyBrandAssets` in `app/build.gradle.kts`; fallback vectors in `res/drawable/`; `res/mipmap-anydpi-v26/{ic_launcher,ic_launcher_round}.xml`; `Theme.Saturn.Starting` in `res/values/themes.xml`.
- **UI (`ui/`)**: `PlayerViewModel.kt`, `theme/`, `icons/SaturnIcons.kt` (55 icons), `components/{Glass,Controls,Visualizers,Branding,Chrome,ShellComponents}.kt`, `screens/{SplashScreen,HomeScreen,LibraryScreen,DetailScreens,NowPlayingScreen,SoundScreen,SettingsComponents,SettingsScreen,SecondaryScreens}.kt`, `MainActivity.kt`.
- **Batch U plan**: `docs/BATCH_U_PLAN.md` (new; add `theme/Motion.kt`, `components/Press.kt`, `TuneGuard.kt`, `screens/OnboardingScreen.kt` to this map when created).
- **Preview Server (AI Studio)**: `package.json`, `server.mjs`, `preview/index.html` (port 3000 companion; do not remove).

## Known issues & decisions
- Release signing in `app/build.gradle.kts` uses debug signing placeholder until GitHub Secrets keystore is wired.
- `FfmpegDecoder` is stubbed unless built with `-DSATURN_FFMPEG=ON` and libs from `scripts/build_ffmpeg_android.sh`.
- All 3 Signature engines default to `0.0` (bypassed) until **Apply Signature** or an engine switch is toggled. Batch U item U10 changes this: turning the master effects switch on applies the Signature default profile.
- Wi-Fi transfer server & playlist auto-backup UI settings are persisted; embedded `ServerSocket` service runner and `DsdDecoder`/`PitchShiftDsp` remain follow-ups for Batch C/C2 if desired.
