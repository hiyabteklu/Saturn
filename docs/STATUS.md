# STATUS (keep under ~60 lines; update every session)

**Last updated:** 2026-12-24
**Current phase:** **Sound V2 & Simple Navigation (`docs/SOUND_AND_NAV_PLAN.md`: S1, S2, N1, N2) implemented** on top of Batch U + Fix V1. All C++ host tests pass; Android/Kotlin/Compose CI build and device checks pending.

## Next task (single)
Commit/push to `main`, trigger the GitHub Actions debug arm64 APK build (`build-apk.yml`), fix any Kotlin/Compose/NDK compiler errors if reported, and run the on-device listening + navigation verification checklist from `docs/SOUND_AND_NAV_PLAN.md`.

## Sound V2 & Simple Nav (S1, S2, N1, N2 — 2026-12-24)
- **S1 Loudness & session:** auto-preamp capped at `min(0.4 * maxBoostDb, 4.0)`; AGC, Dynamics, Power, Crystal, Clarity, Sub Bass, AB loudness match default OFF (incl. `toggleMasterEffects`); limiter `-1.0 dBFS` / `120 ms` last; master gain `1.0`; normal playback uses `PerformanceMode::None` + `SharingMode::Shared` + `SessionId::Allocate` with `AudioEffect` open/close broadcasts (bit-perfect stays LowLatency/Exclusive).
- **S2 Saturn V default:** 10-band curves aligned to `ParametricEq::kIsoFreqs` (earphones + phone speaker), subtle Space (Z-Surround 16, Reverb Room 10/40) on non-speaker only, zero-control Spatial Suite bypass verified bit-exact; `engine_state_v2` migrates EQ slot 1 once while keeping user presets and slots 2–4; `autoOutputPreset = false` (Saturn V curves still follow route until user edits EQ); presets ordered Saturn V / Flat / Vocal / Bass (+ "More presets").
- **N1 Navigation:** bottom bar & tablet rail reduced to **Library, Sound, Settings**; MiniPlayer opens Now Playing; drawer, `MoreSheetDialog`, Home/Playing/More tabs removed; Library chips are Songs, Albums, Artists, Folders, Playlists (with Favourites & Recently added rows at top of Playlists and search in top bar); Sleep Timer & Car Mode in Now Playing overflow menu; Settings quick cards for Scan, Wi-Fi transfer, Backup, About (Developer stays under Advanced).
- **N2 Sound screen:** single page ordered on/off switch, output name, 4 preset chips (+ More presets), 10-band EQ, Bass / Treble / Space knobs (center = no change; Space 0 = off), and Advanced link moving all Signature/EQ-slot/Enhance/Room/Output/AGC/Limiter/Convolver controls to `SoundAdvancedScreen`.

## Verified vs unverified
- **VERIFIED (host `g++`, `bash tests/run_all.sh`)**: ALL host tests PASS (`eq_test`, `chain_test`, `effects_defaults_test`, `signature_sound_test` incl. `allZeroDiff=0.00e+00`, Signature chain **6.33% realtime**, **77/77** `ParamId` parity, JNI `nativeGetAudioSessionId`, **12/12** edited Kotlin files balanced).
- **UNVERIFIED (unavailable in sandbox)**: Git commit/push (no `.git` repo), Android/Kotlin/Compose/Room/Media3/Oboe compile and GitHub Actions APK build (no Android SDK/NDK/Gradle/Java), on-device audio listening checks (Saturn V loudness, bass distortion check, route plug/unplug persistence, AudioEffect session compatibility), and on-device UI/migration check (`engine_state_v1` → `engine_state_v2`).

## Audio callback RT review checklist (`AudioEngine::onAudioReady`)
- [x] No heap allocation, no locks, no JNI, no logging; lock-free SPSC ring buffer; atomic params with 10–30 ms smoothing
- [x] Lookahead Limiter always last (`-1.0 dBFS`, `120 ms`), NaN/denormal guards

## Phase checklist (summary; details in ROADMAP.md)
- [~] P1–P4 Native foundation, decoders, core DSP, psychoacoustics + WSOLA `TimeStretch` (host-tested; device pending)
- [~] Batch S Signature engines, ReverbDsp, AgcDsp, LoudnessMatcher, 4 EQ slots x 28 presets (host-tested; CI/device pending)
- [~] Batch N + Sound V2 (S1, S2, N1, N2) simplified 3-tab nav, Saturn V defaults, single-page Sound + Advanced (host-tested; CI/device pending)
- [~] Batch U U1–U12 (written; host-tested; CI/device pending)
- [~] P5 Media3 `PlaybackService`, Room/MediaStore, playlists/M3U, lyrics, presets, 4x2 widget (written; CI/device pending)
- [~] P6 Release guide, optional FFmpeg scripts/CI template, README, KNOWN_LIMITATIONS.md

## File map (key groups)
- **Native C++ (`app/src/main/cpp/`)**: `CMakeLists.txt`, `jni_bridge.cpp`; `engine/` (`ParamStore.h/.cpp` [77 params], `AudioEngine` [shared session id / exclusive bit-perfect], `PlayerCore`, `AnalyzerTap`, `Transport`, `SpscRingBuffer.h`); `decode/`; `dsp/` (`DspChain`, `ParametricEq`, `SaturnSpatialSuiteDsp`, `SignatureTables`, `SaturnPowerDsp`, `SaturnCrystalDsp`, `ReverbDsp`, `AgcDsp`, `LoudnessMatcher.h`).
- **Kotlin**: `NativeEngine.kt`; `data/Models.kt`; `prefs/PresetStore.kt` (aligned 10-band EQ, Saturn V curves); `prefs/EngineStateStore.kt` (`engine_state_v2`, `userEditedEq`); `service/PlaybackService.kt` (`AudioEffect` session broadcasts, Saturn V route follow).
- **Tools / Tests**: `tools/render_wav.cpp`; `tests/run_all.sh` + `*_test.cpp`; JUnit tests under `app/src/test/`.
- **UI (`app/src/main/java/com/saturn/player/ui/`)**: `PlayerViewModel.kt`, `TuneGuard.kt`, `theme/`, `icons/SaturnIcons.kt`, `components/` (`Chrome.kt`, `ShellComponents.kt`), `screens/` (`LibraryScreen.kt`, `NowPlayingScreen.kt`, `SoundScreen.kt` [incl. `SoundAdvancedScreen`], `SettingsScreen.kt`), `MainActivity.kt`.
- **Preview Server (AI Studio)**: `package.json`, `server.mjs`, `preview/index.html` (do not remove).

## Known issues & decisions
- Release signing uses debug placeholder until GitHub Secrets keystore is wired.
- `FfmpegDecoder` stubbed unless built with `-DSATURN_FFMPEG=ON`.
- `autoOutputPreset` now defaults to `false`; Saturn V curves follow route until the user edits the EQ (`userEditedEq`).
- `HomeScreen.kt` remains unrouted on disk (no references in app code) to avoid unnecessary deletions.
- `.git` is absent in the AI Studio sandbox; commits must be pushed from an environment with git access.
