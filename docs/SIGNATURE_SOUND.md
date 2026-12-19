# SIGNATURE SOUND: priority #1 (overrides the ordering in every other doc)

## 0. What the owner actually wants
The owner's test of a great player: with **three effects ON** the music feels like it plays from **big speakers in a room**, with full bass and clear highs, not from small earphones. Turning knobs on a plain EQ never gives that. The feeling comes from three cooperating engines, tuned per output device. Build these first and build them deep. Everything else (service, library, screens) comes after.

The three roles (our own names and our own algorithms; nothing copied from any product):
| Role | Saturn name | Job |
|---|---|---|
| Mastering/"power" engine | **Saturn Power** | loudness contour, dynamics, warmth, device-aware tone |
| 3D / bass / treble / surround suite | **Saturn Spatial Suite** (Z-Bass, Z-Treble, Z-Surround, Z-Boost) | virtual bass, air, speaker-in-a-room feel, perceived loudness |
| Detail restorer | **Saturn Crystal** | brings back transients and highs lost in compressed (MP3/AAC) music |

## 1. Principles
1. **Loudness-matched A/B.** Louder always sounds better, so the A/B button (all three ON vs OFF) must match perceived loudness (measure integrated short-term loudness, compensate gain within +-0.5 dB). Without this the owner cannot judge.
2. **Output-aware.** Every effect has different defaults per output class (section 6). Switching device switches the whole tuning.
3. **Data-driven variants.** Every effect has a `Mode` dropdown plus an Advanced page. Modes and parameters are defined as data descriptors (name, range, default, unit, curve) in one table that drives DSP, JNI, presets and UI, so lists can grow later without rewriting code.
4. **Never clip, never pump.** Final lookahead limiter stays last. Every stage is smoothed. Bypass of a stage is bit-transparent.
5. **Budget:** all three engines + EQ + limiter < 25% of one big core at 48 kHz stereo.

## 2. Saturn Power (device-aware mastering)
Pipeline, all float32, filters in double:
1. **Output correction curve** from the active output class (section 6): preamp + up to 10 bands.
2. **Dynamic loudness contour:** a level detector (K-weighted RMS, 300 ms) drives a low shelf (120 Hz, 0..+9 dB) and a high shelf (8 kHz, 0..+6 dB) that grow as the level falls (equal-loudness behaviour), `Contour` 0-100 scales it.
3. **4-band dynamics:** LR4 crossovers at 120 Hz, 800 Hz, 4 kHz; per-band upward (+) and downward (-) compression, attack 5 ms / release 80-250 ms program-dependent; `Dynamics` 0-100 scales ratios.
4. **Warmth:** gentle even-harmonic (tube-like) saturation on 80 Hz-2 kHz, 0-30% wet, DC-blocked, oversampled x2.
5. **Width:** mid/side, mode-dependent, Side high-passed at 200 Hz so bass stays centred.
6. **Makeup + soft clip stage** feeding the final limiter.
Modes (each is a parameter set): Normal, Wide Normal, Wide Bass, Vocal, Punch, Smooth, Night (strong compression, low bass), Loud (phone speaker). Params: Amount 0-100, Contour, Dynamics, Warmth, Width, Presence (2-5 kHz shelf), Bass (60-120 Hz shelf).

## 3. Saturn Spatial Suite
### 3.1 Z-Surround = Speaker Room Simulation (the "big speakers" feeling)
Goal: externalise the sound so it appears in front, in a room, not inside the head.
- Virtual stereo speakers at +-30 degrees, distance 1.5-3 m (param `Distance`).
- Four paths (L->L ear, L->R ear, R->R ear, R->L ear). Direct paths: flat. **Cross paths:** delay (ITD) 0.25-0.30 ms, head-shadow low-pass at 1.8-3 kHz (-6 dB per octave), -2..-4 dB, plus a small pinna filter (peak ~3 kHz, notch ~8 kHz) on all paths for frontal cues.
- **Early reflections:** 8-12 taps (floor, side walls, ceiling) at 3-28 ms, -12..-26 dB, each low-passed (wall absorption), panned according to wall side; `Room` param scales size (small room, living room, hall).
- **Diffuse tail:** short FDN (RT60 0.15-0.4 s) at about -26 dB, high-damped.
- **Bass management:** below 150 Hz stay centred and untouched (no phasey bass).
- Variants: 1 = Narrow (+-20 deg), 2 = Normal (+-30 deg), 3 = Wide (+-40 deg + larger room). Targets: `Headphone` (full simulation) and `Speaker` (only gentle widening, skip cross paths to avoid comb filtering).
- Mono-compatibility check: sum to mono must not lose more than 3 dB overall.

### 3.2 Z-Bass = virtual bass (makes small drivers sound big)
Split 40-120 Hz band; generate harmonics 2f-5f with a nonlinear device (full-wave rectifier + polynomial shaper, band-limited), shape with a low-pass and equal-loudness weighting, blend under the original; optional octave-down sub synth (existing `SubBassDsp`) for headphones that can reproduce it. Level 1/2/3 as in `PARITY_PLAN.md`. Phone-speaker target: also high-pass the true sub-bass (protects the driver) and rely on harmonics only. Param `Bass` 0-100, `Cutoff` 40-150 Hz, `Harmonics` vs `Sub` balance.

### 3.3 Z-Treble = air and clarity
High shelf (6-16 kHz, +0..+8 dB) + harmonic exciter on 4-16 kHz (soft clip, 2nd/3rd order mix) + sibilance guard (dynamic notch 5-9 kHz triggered by an 6-9 kHz detector so highs sparkle without hiss). Param `Treble` 0-100, `Guard`.

### 3.4 Z-Boost = perceived loudness
Equal-loudness shaped boost (low and high shelves tied to the amount), multiband gain staging, true-peak limiter compensation so level rises 0-8 dB without distortion. Param `Boost` 0-100.

## 4. Saturn Crystal (detail restorer)
1. **Transient designer:** two envelope followers (1 ms and 30 ms); their ratio drives a gain on the attack (+0..+6 dB) and a mild sustain cut, per band (3 bands) so drums punch and vocals stay smooth.
2. **Harmonic exciter** 3.5-16 kHz, asymmetric soft clip, HP at 5 kHz, mix 5-25%.
3. **Lossy-content extension (Plus mode):** detect the encoder low-pass (spectral cliff near 16 kHz / 19 kHz via a slow FFT analysis); regenerate 12-20 kHz content from 6-12 kHz with a band-limited nonlinear stage, shaped to follow the spectral slope, level auto-matched; amount scales with the detected cutoff (0 for full-bandwidth files).
4. **De-harsh:** same sibilance guard as Z-Treble.
Modes: Crystal, Crystal+, Soft, Vocal. Param `Amount` 0-100 (single big slider on the Signature page), advanced: Attack, Sustain, Air, Extension.

## 5. EQ system (feeds everything)
- **4 independent EQ slots** (EQ 1, EQ 2, EQ 3, EQ 4), each with its own curve and preset name.
- **Band layouts selectable per slot:** 5, 10, 15, 20 and 31 bands (1/3 octave ISO) as graphic sliders; all map to the same parametric engine, switching layout re-samples the curve smoothly.
- Default 10-band centres: 60, 100, 240, 500, 1k, 1.8k, 3.4k, 5.7k, 9k, 13k Hz. Range +-10 dB with an **X2** switch for +-20 dB. Preamp +-10 dB, auto-preamp option.
- Advanced tab: 20 fully parametric bands (type, Fc, Q, gain). Presets shared across layouts; Save as / Reset / prev-next.

## 6. Output classes (only the basics, no giant device lists)
Auto-detect by `AudioDeviceInfo`, user can override; each class stores its own complete tuning (all three engines + EQ slot + limiter ceiling):
| Class | Detection | Tuning intent |
|---|---|---|
| Phone speaker | `TYPE_BUILTIN_SPEAKER` | virtual-bass only (HP below ~150 Hz), Power Loud, light Z-Surround (speaker target), Crystal medium, ceiling -1.5 dBFS |
| Wired earphones (in-ear) | wired headset/headphones + user subtype | full Z-Surround (headphone target, Wide), moderate Z-Bass, Crystal medium, Power Wide Normal |
| Wired headphones (over-ear) | wired + subtype | Z-Surround Normal, stronger sub bass, Crystal soft |
| Wireless earbuds (AirPods-style) | Bluetooth A2DP/LE + subtype | like in-ear but with extra Z-Treble (codec roll-off compensation) and lower Crystal |
| Bluetooth headphones | Bluetooth + subtype | like over-ear + mild Crystal+ |
| Bluetooth speaker / car | Bluetooth + subtype | Speaker target for Z-Surround (no cross paths), Power Loud, virtual bass |
| USB DAC / headphones | USB | most transparent: Power Normal, Z-Surround Normal, Crystal off by default |
Ship our own tuned defaults for each class. Keep the 10 generic target-curve profiles and the text-profile importer from `PARITY_PLAN.md` for anyone who wants specific headphones.

## 7. The Signature page and one-tap preset
First screen of the Sound tab (see `DESIGN.md` for look): three large glass toggles **Power**, **Spatial**, **Crystal** each with a knob and a mode chip, the output-class chip (tap to change), an **A/B** button (loudness-matched), and a **Saturn Signature** button that applies the tuned default for the current output class. Everything deeper (variant dropdowns, advanced parameters, EQ slots, Z-Bass/Treble/Surround/Boost sub-pages) lives one tap below.

## 8. Verification (host tests + measurements, must be green)
- **Z-Surround:** interaural cross-correlation of a test noise falls from ~1.0 to the target band; early-reflection taps appear at the specified delays; mono sum loss <= 3 dB; Speaker target adds no comb notches deeper than 3 dB.
- **Z-Bass:** a 60 Hz sine produces 2f/3f harmonics at >= -18 dB relative to the fundamental at Bass=70; no energy added below 30 Hz in phone-speaker mode; no clipping at full scale.
- **Crystal:** crest factor of a drum-loop test signal increases by the configured amount (+-1 dB); exciter adds energy only above the set region; Plus mode regenerates content above a 16 kHz cliff and does nothing on full-bandwidth noise.
- **Power:** contour response changes with input level as specified; dynamics ratios measured within 10%; warmth THD within 0.5-3%; bypass bit-exact.
- **All three together:** never exceeds the limiter ceiling, no NaN, CPU budget met (report callback time).
- Provide `tools/render_wav.cpp` (host build) that processes a WAV through the full chain with a chosen JSON preset and output class, so results can be analysed offline.

## 9. New order of work (replaces other orderings)
Step 0 (fix CI errors if pasted) -> **Batch S: Signature Sound** (everything in sections 2-8, plus the Signature page in the debug UI so it can be heard on a phone) -> Batch C (service, library, settings) -> Batch C2 (only the parts of `PARITY_PLAN.md` not already built here: DSD, algorithmic reverb, AGC, pitch shift) -> Batch D (full glass UI) -> Batch E.

## 10. Optional input from the owner (not blocking)
Screenshots of dropdown lists (variant names, EQ preset lists) from any app can be used as a *list of ideas for our own modes*; AI Studio adds them as data rows, with our own tunings and names.
