# STATUS (keep under ~60 lines; update every session)

**Last updated:** 2026-12-19
**Current phase:** **Batch U (Smooth, Fast, Alive, U1–U13) implemented** on top of Batches A–E, Batch S (Signature Sound), and Batch N (App Shell, Drawers, Settings, Icon & Splash). **Fix V1 (sound persistence + heavy default profile) pushed.** Host C++ tests pass; Android/Kotlin/Compose build and device checks pending CI.

## Next task (single)
Push is done: run GitHub Actions (`build-apk.yml` -> `saturn-debug-apk`), fix any Gradle/Kotlin compile errors, then run device checks:
V1) change EQ/bass/gain, force-stop the app, reopen: every value is still there; V2) clear app data, first launch sounds heavy and clean (no clipping/pumping) on phone speaker; V3) master effects OFF then ON keeps edits.
Then the older 10 checks: 1) scroll Library and Settings, no stutter; 2) favorite and heart toggle on/off and persist; 3) every switch flips back; 4) play to the end, press Play, restarts silently; 5) nav shows horizontal pill that glides; 6) mini player never shows text through it; 7) Saturn spins on play, eases on pause; 8) Tune Guard hint appears when stacking bass boosts; 9) first run shows 9 slides; 10) About reads clean and licences are intact.

## Fix V1 (2026-12-19)
- **Cause of "settings reset":** only EQ slots + app settings were in DataStore. The 77 live DSP params and master gain were never saved, and the saved EQ slots were never pushed back into the engine at start (the engine always booted at C++ defaults).
- **Fix:** `prefs/EngineStateStore.kt` (own DataStore `saturn_engine_state`) saves every persistable ParamId + user gain; `PlaybackService.restoreEngineState()` restores them, then pushes the active EQ slot. Saves are debounced 600 ms after any `setParam`/gain/preset/signature change, on pause and on destroy. Saving is blocked until restore finished (`stateRestored`).
- **Restore order matters:** effect params first, `ENHANCEMENT_ENABLED` last (native `AudioEngine::setParam` re-seeds Signature defaults if master is touched before an effect param marks effects seeded).
- **Heavy default (first run only):** Power "Wide Bass" 70, Z-Bass 65/harm 75, Sub Bass mix 0.38 (90→50 Hz), Crystal 45 + de-harsh 55, Clarity on, Dynamics 0.35 (+1 dB low), AGC 55, EQ slot 1 = Bass Booster with auto preamp ON, limiter -0.3 dB last, `HEAVY_GAIN = 1.0`.
- Skipped on purpose (owned elsewhere): bit-perfect, replay-gain mode, crossfade, playback speed, EQ max range, output class, A/B bypass, convolver enable.
- **Decision:** `EQ_PREAMP_DB` stays 0 with auto preamp on (not +12 dB) because full preamp plus bass boosts clips into the limiter. Gain 1.0 overrides the old 0.2 rule in AGENTS.md section 5 at the owner's request.

## Verified vs unverified
- **VERIFIED (host `g++`, `bash tests/run_all.sh`)**: 19/19 PASS before V1. V1 touched Kotlin only, no C++.
- **UNVERIFIED (no Android SDK/NDK/Gradle in sandbox)**: V1 compile and device behaviour, plus everything listed as unverified for Batch U (Kotlin/Compose/Room/Media3/Oboe compile, runtime animations, BT/MMAP latency, listening calibration).

## Audio callback RT review checklist (`AudioEngine::onAudioReady`)
- [x] No heap allocation, no locks, no JNI, no logging; lock-free SPSC ring buffer; atomic params with 10–30 ms smoothing
- [x] Lookahead Limiter always last, NaN/denormal guards

## Phase checklist (summary; details in ROADMAP.md)
- [~] P1–P4 Native foundation, decoders, core DSP, psychoacoustics + WSOLA `TimeStretch` (host-tested; device pending)
- [~] Batch S Signature engines, ReverbDsp, AgcDsp, LoudnessMatcher, 4 EQ slots x 28 presets, Signature UI (host-tested; CI/device pending)
- [~] Batch N icons, splash, drawers, 5-tab nav, searchable SettingsScreen (written; CI/device pending)
- [~] Batch U U1–U12 (written; host-tested; CI/device pending)
- [~] P5 Media3 `PlaybackService`, Room/MediaStore, playlists/M3U, lyrics, presets, 4x2 widget (written; CI/device pending)
- [~] P6 Release guide, optional FFmpeg scripts/CI template, README, KNOWN_LIMITATIONS.md

## File map (key groups)
- **Native C++ (`app/src/main/cpp/`)**: `CMakeLists.txt`, `jni_bridge.cpp`; `engine/` (`ParamStore.h/.cpp` [77 params], `AudioEngine`, `PlayerCore`, `AnalyzerTap`, `Transport`, `SpscRingBuffer.h`); `decode/`; `dsp/` (`DspChain`, `SignatureTables`, `SaturnPowerDsp`, `SaturnSpatialSuiteDsp`, `SaturnCrystalDsp`, `ReverbDsp`, `AgcDsp`, `LoudnessMatcher.h`).
- **Kotlin**: `NativeEngine.kt`; `prefs/PresetStore.kt` (settings, presets, EQ slots, resume); `prefs/EngineStateStore.kt` (live DSP state + heavy defaults); `service/PlaybackService.kt` (engine owner, restore/save hooks).
- **Tools / Tests**: `tools/render_wav.cpp`; `tests/run_all.sh` + `*_test.cpp`; JUnit tests under `app/src/test/`.
- **UI (`app/src/main/java/com/saturn/player/ui/`)**: `PlayerViewModel.kt`, `TuneGuard.kt`, `theme/`, `icons/SaturnIcons.kt`, `components/`, `screens/`, `MainActivity.kt`.
- **Preview Server (AI Studio)**: `package.json`, `server.mjs`, `preview/index.html` (do not remove).

## Known issues & decisions
- Release signing uses debug placeholder until GitHub Secrets keystore is wired.
- `FfmpegDecoder` stubbed unless built with `-DSATURN_FFMPEG=ON`.
- **Effects defaults (U10):** first master-ON seeds the Signature profile natively; V1 sets effect params before the master switch so restored values are never re-seeded.
- Auto output preset (`autoOutputPreset`, default true) re-applies a built-in preset when headphones or Bluetooth connect, which overrides tuning. Turn it off in Settings if the sound should stay the same on every output.
- Reaction hearts persist in DataStore (`PresetStore`); `effectsDefaultsSeeded` persisted in C++ `DspChain` and DataStore.
- `.git` is absent in the AI Studio sandbox; commits are pushed through the GitHub connector.
