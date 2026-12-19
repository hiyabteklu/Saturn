# STATUS (keep under ~60 lines; update every session)

**Last updated:** 2026-12-18
**Current phase:** Batches A–E + **Batch S (Signature Sound & Effect Modes)** implemented and host-verified. Ready for GitHub Actions CI APK build & device listening test.

## Next task (single)
Push all changes, run GitHub Actions (`build-apk.yml` -> `saturn-debug-apk`), fix any Kotlin/Compose/Gradle/NDK compiler errors if any, and run a listening A/B check on an Android device using the **Signature** page and `tools/render_wav.cpp`.

## Verified vs unverified
- **VERIFIED (host `g++ -std=c++17 -O2 -Wall -Wextra -pthread`, `bash tests/run_all.sh`)**: **16/16 PASS**, zero warnings:
  - `ring_buffer_test`, `biquad_test`, `eq_test`, `limiter_test`, `fft_test`, `clarity_test`, `sub_bass_test`, `spatial_test`, `dynamics_test`, `convolver_test`, `resampler_test`, `wav_decoder_test`, `time_stretch_test`, `gapless_test`, `signature_sound_test` (7 outputs, 9 Power, 4 Crystal, 6 Reverb, 7 Spatial presets, 28 EQ presets, `SaturnPowerDsp` contour quiet=6.10 vs loud=1.00 dB & H2/F1=0.009, `SaturnSpatialSuiteDsp` IACC mid<0.90 / Z-Bass harm=0.30 / speaker 25Hz=0.20x, `SaturnCrystalDsp` cliff lossy=1.00 vs fullBw=0.00, `ReverbDsp` decay & dry bit-exact, `AgcDsp` quiet boost & silence gate, full Signature chain peak=0.9661 & **CPU=4.98% realtime**), `chain_test` (bitPerfectDiff=0, limiter ceiling honored, RG, JSON).
- **VERIFIED (`tools/render_wav.cpp`)**: compiled cleanly with `-Wall -Wextra`, rendered 1.00 s @ 48 kHz (`--output-class 1 --signature --ab-match`) in 0.032 s (**3.22% realtime**), LUFS delta **-0.13 dB**.
- **VERIFIED (static Python audit)**: **77/77** `ParamId` ordinals match `ParamStore.h` <-> `NativeEngine.kt`; **40/40** JNI symbols match 1-to-1; **28/28** `.cpp` sources in `CMakeLists.txt`; **15/15** XML files parse cleanly; **28/28** EQ preset names match C++ <-> Kotlin; zero banned commercial names/TODOs/FIXMEs; zero RT hazards in `AudioEngine::onAudioReady`; balanced delimiters across all 7 modified Kotlin files.
- **UNVERIFIED (no Android SDK/NDK/Gradle in sandbox)**: Kotlin/Compose/Room(`kapt`)/Media3/Oboe/`mediandk` compilation, JVM unit tests, runtime layout/contrast/60 fps smoothness, BT/exclusive MMAP latency, and device listening calibration.

## Audio callback RT review checklist (`AudioEngine::onAudioReady`)
- [x] No heap allocation (`new`, `malloc`, `std::vector` resize; `mAbPreBuf` preallocated in `prepare()`)
- [x] No mutex/locks or blocking I/O
- [x] No JNI calls or Android logging
- [x] Lock-free SPSC ring buffer & atomic parameter reads with 10–30 ms smoothing
- [x] Default gain `0.2f`, Lookahead Limiter always last, NaN/denormal guards

## Phase checklist (summary; details in ROADMAP.md)
- [~] P1–P4 Native foundation, decoders, core DSP, psychoacoustics + WSOLA `TimeStretch` (host-tested; device pending)
- [~] **Batch S** `SignatureTables`, `SaturnPowerDsp`, `SaturnSpatialSuiteDsp`, `SaturnCrystalDsp`, `ReverbDsp`, `AgcDsp`, `LoudnessMatcher`, 4 EQ slots × 5/10/15/20/31 × X2 ±20 dB × 28 presets, Signature UI + loudness-matched A/B, `tools/render_wav.cpp` (host-tested; CI/device pending)
- [~] P5 Media3 `PlaybackService`, Room/MediaStore, playlists/M3U, lyrics, presets, Silver + Navy Glass Compose UI, 4×2 widget (written; CI/device pending)
- [~] P6 Release guide, optional FFmpeg scripts/CI template, `README.md`, `KNOWN_LIMITATIONS.md`

## File map (key groups)
- **Native C++ (`app/src/main/cpp/`)**: `CMakeLists.txt` (28 sources), `jni_bridge.cpp` (40 JNI funcs); `engine/` (`SpscRingBuffer.h`, `ParamStore` [77 params], `AnalyzerTap`, `Transport`, `PlayerCore`, `AudioEngine`); `decode/` (`IDecoder.h`, `ReplayGain`, `Resampler`, `WavDecoder`, `MediaCodecDecoder`, `FfmpegDecoder` stub); `dsp/` (`DspModule.h`, `Smoothed.h`, `Dither.h`, `LinkwitzRiley4.h`, `Fft`, `Biquad`, `ParametricEq`, `LookaheadLimiter`, `LoudnessMatcher.h`, `SignatureTables`, `SaturnPowerDsp`, `SaturnSpatialSuiteDsp`, `SaturnCrystalDsp`, `ReverbDsp`, `AgcDsp`, `DspChain`, `ClarityDsp`, `SubBassDsp`, `SpatialDsp`, `DynamicsDsp`, `ConvolverDsp`, `TimeStretch`).
- **Tools / Tests**: `tools/render_wav.cpp`; `tests/run_all.sh` + 16 `*_test.cpp` (incl. `signature_sound_test.cpp`); `app/src/test/java/com/saturn/player/{QueueManager,M3uParser,LrcParser}Test.kt`.
- **Data / Prefs / Service**: `NativeEngine.kt`, `data/{Models,SaturnDatabase,MediaStoreScanner,M3uParser,LrcParser}.kt`, `prefs/PresetStore.kt`, `service/{QueueManager,SaturnPlayer,PlaybackService}.kt`, `widget/SaturnWidgetProvider.kt`.
- **UI (`ui/`)**: `PlayerViewModel.kt`, `theme/{SaturnColors,SaturnType,SaturnTheme}.kt`, `icons/SaturnIcons.kt`, `components/{Glass,Controls,Visualizers,Chrome}.kt`, `screens/{HomeScreen,LibraryScreen,DetailScreens,NowPlayingScreen,SoundScreen,SettingsScreen,SecondaryScreens}.kt`, `MainActivity.kt`.
- **Preview Server (AI Studio)**: `package.json`, `server.mjs`, `preview/index.html` (port 3000 companion status workbench; do not remove).

## Known issues & decisions
- Release signing in `app/build.gradle.kts` uses debug signing placeholder until GitHub Secrets keystore is wired (see `docs/RELEASE.md`).
- `FfmpegDecoder` is stubbed unless built with `-DSATURN_FFMPEG=ON` and libs from `scripts/build_ffmpeg_android.sh`.
- All 3 Signature engines default to `0.0` (bypassed) so existing presets/tests remain bit-transparent until the user taps **Apply Signature** or enables an engine.
- `SaturnSpatialSuiteDsp` routes early-reflection taps to independent L/R wall arrivals (7.5 kHz absorption) for crisp, non-muffled externalization (`IACC mid < 0.90` on pure correlated mono noise).
