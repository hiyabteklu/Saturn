# AI STUDIO: NEXT PLAN (Batches C, D, E)

Continue from the current repo (Batches A and B are pushed: engine, DSP chain, decoders, 13 host tests). Read first: `docs/AI_STUDIO_BRIEF.md` (rules and specs), `docs/DESIGN.md` (**mandatory visual system: silver + navy glass**), `docs/STATUS.md`, then the code.
Same output rules as the brief: big batches, complete compile-ready files, each in its own block with the repo path, no TODOs, keep toolchain (AGP 8.5.2, Kotlin 1.9.24, Gradle 8.7, minSdk 26, arm64, Compose compiler 1.5.14, package `com.saturn.player`, lib `saturn_engine`). The owner verifies only through GitHub Actions from a phone, so double-check every Gradle dependency version, manifest entry, JNI signature and Compose API you use.

## Step 0: build repair (only if the owner pastes CI errors)
Fix compile/link errors first, minimal changes, push, then continue. Likely areas: `MediaCodecDecoder` (NDK `AMediaCodec` APIs, `mediandk` link), Oboe 1.9.3 prefab usage, JNI signatures, Kotlin `external` declarations, Gradle/AGP. Do not refactor while repairing.

## Batch C: playback service and library (the engine becomes a real player)
1. **Engine ownership moves into a foreground service.** `PlaybackService : MediaSessionService` owns the single `AudioEngine` instance (via `NativeEngine`), so music keeps playing when the UI is closed. The Activity only binds and sends commands.
2. **Media3 integration:** implement a `SaturnPlayer : SimpleBasePlayer` that delegates play/pause/seek/next/previous/repeat/shuffle/speed to the native `PlayerCore`/`Transport` and publishes state (position via latency-compensated `Transport` position, duration, current item with metadata and artwork). This gives lock-screen controls, notification, headset buttons, Bluetooth/AVRCP and Android Auto-style metadata without extra code paths. Use a stable Media3 1.3.x/1.4.x release; declare `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `POST_NOTIFICATIONS`, `READ_MEDIA_AUDIO` (API 33+) and `READ_EXTERNAL_STORAGE` (maxSdk 32).
3. **Audio focus + noisy receiver:** request focus, duck on transient loss (use the engine's gain smoothing, do not drop buffers), pause on loss, pause when headphones unplug / Bluetooth disconnects, resume when appropriate. Re-open the Oboe stream on route change and restore position (already partly in `AudioEngine`).
4. **Queue and gapless:** `QueueManager` in Kotlin (list of URIs + metadata, shuffle order, repeat modes). It tells `PlayerCore` which file to preload next so gapless/crossfade works across the queue; changing the queue while playing must not glitch the current track.
5. **Library:** Room database (tracks, albums, artists, genres, playlists, playlist_items, play_stats, favourites, scan_state). `MediaStoreScanner` (incremental via `DATE_MODIFIED`, runs in WorkManager or a coroutine on service start, handles permission denied). Read embedded tags via `MediaMetadataRetriever` for anything MediaStore lacks; cache album art thumbnails on disk.
6. **Features:** playlists (create, edit, reorder, M3U import/export through SAF), queue editor, sleep timer (fade out over 30 s using the engine gain), A-B repeat, resume position and queue after process death (DataStore), lyrics (embedded USLT + sidecar `.lrc`, synced highlighting), playback speed.
7. **Playback speed with pitch preserved:** implement `TimeStretch` (WSOLA, stereo float, 0.5x-2.0x) in `app/src/main/cpp/dsp/` placed before the chain, with host tests (output length ratio, no discontinuity metric, speed 1.0 bit-transparent). If you cannot make it clean, ship with pitch change and document it in `docs/KNOWN_LIMITATIONS.md`.
8. **State to UI:** one `PlayerViewModel` exposing `StateFlow`s: playback state, position/duration (polled ~30 Hz only while the UI is visible), current track, queue, output info (rate, burst, buffer, xruns, CPU %), limiter gain reduction, meters; spectrum frames exposed separately at 60 Hz via a callback-free polling `produceState` that only the spectrum view reads.
9. Tests: host tests for `TimeStretch`; Kotlin JVM unit tests (JUnit, no Android deps) for `QueueManager` (shuffle, repeat, next/prev edge cases), M3U parser, LRC parser. Add `testImplementation` deps accordingly and keep them out of the CI APK build path (CI only runs `assembleDebug`).

## Batch D: the full UI in the Saturn design system
Implement everything in `docs/DESIGN.md` sections 3-9 and the feature list in brief section 4.4:
- Theme and tokens (`ui/theme/`), `SaturnBackground`, `GlassPanel`/`Modifier.glass()` with the reduced-transparency fallback, custom icons, and all components in `ui/components/` (RotaryKnob, GlassSwitch, GlassSlider, TransportButtons, SpectrumView, MeterView, EqCurveView, ChainStrip, GlassNavBar, MiniPlayer).
- Screens: Home, Library (tabs + fast scroller + search), Album/Artist/Playlist detail, Now Playing (with queue/lyrics/quick-sound bottom sheet), Sound (EQ, Enhance, Room, Output tabs), Settings, Onboarding/permissions, Car mode.
- Presets: built-ins (Flat, Bass Boost, Vocal, Rock, Classical, Headphone Crystal, Night) + user save/import/export JSON using the engine's `ParamStore` JSON; automatic per-output presets (speaker / wired / Bluetooth) keyed by the active `AudioDeviceInfo` type.
- Navigation with a single `NavHost`, no deprecated APIs, edge-to-edge, display cutout aware, landscape and tablet layouts at least usable (two-pane Library + Now Playing on width >= 840 dp).
- Adaptive icon, notification styling, 4x2 widget (Glance is not allowed unless it builds with the pinned Kotlin; otherwise use `RemoteViews`).
- Remove or hide the old debug workbench behind Settings -> Developer.

## Batch E: hardening and release
1. **Performance:** a `Profiler` readout (callback time / budget, CPU %, ring fill, underruns) in the Output tab; verify no allocation or locks in the callback with a review checklist in `docs/STATUS.md`; add denormal flushing (FPCR FZ on arm64) if not already present.
2. **Correctness tests on host:** gapless boundary test (concatenated decode equals single decode within the trim), seek accuracy, crossfade energy curve, limiter true-peak, preset JSON versioning.
3. **FFmpeg (optional, flag OFF by default):** write `scripts/build_ffmpeg_android.sh` and `docs/ci/build-ffmpeg.yml` as in the brief so ALAC/APE/WavPack/DSD can be enabled later. Do not make the default build depend on it.
4. **Release:** R8/ProGuard rules (keep JNI classes), `release` build type with the debug keystore as placeholder plus instructions in `docs/RELEASE.md` for real signing via GitHub Secrets, versioning from git tag, `README.md` (features, build, architecture diagram in Mermaid, licences: Oboe Apache-2.0, FFmpeg LGPL notice if used).
5. `docs/KNOWN_LIMITATIONS.md`: honest list of everything not done or not verified on a real device.

## Order and cadence
Step 0 (if needed) -> Batch C -> Batch D -> Batch E. Deliver each batch as one response with every file, then the STATUS/SESSION_LOG updates, then continue to the next batch without waiting. If the response limit is hit, stop at a clean file boundary and say exactly which files remain and in which order, so the owner can reply "continue".

## Definition of done for each batch
- Every new C++ module has a passing host test; `bash tests/run_all.sh` is green.
- Every Kotlin/Gradle/manifest change is consistent (imports, dependency versions, permissions, service declaration) and you have re-read it once for compile errors.
- `docs/STATUS.md` (verified vs unverified, file map, next task) and `docs/SESSION_LOG.md` are updated; ROADMAP boxes ticked only for built-and-verified items.
