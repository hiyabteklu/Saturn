# Saturn

A high-precision Android music player (`com.saturn.player`) featuring a custom **float32 stereo C++ DSP engine**, **Google Oboe** low-latency output, and a **Silver + Navy Glass** Jetpack Compose interface.

## Features
- **Native C++ Float32 Audio Chain** (`app/src/main/cpp/dsp/`):
  - Safe Gain & ReplayGain (Track / Album / Prevent Clipping)
  - **Clarity** (harmonic exciter & phase alignment)
  - **Sub Bass** (psychoacoustic sub-harmonic synthesis)
  - **Spatial** (Mid-Side width, headphone crossfeed, distance)
  - **20-Band Parametric EQ** (double-precision biquads, auto-preamp, 10-band quick editor)
  - **Dynamics** (3-band LR4 compander & tone balance with band solo)
  - **Room / Convolver** (partitioned FFT impulse response engine with lock-free atomic IR swap)
  - **Lookahead Limiter** (always last, honors ceiling, reports gain reduction)
- **Playback Engine**: Gapless preloading, equal-power crossfade, pitch-preserving WSOLA time stretch (0.5x–2.0x), A-B looping, sleep timer with 30 s fade-out, Media3 foreground `PlaybackService`, Bluetooth/wired/speaker auto-preset switching.
- **Library & UI**: Incremental MediaStore scanner (Room), playlists with M3U/M3U8 import/export, synced `.lrc` lyrics, custom 1.75 dp vector icons, rotary brushed-silver hi-fi knobs, 60 fps zero-recomposition spectrum analyzer, 4×2 home screen widget, Car Mode, and hidden Developer Workbench.
- **Design System**: Strict Silver + Navy Glass tokens (`docs/DESIGN.md`) with Navy, AMOLED Abyss, and Silver Mist themes plus Reduce Transparency / Reduce Motion accessibility modes.

## Architecture
```mermaid
flowchart LR
    UI["Compose UI (Silver + Navy Glass)"] --> VM["PlayerViewModel"]
    VM --> SVC["PlaybackService (Media3)"]
    SVC --> DB["Room + DataStore"]
    SVC --> JNI["NativeEngine (JNI)"]
    JNI --> CORE["PlayerCore (Decoders + Resampler + WSOLA)"]
    CORE --> RING["SPSC Lock-Free Ring Buffer"]
    RING --> DSP["DspChain (float32, double biquads)"]
    DSP --> OBOE["Oboe onAudioReady"]
```

## Build & Test
### Host C++ DSP Tests (no Android SDK needed)
```bash
bash tests/run_all.sh
```
Runs 15 standalone `g++ -std=c++17 -O2 -Wall -Wextra` tests covering the ring buffer, biquads, EQ, limiter, FFT, Clarity, Sub Bass, Spatial, Dynamics, Convolver, Resampler, WAV decoder, WSOLA TimeStretch, gapless/crossfade/preset JSON, and full chain bit-transparency.

### Android APK Build
Copy `docs/ci/build-apk.yml` to `.github/workflows/build-apk.yml` and push changes under `app/` to build a debug `arm64-v8a` APK via GitHub Actions.

### Optional FFmpeg Static Libraries
See `scripts/build_ffmpeg_android.sh` and `docs/ci/build-ffmpeg.yml`.

## Toolchain
- AGP `8.5.2`, Kotlin `1.9.24`, Gradle `8.7`, JDK `17`
- `compileSdk`/`targetSdk` `34`, `minSdk` `26`, `arm64-v8a`
- Oboe `1.9.3`, Compose BOM `2024.06.00`, Compose Compiler `1.5.14`, Media3 `1.3.1`, Room `2.6.1` (`kapt`), DataStore `1.1.1`, Coil `2.6.0`

## Licences
- Google Oboe — Apache License 2.0
- AndroidX (Compose, Media3, Room, DataStore, Lifecycle, Navigation) — Apache License 2.0
- Coil — Apache License 2.0
- Optional FFmpeg integration (disabled by default) — LGPL v2.1+ when enabled via `-DSATURN_FFMPEG=ON`.
