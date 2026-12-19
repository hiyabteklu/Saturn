# Saturn Known Limitations

## Unverified on Android SDK / Device (pending GitHub Actions + device test)
- No Android SDK, NDK, or Gradle runtime is present in this sandbox; all Kotlin, Compose, Room (`kapt`), Media3, XML resources, and `MediaCodecDecoder` paths are uncompiled until run through GitHub Actions (`build-apk.yml`).
- Oboe audio device routing, Bluetooth A2DP latency compensation, exclusive MMAP mode, and battery drain have not yet been measured on physical hardware.
- `MediaStoreScanner` reads `MediaMetadataRetriever` fallback tags only when title/artist is missing; embedded ReplayGain / LRC lyrics parsing relies on sidecar `.lrc` files in the same folder.

## Optional / Stubbed Components
- **FFmpeg decoder (`FfmpegDecoder.cpp`)**: Compiled as a clean stub unless built with `-DSATURN_FFMPEG=ON` and the static libraries from `scripts/build_ffmpeg_android.sh`. Without FFmpeg, Saturn uses `WavDecoder` (16/24/32-float PCM WAV) and `MediaCodecDecoder` (MP3/AAC/FLAC/Opus/Ogg depending on device codecs).
- **Release signing**: `app/build.gradle.kts` currently uses debug signing as a placeholder for `release` builds so CI smoke builds work. Follow `docs/RELEASE.md` before publishing.

## DSP & UI Trade-offs
- **WSOLA Time Stretch (`TimeStretch`)**: Bit-transparent at `1.0x`. Extreme tempo ratios (`0.5x` or `2.0x`) on dense percussive material can introduce mild phase/transient smearing.
- **Backdrop Blur**: True live backdrop blur is restricted to Now Playing album art (`Modifier.blur(48.dp)` on API 31+); API 26–30 uses a low-pass tinted artwork fallback, and devices with RAM <= 4 GB or API < 29 automatically use solid `Navy700` glass fallback panels.
- **Widget blur**: Android `RemoteViews` cannot perform live glass blur; the 4×2 widget uses a static navy gradient with a 1 dp silver hairline border.
