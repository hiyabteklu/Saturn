# PARITY PLAN: what a JetAudio-class player really consists of

Companion to `docs/AI_STUDIO_NEXT.md` (Batches C-E) and `docs/DESIGN.md`. Read this before Batch C. It adds the features and engine modules that the first plan missed. Everything here is derived from **observable behaviour and public feature lists** (screenshots of the settings, equalizer and effects screens). It is a clean-room spec: do **not** copy names, icons, layouts, assets, presets or code from any commercial app, and do not use decompiled material. Our UI is the silver/navy glass system in `DESIGN.md`.

## 1. The "secret" (honest summary)
1. **There is no magic DSP.** The built-in effects of a classic player are small and simple: a 10-band EQ with preamp, a bass exciter, a stereo widener, a handful of reverbs, an auto-gain stage and a pitch shifter. The heavy-sounding extras (headphone/speaker "enhancers") are separately licensed engines sold as add-ons.
2. **What makes it feel "pro" is the engine and the polish:** a 32-bit float pipeline ("HRA engine"), native high-rate playback without needless resampling, DSD support, solid gapless/crossfade options, ReplayGain, balance/mono, per-output sound profiles, and a long tail of small behaviours (resume rules, auto-start on headset/Bluetooth, tag charset fixes, backups, Wi-Fi transfer, sleep timer, FF/REW steps).
3. **Per-device tuning is the one genuinely valuable asset** in the licensed engines: hundreds of headphone/speaker/Bluetooth profiles. We can get the same benefit legally with open, community headphone-correction data (see 3.2) instead of anything proprietary.
So: our chain (Clarity, Sub Bass, Spatial, EQ, Dynamics, Room, Limiter) is already the right architecture. Close the gaps below and match the options, and the app is at parity in substance.

## 2. Feature parity matrix (observed in a JetAudio-class player -> Saturn)

### 2.1 Playback settings
| Observed option | Saturn requirement |
|---|---|
| Fade out on pause / fade in on resume (toggle) | `FadeOnPauseResume` (default on, 150-300 ms), applied in the engine gain stage, never a click |
| Resume from last position if file longer than N min (10 min default; options 1/5/10/30/off) | per-track resume store in Room/DataStore, threshold setting |
| Crossfade on **manual** track change (own toggle) | separate from auto-advance crossfade |
| Crossfade on **auto-advance** (long-press Play toggles mode) | long-press on the play button cycles Off / Crossfade / Gapless / Gap |
| Crossfade time (5 s default, 0-12 s) | `CrossfadeSeconds` |
| Gap time (2 s) = silence inserted between songs when gapless is off | `GapSeconds` 0-10 s |
| ReplayGain on/off (+ track/album, preamp) | already planned, expose toggle |
| Balance L/R (-100..+100) | new param `Balance`, constant-power law, applied after the chain, before the limiter |
| Pitch correction on speed change (toggle) | `TimeStretch` (WSOLA) when on; plain resampling (pitch follows speed) when off |
| Extended sound effects (higher-order bass/wide variants) | our "Level 1/2/3" variants of Sub Bass and Spatial (see 2.3) |
| Mono output | `MonoOutput` param: (L+R)/2 to both channels, after the chain |
| High-res engine (32-bit float, native up to 24-bit/192 kHz where supported) | already float32; add "Native sample rate" option: open Oboe stream at the file's rate when the device supports it, else resample with our Kaiser resampler |
| DSD to PCM, selectable rate (e.g. 88.2 kHz) for DSF/DFF | new `DsdDecoder` (see 3.1) |
| Fast-forward / rewind interval (10 s default; 5/10/15/30/60) | `FfSeconds`, `RewSeconds` used by lock-screen/notification skip actions too |

### 2.2 Misc / behaviour settings
| Observed option | Saturn requirement |
|---|---|
| Character set for non-unicode tags (ISO-8859-1, Win-1252, EUC-KR, Win-1251, Shift-JIS, EUC-JP, ISO-2022-JP, Big5, GBK, ISO-8859-2, Win-1250, ISO-8859-8, ...) | `TagCharset` setting; ID3v1/ID3v2 text decoded with the chosen charset when the frame is not UTF-8/UTF-16. Add **Arabic (Win-1256), Greek, Turkish, Thai, Vietnamese** to the list. Live preview of a sample title when changing it. |
| Load album art from embedded tag (toggle; higher resolution) | `ArtFromTag` toggle, fall back to MediaStore thumbnail |
| Wi-Fi transfer, configurable port (8800) | `WifiTransferServer`: small embedded HTTP server (plain `ServerSocket`, no new libraries) started from a Settings/Library toggle; serves a one-page upload UI (drag-drop, multi-file, progress) and a browse/delete page; writes into the chosen library folder via SAF; shows `http://<ip>:<port>` and a QR code; auto-stops after 10 min idle; optional PIN. Foreground-service notification while running. |
| Show player (not browser) when launched if a song is playing | `OpenPlayerOnLaunch` |
| Auto start when wired headset plugged in; auto start when Bluetooth audio connects; "ignore first Play command when Bluetooth connects" | `AutoStartHeadset`, `AutoStartBluetooth`, `IgnoreFirstBtPlay` (receivers for `AudioDeviceCallback`; respect Android 14 background start limits, do it from the service) |
| "More options": share, **shake** gestures | shake to next/previous/play-pause using the accelerometer, adjustable sensitivity, off by default; share track via standard share sheet |
| Playlist auto-backup 10 min after changes + Restore | `PlaylistBackup`: JSON snapshot to app storage and a copy to a user-chosen SAF folder, debounce 10 min, keep last 5, one-tap restore |
| Reset all settings | confirmation dialog, resets DataStore + params, keeps library |

### 2.3 Equalizer and effects screens (behaviour to match)
- **Equalizer:** master power, preset dropdown with prev/next, **10 graphic bands at 60, 100, 240, 500, 1k, 1.8k, 3.4k, 5.7k, 9k, 13k Hz**, range -10..+10 dB with an "X2" switch that doubles the range (-20..+20), preamp -10..+10 dB, Reset, Save as, a big preset knob and a volume knob. Saturn: keep our 20-band parametric engine, and ship a **Graphic 10-band view** with exactly these centre frequencies as the default front page (bands map to peaking filters, Q about 1.4); the parametric/20-band curve editor is the "Advanced" tab. Presets are shared between both views.
- **Sound effects page:** 4 preset slots (Preset 1-4) with prev/next, Reset, Save as; five effects, each with its own power toggle, knob (0-100) and (where relevant) a type dropdown:
  - Bass enhancer, variants 1/2/3 -> our `SubBassDsp` `Level` 1/2/3 (1 = octave-down synth only, 2 = + low harmonics, 3 = + dynamic bass lift with its own limiter).
  - Stereo widener, variants 1/2/3 -> `SpatialDsp` `Level` 1/2/3 (1 = M/S width, 2 = + crossfeed/ITD, 3 = + pinna shelf and distance).
  - **Reverb** with types **Hall, Room, Stage, Stadium** (+ Plate, Cathedral) -> new `ReverbDsp` (see 3.3), independent of the IR convolver.
  - **AGC** (automatic gain control / leveller) -> new `AgcDsp` (see 3.4).
  - **Pitch shift** in semitones (-12..+12, fine +-50 cents) -> new `PitchShiftDsp` (see 3.5), separate from playback speed.
- **Enhancer pages (premium-style):** four named knobs (bass, treble, surround, boost) with a preset dropdown (Rock etc.) and a Reset/prev/next row -> in Saturn this is one **Enhance** page: Warmth (bass harmonics), Air (treble exciter = Clarity), Surround (Spatial), Boost (loudness-style low+high shelf with equal-loudness shape and limiter compensation). Presets: Rock, Pop, Vocal, Dance, Classical, Cinema, Night.
- **Per-output profiles page:** three selectors, one each for **Headphones, Speakers, Bluetooth**, each with prev/next arrows and a profile name, plus an on/off and a mode dropdown ("Wide Normal" style) -> Saturn **Output Profiles** (see 3.2).
- **Crystalizer-style page:** one slider 0-100 and a mode dropdown (standard / plus) -> `ClarityDsp`: `Amount` 0-100, `Mode` Standard / Plus (Plus = also restores >12 kHz air with a gentler exciter and transient shaper).
- **Menu entries on the player:** Equalizer, Sound Effects, Enhancers, Clarity, "Show sound-effect settings" (inline panel), "Sound Effect Profiles", Visualization.

### 2.4 Player screen items to include
Top action row: add to playlist, favourite, sound menu, queue/lyrics, **sleep timer**, Wi-Fi transfer, settings, expand/collapse. Info line: codec and bitrate (e.g. "MP3 - 128 kbps", "FLAC 96 kHz/24-bit"). Position and **remaining time** (tap to toggle), repeat counter (e.g. 1/1 = track index of queue), shuffle, previous, play/pause, next, repeat (off/all/one). Visualization menu: Spectrum bars, Mirrored bars, Waveform, Oscilloscope, VU. No ads, ever.

## 3. New engine modules (each with host tests in `tests/`)

### 3.1 `DsdDecoder` (DSF and DFF/DSDIFF to PCM)
Parse DSF (little-endian blocks, LSB-first bits) and DFF (big-endian, MSB-first). DSD64/128/256 input. Convert to PCM float by multi-stage FIR decimation (first stage x8 or x16 with a long low-pass, then standard polyphase stages) to the user-selected rate: 44.1 / 88.2 / 176.4 / 352.8 kHz (also 48-multiples if the source is 48-multiple DSD). Add a gentle high-order noise-shaping-aware low-pass at ~30 kHz and a gain trim (+6 dB option because DSD levels are conventionally lower). Seek by byte offset. Test: 1 kHz DSD64 synthetic tone (use a software sigma-delta modulator in the test) decodes to a 1 kHz sine with SNR above 90 dB and correct level.

### 3.2 `OutputProfiles` (per-device tuning, the legal way)
- A profile = {name, device class (headphones / speakers / bluetooth), preamp dB, up to 20 parametric bands (type, freq, Q, gain), optional enhancement preset}. Stored as JSON in the same `ParamStore` format.
- Selection: automatic by active `AudioDeviceInfo` (type + product name) with manual override; the three selectors in the UI map to the three device classes.
- **Import** profiles from files: `.txt` in the common parametric-EQ format (lines like `Filter 1: ON PK Fc 105 Hz Gain -2.5 dB Q 0.7`, plus `Preamp: -6.2 dB`), which is what open headphone-correction projects publish (for example the AutoEq project and similar community sets). Provide an import screen and a "paste text" box. Do **not** bundle third-party measurement datasets in the app unless their licence is verified; ship ~10 generic target-curve profiles we author ourselves (Neutral, Warm, Bright, V-shape, Bass-light, Vocal, Harman-like target, Small speaker, Laptop speaker, Car cabin) and let the user import specific headphone profiles.
- Test: import parser round-trips example files; applying a profile changes the EQ response as predicted within 0.1 dB.

### 3.3 `ReverbDsp` (algorithmic)
Feedback-delay-network reverb (8 delay lines with prime lengths, Hadamard feedback matrix, per-line damping low-pass, input diffusion with 4 allpasses, pre-delay, modulation to avoid metallic ring). Types as presets of (size, RT60, damping, diffusion, pre-delay, early/late balance): Room 0.4 s, Hall 1.8 s, Stage 1.1 s, Stadium 3.2 s, Plate 1.4 s, Cathedral 4.5 s. Params: Type, Amount (wet/dry 0-100), Decay trim. Test: impulse response decays at the target RT60 (+-15%), no instability for 60 s of white noise, dry path bit-exact when Amount = 0.

### 3.4 `AgcDsp` (automatic gain control / leveller)
Slow, transparent, RMS-based gain rider: target level default -18 dBFS RMS (user "Strength" 0-100 maps depth), window 400 ms, attack 600 ms / release 1.8 s, gain range -12..+12 dB, noise gate below -55 dB so silence is not pumped up, look-ahead 10 ms, then handled by the final limiter. Different from `DynamicsDsp` (multiband, fast). Test: a 20 dB level step is brought within 3 dB of target within 3 s; silence stays silent.

### 3.5 `PitchShiftDsp` and `TimeStretch`
Share one implementation: WSOLA (or phase-vocoder with phase locking) for time-scale, plus polyphase resampling for pitch. `TimeStretch` ratio 0.5-2.0 (speed with pitch preserved); `PitchShiftDsp` semitones -12..+12 (+ cents) at speed 1.0 = stretch by ratio then resample by the inverse. Quality target: no audible warble on speech and sustained tones at +-3 semitones and 0.75-1.5x. Test: 440 Hz tone shifted +12 semitones measures 880 Hz within 0.5 cent, level within 0.5 dB.

### 3.6 Small modules
`Balance` and `MonoOutput` (trivial but click-free, smoothed), `FadeGain` (pause/resume/sleep-timer fades), `GapInserter` (silence between tracks when gapless is off), `TagCharset` (decoders for the listed charsets; use Android's `java.nio.charset.Charset` on the Kotlin side, no native code).

## 4. Revised delivery order
- **Batch C (as in `AI_STUDIO_NEXT.md`) plus:** all of section 2.1 and 2.2, `TimeStretch`, `FadeGain`, `GapInserter`, `Balance`, `MonoOutput`, `TagCharset`, auto-start receivers, playlist backup, Wi-Fi transfer server, shake gestures, sleep timer.
- **Batch C2 (engine parity modules, native):** `DsdDecoder`, `ReverbDsp`, `AgcDsp`, `PitchShiftDsp`, effect "Level 1/2/3" variants in `SubBassDsp`/`SpatialDsp`, `ClarityDsp` Plus mode, Boost/Warmth/Air enhancer mapping, `OutputProfiles` engine + importer. Each with host tests; extend the ParamStore enum and JSON presets (keep version field, add migration).
- **Batch D (UI) plus:** the 10-band graphic EQ front page with X2 range, preset knob/prev/next, the Sound Effects page (4 preset slots, five effects), Enhance page, Output Profiles page, player action row, visualization modes, all Settings screens from 2.1 and 2.2 in the glass design. No ads, no "buy now" buttons.
- **Batch E:** as planned.

## 5. Acceptance additions
- Every option in 2.1/2.2 exists in Settings, persists, and has a visible effect or a unit test.
- Reverb/AGC/PitchShift/Dsd tests green in `tests/run_all.sh`; chain with everything enabled stays under the CPU budget in the brief (report measured callback time).
- No code, text, icon, profile file or asset from any commercial app is used. Names of effects in the UI are ours.
