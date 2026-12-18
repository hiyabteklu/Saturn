# STATUS (keep under ~60 lines; update every session)

**Last updated:** 2026-12-18
**Current phase:** Batch A + Batch B complete (engine core + all psychoacoustic DSP modules host-tested; awaiting CI APK build + device test)

## Next task (single)
Verify Batch A+B on GitHub Actions (`saturn-debug-apk`), test file playback + DSP toggles on device, then begin **Batch C** (Media3 `PlaybackService`, notification, audio focus, Bluetooth/AVRCP, Room DB + MediaStore scanner, playlists, queue, sleep timer, A-B repeat, lyrics, speed control).

## Verified vs unverified
- VERIFIED (host `g++ -std=c++17 -O2 -Wall -Wextra -pthread`, `bash tests/run_all.sh`): ALL 13/13 tests pass with zero warnings:
  - `ring_buffer_test` (5M samples, 0 bad), `biquad_test` (peak1k=6.00 dB, pred=6.00 dB, maxJump=0.087), `eq_test` (boost1k=12.00 dB, autoPreamp=-11.84 dB, bypassMaxDiff=0), `limiter_test` (maxAbs=0.98855 <= ceil, GR=-12.10 dB), `fft_test` (errF=3.58e-7, errD=9.99e-16), `clarity_test`, `sub_bass_test` (silenceMax=0), `spatial_test` (monoDiffRms=0, crossfeed bleed), `dynamics_test` (quiet 1.81x, loud 0.52x, solo 425364x), `convolver_test` (ratio=0.500 across 2 partitions), `resampler_test` (passErr=-0.0007 dB, stopband=-141.2 dB), `wav_decoder_test` (16/24/32f + seek), `chain_test` (bitPerfectDiff=0, hotMaxAbs<=ceil, NaN guard, JSON round-trip, ReplayGain, crossfade, AnalyzerTap).
- VERIFIED (static check): all 38 `ParamId` enum ordinals/names match `ParamStore.h` <-> `NativeEngine.kt`; all 34 JNI symbols match 1-to-1; all 21 `.cpp` sources match `CMakeLists.txt`.
- UNVERIFIED: Android/NDK/Oboe/`mediandk`/Kotlin compilation (no Android SDK in sandbox) and real-device audio quality, xruns, and CPU load.

## Phase checklist (summary; details in ROADMAP.md)
- [~] P1 Native foundation: Oboe + SPSC ring + debug UI written; device verification pending
- [~] P2 Decoders: `WavDecoder`, `MediaCodecDecoder`, Kaiser `Resampler`, `ReplayGain`, dual-ring `PlayerCore` written; FFmpeg stubbed (`-DSATURN_FFMPEG=OFF`)
- [~] P3 Core DSP: 64-bit `Biquad`, 20-band `ParametricEq`, `LookaheadLimiter`, `Dither`, `Fft` written + host-tested
- [~] P4 Psychoacoustics: `ClarityDsp`, `SubBassDsp`, `SpatialDsp`, `DynamicsDsp`, `ConvolverDsp` (+ async IR loader) written + host-tested
- [ ] P5 Media3 service, Room/MediaStore, full Compose UI, presets, widget (Batches C & D)

## File map
- `app/src/main/cpp/CMakeLists.txt` — builds `libsaturn_engine.so` (21 sources, `oboe::oboe`, `log`, `mediandk`, optional `SATURN_FFMPEG`)
- `app/src/main/cpp/jni_bridge.cpp` — 34 JNI functions matching `NativeEngine.kt`
- `app/src/main/cpp/engine/SpscRingBuffer.h` — lock-free SPSC ring buffer
- `app/src/main/cpp/engine/ParamStore.h/.cpp` — 38 atomic params (X-macro) + JSON preset import/export
- `app/src/main/cpp/engine/AnalyzerTap.h/.cpp` — lock-free spectrum (UI-thread 2048-pt Hann FFT) + L/R peak/RMS tap
- `app/src/main/cpp/engine/Transport.h/.cpp` — state, latency-compensated pos, equal-power crossfade, A-B loop, speed
- `app/src/main/cpp/engine/PlayerCore.h/.cpp` — decoder thread, dual SPSC rings, gapless + crossfade, resampling, ReplayGain
- `app/src/main/cpp/engine/AudioEngine.h/.cpp` — Oboe stream hosting chain, `PlayerCore`, `AnalyzerTap`, async IR thread, CPU load metric
- `app/src/main/cpp/decode/IDecoder.h` — decoder interface + `TrackInfo`
- `app/src/main/cpp/decode/ReplayGain.h/.cpp` — ID3v2 TXXX / Vorbis RG parser + clip-prevented gain
- `app/src/main/cpp/decode/Resampler.h/.cpp` — Kaiser windowed-sinc polyphase stereo resampler (-141 dB stopband)
- `app/src/main/cpp/decode/WavDecoder.h/.cpp` — 16/24/32-bit PCM & 32/64-bit float WAV + IR buffer loader
- `app/src/main/cpp/decode/MediaCodecDecoder.h/.cpp` — Android NDK `AMediaExtractor`/`AMediaCodec` float/int16 decoder
- `app/src/main/cpp/decode/FfmpegDecoder.h/.cpp` — optional stub behind `SATURN_FFMPEG`
- `app/src/main/cpp/dsp/DspModule.h`, `Smoothed.h`, `Dither.h`, `LinkwitzRiley4.h` — shared DSP interfaces & helpers
- `app/src/main/cpp/dsp/Fft.h/.cpp`, `Biquad.h/.cpp`, `ParametricEq.h/.cpp`, `LookaheadLimiter.h/.cpp`, `DspChain.h/.cpp` — core DSP chain
- `app/src/main/cpp/dsp/ClarityDsp.h/.cpp`, `SubBassDsp.h/.cpp`, `SpatialDsp.h/.cpp`, `DynamicsDsp.h/.cpp`, `ConvolverDsp.h/.cpp` — psychoacoustic modules
- `app/src/main/java/com/saturn/player/NativeEngine.kt` — complete Kotlin JNI wrapper & `ParamId` enum
- `app/src/main/java/com/saturn/player/MainActivity.kt` — Batch A+B debug workbench UI (SAF picker, IR loader, all DSP params, spectrum, meters)
- `tests/run_all.sh` + 13 `tests/*_test.cpp` — host C++ unit & integration suite

## Decisions / defaults chosen
- All original trademarks replaced per brief: `ClarityDsp`, `SubBassDsp`, `SpatialDsp`, `DynamicsDsp`, `ConvolverDsp`.
- Safe default `OutputGain = 0.2` (~-14 dB), `LimiterCeilingDb = -0.1 dBFS`.
- `PlayerCore` uses `takeOwnership=false` during decoder fallback probing and closes caller `fd` once, avoiding double-close/leaks.
- `ParametricEq` guards `mConfigGen` increments so steady-state `DspChain::applyParams()` does zero coeff recomputation.

## Known issues
- `.github/workflows/build-apk.yml` must still be added by owner via GitHub web UI if not yet added.
- `FfmpegDecoder` is a stub until prebuilt arm64 FFmpeg libs are added (`-DSATURN_FFMPEG=ON`).
- Pitch-preserving time-stretch (WSOLA/phase vocoder) for playback speed not implemented yet (Batch C).
