# EFFECT MODES AND VARIANTS (data rows for Batch S)

Companion to `docs/SIGNATURE_SOUND.md`. This is the **list of modes, variants and settings** a full-featured player exposes, taken from the structure of the settings screens of a JetAudio-class app (names and counts only). Implement each as a **data row** (id, display name, parameter set) in the descriptor tables. All tunings and curves are **authored by us**, from the intent notes below. Display names are ours where marked.

## 1. Equalizer
- **Band count options:** 10 bands (default) and **20 bands** (own screen), plus our 5/15/31 layouts from `SIGNATURE_SOUND.md` section 5. Preamp. Range +-10 dB, X2 doubles it.
- **EQ slots:** 4 (EQ 1-4), each with its own curve.
- **20-band centres (ours):** 31, 44, 63, 88, 125, 175, 250, 350, 500, 700, 1k, 1.4k, 2k, 2.8k, 4k, 5.6k, 8k, 11k, 14k, 18k Hz.
- **Preset list (each has a "2" stronger/wider sibling unless noted).** Author a curve per preset from the intent:
  | Preset | Intent (10-band, dB) |
  |---|---|
  | Flat | all 0 |
  | Classic | gentle lows, slight presence, soft highs |
  | Pop / Pop 2 | mild V: +2 low, -1 mid, +2.5 high / stronger |
  | Rock / Rock 2 | smile: +4 low, -2 mid, +4 high / stronger |
  | Jazz / Jazz 2 | warm lows +2, forward upper mids +1.5, airy top +2 / stronger |
  | Dance / Dance 2 | strong sub/bass +5..+6, scooped mids, bright top / stronger |
  | Vocal / Vocal 2 | mids 1-4 kHz +3, lows -1.5, extremes trimmed / stronger |
  | Bass Booster / 2 | +4..+6 below 200 Hz tapering to 0 at 500 Hz / +7..+9 |
  | Bass Reducer / 2 | -3..-5 below 200 Hz / -6..-9 |
  | Treble Booster / 2 | +3..+5 above 4 kHz / +6..+8 |
  | Treble Reducer / 2 | -3..-5 above 4 kHz / -6..-8 |
  | Vocal Booster / 2 | +3 at 1-3 kHz / +5 |
  | Vocal Reducer / 2 | -3 at 1-3 kHz (karaoke-ish) / -6 |
  | Headphones / Headphones 2 | open-back style lift of sub-bass and air / closed-back style |
  | Speakers | tight bass roll-off protection, presence lift |
  | Techno | strong sub, crisp highs |
  Plus user presets: Save as, Rename, Delete, Reset, prev/next, import/export.

## 2. Sound-effect presets
- **4 effect preset slots** (Preset 1-4) holding the full state of all effects below.

## 3. Bass enhancer
- Variants: **Bass 1, Bass 2, Bass 3** (our `Sub Bass` Level 1/2/3). Controls: on/off, `Level` (0-100), `Mode` (the variant), `Depth` slider in settings.

## 4. Stereo widener
- Variants: **Wide 1, Wide 2, Wide 3** (our `Spatial` Level 1/2/3). Controls: on/off, `Level` (0-100), `Mode`, `Depth` slider.

## 5. Reverb
- **Modes:** Hall, Room, Stage, Stadium (+ our Plate, Cathedral). Controls: on/off, `Level` (0-100, the knob), `Mode`, `Depth` slider. Preset dropdown for reverb.

## 6. AGC (auto gain control)
- On/off, `Depth` slider. Meaning: slow leveller (see `PARITY_PLAN.md` 3.4).

## 7. Pitch
- **Pitch shifter** knob in semitones, plus a separate **"Pitch correction"** toggle for speed changes (`PARITY_PLAN.md` 3.5). Pitch preset dropdown.

## 8. The three signature engines (premium-style pages)
- **Spatial Suite (Z-set):** four independent toggles with knobs and mode dropdowns: **Z-Bass**, **Z-Treble**, **Z-Surround**, **Z-Boost**, with a preset dropdown (Rock, Pop, Vocal, Dance, Classical, Cinema, Night; ours) and Reset / prev / next.
  - Z-Treble intent: clear, crisp treble that brings out details usually lost in playback.
  - Z-Surround intent: virtual sound sources placed beyond the physical device edges for a wider, more natural stage. Modes (dropdown): Narrow, Normal, Wide.
- **Power engine (Bongiovi-style role):** three output selectors **Headphones / Speakers / Bluetooth**, each with a profile name and prev/next arrows, an on/off, and a **mode dropdown: Normal, Wide Normal, Wide Expanded** (plus our Wide Bass, Vocal, Punch, Smooth, Night, Loud). Profiles = our 7 output classes from `SIGNATURE_SOUND.md` section 6 (we do **not** ship hundreds of device profiles).
- **Crystal:** one slider 0-100 with the value shown, and a mode dropdown: **Crystal, Crystal+** (plus our Soft, Vocal).

## 9. Output and playback settings that interact with sound
Balance, Mono output, Pitch correction, Native high-resolution engine (float32, native rate), DSD to PCM rate (88.2 kHz default), ReplayGain, fade in/out on pause/resume, crossfade (manual and auto) with time, gap time. Details in `PARITY_PLAN.md` 2.1.

## 10. Acceptance
Every row above exists in the descriptor tables, is selectable in the UI (dropdowns, knobs, sliders, prev/next), persists in presets, and is audible/measurable (host test or measurement). Variants must sound clearly different from each other, not just scaled copies. Names that mirror another company's product names stay out of the shipped UI (use ours).
