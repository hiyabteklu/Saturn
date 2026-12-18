# AI STUDIO BRIEF: build the whole Saturn app in large batches

**Audience:** Google AI Studio (large-output model). **Owner:** hiyabteklu (works from a phone, free tier).
**Goal:** a music player for Android that matches JetAudio in features and sound quality, built on a native C++ float DSP engine.

## 0. How this brief relates to the other docs
- `ROADMAP.md` = the audio/DSP design (signal chain, algorithms). Read it fully. It is the technical source of truth for sound.
- `AGENTS.md` = rules for small-context agents. **For you, sections 1 and 2 (read little, work in small slices, ~5 files per task) do NOT apply.** You can hold the whole repo and write large amounts of code, so work in big batches.
- `AGENTS.md` sections 3, 4 and 5 still apply to you: audio-thread rules, commit/status discipline, and keeping `docs/STATUS.md` + `docs/SESSION_LOG.md` current.
- Existing code (Phase 1, already pushed): Gradle + CMake + Oboe sine engine, `SpscRingBuffer.h`, JNI bridge, test activity. Keep it building; extend it, do not restart it.

## 1. Output rules (important)
1. Deliver **complete files**, never fragments, never `// TODO`, never "rest of code here". Every file must compile.
2. Each file in its own fenced block, with the repo path on the line above it, e.g. `FILE: app/src/main/cpp/dsp/Biquad.h`.
3. Deliver in **4 big batches** (section 6). After each batch, list: files added/changed, anything not verified, and the exact next batch. Do not wait for approval between batches unless blocked.
4. Include `docs/STATUS.md` and `docs/SESSION_LOG.md` updates and any `ROADMAP.md` checkbox ticks in each batch.
5. Do not rename the package (`com.saturn.player`) or the native library (`saturn_engine`).
6. Pin dependency versions conservatively and keep the existing toolchain working: AGP 8.5.2, Kotlin 1.9.24, Gradle 8.7, compileSdk/targetSdk 34, minSdk 26, JDK 17, arm64-v8a only. Compose compiler for Kotlin 1.9.24 is 1.5.14.
7. Build verification is done by GitHub Actions on the owner's repo (workflow template: `docs/ci/build-apk.yml`). You cannot run it. So: prefer well-known APIs, avoid exotic ones, and double-check every JNI signature, CMake source list and Gradle dependency, because a compile error costs the owner a round trip from a phone.

## 2. Naming and legal
BBE, Crystalizer, AM3D, Bongiovi DPS and JetAudio are other companies' trademarks. The design copies the *ideas* only. In code, UI and the Play Store listing use our own names:

| Roadmap name | Use in code/UI |
|---|---|
| BBE / Crystalizer | **Clarity** (`ClarityDsp`) |
| AM3D X-Bass | **Sub Bass** (`SubBassDsp`) |
| AM3D X-Wide | **Spatial** (`SpatialDsp`) |
| Bongiovi DPS | **Dynamics** (`DynamicsDsp`) |
| Convolution Reverb | **Room / Convolver** (`ConvolverDsp`) |

## 3. Target repository layout
```
app/src/main/cpp/
  CMakeLists.txt
  jni_bridge.cpp                    // all JNI entry points, thin
  engine/
    AudioEngine.h/.cpp              // Oboe output, owns chain + ring, exists
    SpscRingBuffer.h                // exists
    ParamStore.h/.cpp               // atomic float params by enum id, smoothing targets
    Transport.h/.cpp                // play/pause/seek/position, gapless + crossfade scheduler
    PlayerCore.h/.cpp               // decoder thread(s), preload next track, feeds ring
    AnalyzerTap.h/.cpp              // lock-free tap for spectrum + peak meters
  decode/
    IDecoder.h                      // open(path/fd), read(float*,frames), seek(frame), info()
    MediaCodecDecoder.h/.cpp        // NDK AMediaExtractor + AMediaCodec -> float32 (default)
    WavDecoder.h/.cpp               // own parser, 16/24/32-bit + float, always available
    FfmpegDecoder.h/.cpp            // OPTIONAL, compiled only if -DSATURN_FFMPEG=ON
    Resampler.h/.cpp                // own polyphase sinc (double coefficients), any rate -> device rate
    ReplayGain.h/.cpp               // tag values -> linear gain
  dsp/
    DspModule.h                     // interface, see 4.1
    DspChain.h/.cpp                 // fixed order from ROADMAP section 3, per-module bypass
    Smoothed.h                      // one-pole / linear ramp for parameters
    Biquad.h/.cpp                   // RBJ cookbook, double state, coefficient interpolation
    ParametricEq.h/.cpp             // 20 bands: peaking/shelf/HP/LP, preamp
    ClarityDsp.h/.cpp
    SubBassDsp.h/.cpp
    SpatialDsp.h/.cpp
    DynamicsDsp.h/.cpp              // 3-band LR4 compander
    ConvolverDsp.h/.cpp             // partitioned FFT, own FFT
    Fft.h/.cpp                      // radix-2/split-radix real FFT, float + double
    LookaheadLimiter.h/.cpp         // true-peak, 4x oversampled detection
    Dither.h                        // TPDF, only if device stream is not float
tests/
  ring_buffer_test.cpp              // exists
  biquad_test.cpp, eq_test.cpp, limiter_test.cpp, convolver_test.cpp,
  resampler_test.cpp, dynamics_test.cpp, clarity_test.cpp, wav_decoder_test.cpp
  run_all.sh                        // g++ build + run, exit code != 0 on failure
app/src/main/java/com/saturn/player/
  NativeEngine.kt                   // exists, extend
  service/PlaybackService.kt        // Media3 MediaSessionService + notification + audio focus
  data/                             // Room db: tracks, playlists, play counts; MediaStore scanner
  ui/                               // Compose Material 3 screens + theme
  ui/components/                    // RotaryKnob, EqCurve, SpectrumView, VuMeter, SeekBar, etc.
  prefs/PresetStore.kt              // JSON presets import/export
```
Add Compose, Media3, Room, DataStore, Coil dependencies only when used.

## 4. Specifications

### 4.1 Engine and DSP contracts
- `DspModule`: `prepare(double sampleRate, int maxFrames)`, `process(float* interleavedStereo, int frames)`, `reset()`, `setBypass(bool)`. Processing is in place, float32 interleaved stereo; filter state in `double`.
- Audio callback: no allocation, locks, logging, JNI, file I/O. All buffers preallocated in `prepare`. Flush denormals (set FTZ/DAZ on ARM via FPCR where available, plus a tiny DC offset or explicit zeroing in feedback paths). Guard NaN/Inf: if detected, zero the block and reset the module.
- `ParamStore`: enum `ParamId` -> `std::atomic<float>`. UI writes through JNI (`setParam(int id, float v)`); audio thread reads once per block and smooths per sample (10-30 ms). Bypass toggles crossfade over ~10 ms. Presets are `{ "version":1, "params": { "<name>": value } }`, names generated from the enum so Kotlin and C++ cannot drift.
- Chain order is fixed: input gain/ReplayGain, Clarity, Sub Bass, Spatial, EQ, Dynamics, Convolver, Limiter. Every module off = bit-transparent (verified by a test).
- Latency: sum of module latencies (limiter lookahead, convolver partition, linear-phase parts) is reported to Transport so seek/position display and crossfade stay correct.

### 4.2 Algorithms (details beyond ROADMAP section 4)
- **ParametricEq:** 20 bands, types: peaking, low/high shelf, HP, LP, notch; Q 0.1-20, gain +-15 dB (configurable up to +-24), preamp -24..+12 dB. Coefficients per RBJ cookbook computed in double; coefficient changes interpolated per sample batch to avoid zipper noise. Also a 10-band graphic view mapped onto the same bands (ISO centres 31, 62, 125, 250, 500, 1k, 2k, 4k, 8k, 16k). Auto-preamp option: reduce preamp by the max positive boost of the curve.
- **Clarity:** 3-band phase alignment (LR4 split at 150 Hz and 2.5 kHz; delays low ~1.5 ms, mid ~0.5 ms, smoothed so changing delay does not click) + harmonic exciter (HP 3.5 kHz, asymmetric soft clipper, HP 5 kHz, mix 0-20%). Parameters: Process (0-100%), Clarity amount, Low-delay trim. Must be bypass-transparent.
- **Sub Bass:** LP ~90 Hz (adjustable 40-150), octave-down generator by flip-flop divider on filtered zero crossings, smoothed with LP + envelope following the source bass so it never rumbles on silence, heavy compression, blend mix 0-100%. Cutoff of the synth output at ~25-70 Hz selectable "small speaker / headphone".
- **Spatial:** M/S width (0-200%) with Side high-passed at 200 Hz, crossfeed with ITD 0.3-0.6 ms and head-shadow shelf, mono-compat check (width never inverts bass). Parameters: Width, Crossfeed, Distance.
- **Dynamics:** LR4 crossovers at 200 Hz and 3.5 kHz, per-band RMS follower (attack 5 ms, release 80-200 ms program-dependent), upward (below ~-30 dB) + downward (above ~-12 dB) compression, makeup gain, band solo for debugging. Parameters: Amount, Low/Mid/High balance, Speed.
- **Convolver:** uniform-partitioned FFT convolution (block 512 or 1024), mono/stereo/true-stereo IRs from `.wav`, IR resampled to device rate on load (on a worker thread, swapped in atomically), normalisation, wet/dry, pre-delay, IR length cap (e.g. 8 s). Included built-in IRs: none required; user loads files.
- **Limiter:** 5 ms lookahead, 4x oversampled true-peak detection, smooth release (auto 50-300 ms), ceiling -0.1 dBFS default (user 0..-6), gain reduction exposed to UI.
- **Resampler:** polyphase windowed-sinc (Kaiser), >= 120 dB stopband, only used when file rate != device rate. Prefer asking Oboe for the file's rate first when the device supports it (bit-perfect mode option).
- **ReplayGain:** read `REPLAYGAIN_TRACK_GAIN/ALBUM_GAIN/PEAK` (ID3 TXXX, Vorbis comments, MP4 freeform), modes Off/Track/Album, pre-amp, clip prevention using peak.
- **Gapless/crossfade:** decoder trims encoder delay/padding (LAME header, iTunSMPB, Opus pre-skip); next track is opened and pre-rolled into a second ring while the current one ends; sample-accurate switch inside the callback. Crossfade 0-12 s with equal-power curve, applied before the DSP chain on the decoded streams (so DSP sees one stream).

### 4.3 Decoders
Default path must work without building FFmpeg (the owner builds on free GitHub runners from a phone):
- `MediaCodecDecoder` via NDK `AMediaExtractor` + `AMediaCodec` (link `mediandk`), output PCM float when available else int16 -> float. Covers MP3, AAC/M4A, FLAC, OGG Vorbis, OPUS, WAV/AIFF where the device codecs allow. Seek via `AMediaExtractor_seekTo` + discard to exact frame.
- `WavDecoder` in pure C++ for guaranteed 16/24/32-bit PCM and 32/64-bit float WAV, any rate/channels (downmix/upmix to stereo).
- `FfmpegDecoder` (ALAC, APE, WavPack, DSD, WMA, etc.) behind `-DSATURN_FFMPEG=ON`, default OFF. Provide `scripts/build_ffmpeg_android.sh` (NDK clang, arm64, `--disable-everything` + needed decoders/demuxers/parsers, static libs into `app/src/main/cpp/third_party/ffmpeg/`), and a second CI workflow template `docs/ci/build-ffmpeg.yml` that builds and caches it. Do not make the default build depend on it.
- `IDecoder` returns `TrackInfo` (rate, channels, bits, duration frames, codec name, tags: title/artist/album/track/art, ReplayGain, encoder delay/padding).

### 4.4 App (Kotlin/Compose), JetAudio parity checklist
Playback: gapless, crossfade, seek, A-B repeat, playback speed 0.5-2x (pitch-preserving via a simple WSOLA or phase-vocoder module in C++ placed before the chain; if too risky, ship speed with pitch change first and mark as limitation), repeat/shuffle modes, sleep timer, resume position, audio focus, noisy-receiver (headphone unplug) pause, Bluetooth/AVRCP metadata and controls, lock-screen + notification controls, headset buttons.
Library: MediaStore scan (with READ_MEDIA_AUDIO runtime permission and API<33 fallback), folders view, albums/artists/genres/tracks, search, favourites, play counts, recently added, playlists (create/edit/reorder/M3U import-export), queue editor, embedded cover art (Coil), lyrics (embedded USLT + sidecar `.lrc` with synced scrolling), tag viewer (editing optional).
Sound UI: Equalizer screen (20-band curve editor + 10-band sliders + preamp + presets), Clarity/Sub Bass/Spatial/Dynamics knobs (rotary, haptic detents, double-tap reset), Convolver loader, Limiter meter, global "Enhancement" master switch, real-time spectrum analyzer (60 fps, fed by `AnalyzerTap`) and L/R peak/VU meters, preset manager (built-ins: Flat, Bass, Vocal, Rock, Classical, Headphone Crystal, plus user JSON import/export), per-output presets (speaker / wired / Bluetooth) switching automatically.
Output: output device info panel (sample rate, burst, buffer, exclusive/shared, xruns), "bit-perfect when enhancements off" option, volume in dB with safe-start.
App polish: dark/light/AMOLED themes, mini-player + full player, car mode (large controls), home-screen widget, Android Auto not required, settings screen, about/licences screen (Oboe Apache-2.0, any FFmpeg LGPL notice).
Reliability: crash-safe state restore, foreground service type `mediaPlayback`, notification permission on API 33+, handle audio-route changes by reopening the Oboe stream (already in `AudioEngine`).

## 5. Quality bar (what "as perfect as JetAudio" means here)
- Output is float32 end-to-end; no clipping with any preset (limiter test with +12 dB EQ boost on full-scale input stays <= ceiling).
- All modules bypassed = output equals input (tolerance 1e-6, accounting for latency).
- No clicks when moving any knob, toggling bypass, changing tracks or seeking (test: zero-crossing-free ramps, discontinuity metric on host).
- No xruns at the device's native burst size on mid-range arm64 phones with the full chain on; CPU budget for the whole chain < 15% of one big core at 48 kHz stereo. Provide a `perf` readout in the output info panel (callback time / budget).
- Gapless is sample-accurate on LAME-tagged MP3, AAC (iTunSMPB), FLAC, Opus.
- Host tests (g++ only) for every DSP module and decoders where feasible; `tests/run_all.sh` passes. Include the commands in `docs/STATUS.md`.

## 6. Delivery plan (4 big batches, each must build)
**Batch A - Engine core (native, no UI changes needed beyond the test screen):**
ParamStore, DspModule/DspChain, Smoothed, Biquad, ParametricEq, Fft, LookaheadLimiter, Dither, AnalyzerTap, Transport, PlayerCore, WavDecoder, MediaCodecDecoder, Resampler, ReplayGain, AudioEngine refactor to host the chain, full JNI surface (`loadTrack`, `play`, `pause`, `seek`, `setParam`, `getAnalyzer`, `getInfo`), host tests for all of them, a minimal debug UI that picks a file and plays it with EQ + limiter.
**Batch B - Psychoacoustic modules:** ClarityDsp, SubBassDsp, SpatialDsp, DynamicsDsp, ConvolverDsp (+ IR loader worker), chain integration, host tests, extended debug UI exposing every parameter.
**Batch C - Playback service and library:** Media3 session service, notification, focus, headset/Bluetooth, gapless + crossfade wiring in `Transport`/`PlayerCore`, Room + MediaStore scanner, playlists, queue, sleep timer, A-B repeat, lyrics, speed control.
**Batch D - Full Compose UI and polish:** all screens and components from 4.4, EQ editor, knobs, spectrum, presets and per-output switching, themes, widget, settings, licences, onboarding/permissions, final performance pass, release-signing instructions (debug-signed APK is fine for now), README with screenshots placeholder and feature list.

After Batch D, keep a short `docs/KNOWN_LIMITATIONS.md` (honest list of anything not done or not verified on a real device).

## 7. Things to ask the owner at most once (put them at the end of Batch A, do not stop for them)
1. Does the first CI build pass and does the tone play without xruns?
2. Which phone/Android version and output device (speaker, wired, Bluetooth) is the main test target?
3. Is FFmpeg support (ALAC/APE/WavPack/DSD) a must-have for v1, or can it ship later?

## 8. Self-maintenance (every batch)
Update `docs/STATUS.md` (phase, verified vs unverified, file map, next task, known issues) and prepend a <=5-line entry to `docs/SESSION_LOG.md` (keep the latest 15). Tick `ROADMAP.md` boxes only for items that are built **and** verified. Commit messages: `<phase>: <what>`.
