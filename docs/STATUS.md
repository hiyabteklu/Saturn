# STATUS (keep under ~60 lines; update every session)

**Last updated:** 2026-12-18
**Current phase:** Batches A–E implemented (native C++ DSP + WSOLA + Media3 service + Room/MediaStore + Silver & Navy Glass Compose UI + widget + FFmpeg scripts + docs). Ready for GitHub Actions CI APK build & device test.

## Next task (single)
Push all changes, run GitHub Actions (`build-apk.yml` -> `saturn-debug-apk`), paste any Kotlin/Compose/Gradle/NDK compiler errors if any, and test playback + DSP + UI on an Android device.

## Verified vs unverified
- **VERIFIED (host `g++ -std=c++17 -O2 -Wall -Wextra -pthread`, `bash tests/run_all.sh`)**: **15/15 PASS**, zero warnings:
  - `ring_buffer_test`, `biquad_test`, `eq_test`, `limiter_test`, `fft_test`, `clarity_test`, `sub_bass_test`, `spatial_test`, `dynamics_test`, `convolver_test`, `resampler_test`, `wav_decoder_test`, `time_stretch_test` (bypassDiff=0, 1.5x/0.5x ratios, smooth overlap), `gapless_test` (concat gapErr=0, seekExact, xfadeEnergy=1.000, jsonV1), `chain_test` (bitPerfectDiff=0, limiter ceiling honored, RG, JSON).
- **VERIFIED (static Python audit)**: 38/38 `ParamId` ordinals match `ParamStore.h` <-> `NativeEngine.kt`; 34/34 JNI symbols match 1-to-1; 22/22 `.cpp` sources in `CMakeLists.txt`; 15/15 XML files parse cleanly; all manifest & `R.*` refs exist; zero brace skew across 31 Kotlin files; zero RT hazards in `AudioEngine::onAudioReady`; zero banned M3 hex colors / dependencies (`material-icons-extended`, `haze`, `glance`).
- **UNVERIFIED (no Android SDK/NDK/Gradle in sandbox)**: Kotlin/Compose/Room(`kapt`)/Media3/Oboe/`mediandk` compilation, JVM unit tests (`QueueManagerTest`, `M3uParserTest`, `LrcParserTest`), runtime layout/contrast/60 fps smoothness, BT/exclusive MMAP audio latency, and `MediaCodecDecoder` device codec coverage.

## Audio callback RT review checklist (`AudioEngine::onAudioReady`)
- [x] No heap allocation (`new`, `malloc`, `std::vector` resize)
- [x] No mutex/locks or blocking I/O
- [x] No JNI calls or Android logging
- [x] Lock-free SPSC ring buffer & atomic parameter reads with 10–30 ms smoothing
- [x] Default gain `0.2f`, Lookahead Limiter always last, NaN/denormal guards

## Phase checklist (summary; details in ROADMAP.md)
- [~] P1–P4 Native foundation, decoders, core DSP, psychoacoustics + WSOLA `TimeStretch` (host-tested; device pending)
- [~] P5 Media3 `PlaybackService`, Room/MediaStore, playlists/M3U, lyrics, presets, Silver + Navy Glass Compose UI, 4×2 widget (written; CI/device pending)
- [~] P6 Release guide, optional FFmpeg scripts/CI template, `README.md`, `KNOWN_LIMITATIONS.md`

## File map (key groups)
- **Native C++ (`app/src/main/cpp/`)**: `CMakeLists.txt` (22 sources), `jni_bridge.cpp` (34 JNI funcs); `engine/` (`SpscRingBuffer.h`, `ParamStore`, `AnalyzerTap`, `Transport`, `PlayerCore`, `AudioEngine`); `decode/` (`IDecoder.h`, `ReplayGain`, `Resampler`, `WavDecoder`, `MediaCodecDecoder`, `FfmpegDecoder` stub); `dsp/` (`DspModule.h`, `Smoothed.h`, `Dither.h`, `LinkwitzRiley4.h`, `Fft`, `Biquad`, `ParametricEq`, `LookaheadLimiter`, `DspChain`, `ClarityDsp`, `SubBassDsp`, `SpatialDsp`, `DynamicsDsp`, `ConvolverDsp`, `TimeStretch`).
- **Data / Prefs / Service**: `NativeEngine.kt`, `data/{Models,SaturnDatabase,MediaStoreScanner,M3uParser,LrcParser}.kt`, `prefs/PresetStore.kt`, `service/{QueueManager,SaturnPlayer,PlaybackService}.kt`, `widget/SaturnWidgetProvider.kt`.
- **UI (`ui/`)**: `PlayerViewModel.kt`, `theme/{SaturnColors,SaturnType,SaturnTheme}.kt`, `icons/SaturnIcons.kt`, `components/{Glass,Controls,Visualizers,Chrome}.kt`, `screens/{HomeScreen,LibraryScreen,DetailScreens,NowPlayingScreen,SoundScreen,SettingsScreen,SecondaryScreens}.kt`, `MainActivity.kt`.
- **Resources (`app/src/main/res/`)**: `values/{strings,themes}.xml`, `mipmap-anydpi-v26/ic_launcher.xml`, `drawable/{ic_launcher_background,ic_launcher_foreground,ic_stat_saturn,ic_widget_*,widget_bg,widget_art_frame}.xml`, `layout/widget_saturn.xml`, `xml/saturn_widget_info.xml`.
- **Tests / Build / Docs**: `tests/run_all.sh` + 15 `*_test.cpp`; `app/src/test/java/com/saturn/player/{QueueManager,M3uParser,LrcParser}Test.kt`; `app/proguard-rules.pro`; `scripts/build_ffmpeg_android.sh`; `docs/ci/{build-apk,build-ffmpeg}.yml`; `docs/{DESIGN,RELEASE,KNOWN_LIMITATIONS,STATUS,SESSION_LOG}.md`; `README.md`.
- **Preview Server (AI Studio)**: `package.json`, `server.mjs`, `preview/index.html` (port 3000 companion status workbench; do not remove).

## Known issues & decisions
- Release signing in `app/build.gradle.kts` uses debug signing placeholder until GitHub Secrets keystore is wired (see `docs/RELEASE.md`).
- `FfmpegDecoder` is stubbed unless built with `-DSATURN_FFMPEG=ON` and libs from `scripts/build_ffmpeg_android.sh`.
- Uses bundled `kotlin("kapt")` for Room 2.6.1 with Kotlin 1.9.24 (avoids KSP version mismatch on CI).
- Fixed `NativeEngine.outputBuf` size from `8` to `9` and added `ringFillRatio` property to `OutputInfo`.
