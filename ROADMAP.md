# Project: Native Android Psychoacoustic DSP Audio Engine ("Jet-Spec")

## 1. Core Philosophy: Why Standard Android Players Sound Flat
Standard Android players rely on `android.media.MediaPlayer` and `android.media.audiofx.Equalizer`. These run through Android's resampler, suffer from 16-bit integer quantization noise, and only boost existing frequencies.

To replicate **BBE, Crystalizer, AM3D, and Bongiovi DPS**, this app bypasses Android's standard audio effects completely. It decodes audio raw into **32-bit/64-bit IEEE floating-point PCM buffers**, processes every sample in **native C++ (`JNI`)** with zero garbage collection pauses, and outputs directly to hardware via **AAudio / OpenSL ES (Oboe)**.

---

## 2. Tech Stack & Architecture

* **UI Layer (Frontend):** Kotlin + Jetpack Compose (Material 3, custom rotary knobs, real-time FFT spectrum analyzer).
* **Audio Transport & Playback:** **Google Oboe (C++)** for ultra-low-latency, bit-perfect hardware output (`AAudio` backend on modern Android).
* **Universal Decoder:** **FFmpeg (`libavcodec`, `libavformat`, `libswresample`)** compiled for `arm64-v8a` to decode FLAC, WAV, ALAC, MP3, OGG, OPUS, and DSD natively into `float32` stereo interleaved buffers.
* **DSP Engine (The Secret Sauce):** Custom lock-free C++ DSP pipeline processing 44.1kHz / 48kHz / 96kHz / 192kHz streams in real time.

---

## 3. The C++ DSP Signal Chain (Exact Processing Order)

Audio buffers flow sequentially through these 7 stages before hitting the DAC:

```text
[FFmpeg Float32 Decoder]
       │
       ▼
1. [Input Gain & ReplayGain] ──► Prevents internal DSP clipping (-6dB headroom)
       │
       ▼
2. [BBE / Crystalizer Engine] ─► Harmonic Exciter + Phase Time-Alignment
       │
       ▼
3. [AM3D Bass & Space] ────────► Sub-Harmonic Octave Synth + HRTF 3D Widener
       │
       ▼
4. [20-Band Parametric EQ] ────► Cascaded Biquad IIR Filters (64-bit double precision)
       │
       ▼
5. [Bongiovi DPS Engine] ──────► 3-Band Linkwitz-Riley Crossover + Dynamic Compander
       │
       ▼
6. [Convolution Reverb] ───────► Partitioned FFT Fast Convolution (Custom .wav IRs)
       │
       ▼
7. [Lookahead Brickwall Limiter] ► True-Peak Limiter (0.0 dBFS ceiling, zero distortion)
       │
       ▼
[Google Oboe Hardware Output]
```

---

## 4. Deep Dive: Replicating the "Alien Tech" DSP Algorithms

### Module A: Crystalizer & BBE Sonic Maximizer Clone

* **Problem Solved:** MP3 compression strips upper harmonics (>12kHz) and smears transient attack. Speakers also delay high frequencies relative to bass.
* **C++ Implementation:**
  1. **Phase Alignment (BBE Principle):** Split signal into Low (<150Hz), Mid (150Hz–2.5kHz), and High (>2.5kHz) using linear-phase filters. Apply a micro-delay of ~1.5ms to Low and ~0.5ms to Mid so high-frequency transients (cymbals, vocal consonants) reach the ear first.
  2. **Harmonic Exciter (Crystalizer Principle):** High-pass filter a parallel copy of the audio at 3.5kHz. Pass it through an asymmetric tanh / cubic soft-clipper (`y = x - (x^3)/3`) to generate musical even and odd upper harmonics. High-pass again at 5kHz to remove mud, then blend back at 5%–20% wet mix.

### Module B: AM3D Audio Enhancer Clone (X-Bass & X-Wide)

* **Problem Solved:** Small earbuds cannot reproduce sub-50Hz bass, and stereo sounds trapped inside the head.
* **C++ Implementation:**
  1. **Sub-Harmonic Synthesizer (X-Bass):** Low-pass filter at 90Hz. Use a zero-crossing flip-flop frequency divider (or full-wave rectifier + low-pass) to generate an exact one-octave-down sub-harmonic (45Hz from 90Hz). Compress it heavily and blend beneath the original bass, tricking small headphones into producing physical subwoofer rumble.
  2. **Mid-Side + HRTF 3D Widener (X-Wide):** Convert Left/Right to Mid/Side (`M = (L+R)*0.5`, `S = (L-R)*0.5`). Boost the Side signal while applying a high-pass filter at 200Hz on the Side channel (keeps bass tight and centered). Add cross-feed with an ITD (Interaural Time Difference) delay of 0.3ms–0.6ms and subtle ear-pinna shelf filtering to project sound outside the head.

### Module C: Bongiovi DPS Clone (Real-Time Mastering)

* **Problem Solved:** Quiet acoustic details get lost in noisy environments, while loud drops cause listener fatigue.
* **C++ Implementation:**
  1. Split audio using 4th-order Linkwitz-Riley crossovers (200Hz and 3.5kHz) into 3 phase-coherent bands.
  2. Run an RMS Envelope Follower (fast attack 5ms, adaptive release 80ms–200ms) on each band independently.
  3. Apply upward compression (boosts quiet background instruments when RMS drops below -30dB) paired with downward compression (tames peaks above -12dB). Sum bands back together.

---

## 5. Phased Development Roadmap (GitHub Milestones)

### Phase 1: Native Audio Foundation (Weeks 1–2)
- [ ] Set up Android Studio project with NDK (C++17/20) and CMake.
- [ ] Integrate Google Oboe via CMake and verify a clean C++ sine-wave output with zero xruns (buffer underruns).
- [ ] Build a lock-free SPSC (Single-Producer Single-Consumer) Ring Buffer to safely pass audio from the decoder thread to the real-time Oboe audio callback thread (`onAudioReady`).

### Phase 2: Universal Lossless Decoder (Weeks 3–4)
- [ ] Cross-compile FFmpeg for Android (arm64-v8a) with audio decoders enabled (FLAC, MP3, AAC, ALAC, WAV, OGG, OPUS).
- [ ] Build a C++ `AudioDecoder` class using `swr_convert` to resample any input file cleanly into 32-bit float stereo at the device's native sample rate (48kHz or 96kHz).
- [ ] Implement gapless track pre-loading and sample-accurate seeking.

### Phase 3: Core DSP Engine & 64-Bit EQ (Weeks 5–6)
- [ ] Implement `BiquadFilter` in C++ using 64-bit double precision state variables (eliminates low-frequency filter noise/distortion).
- [ ] Build a 20-band Parametric/Graphic EQ + Preamp + ReplayGain parser.
- [ ] Implement the Lookahead Brickwall Limiter (5ms lookahead ring buffer) at the end of the chain so heavy bass boosts never clip.

### Phase 4: The "Alien Tech" Psychoacoustic Modules (Weeks 7–10)
- [ ] **Week 7:** Code and tune the Crystalizer / BBE Harmonic Exciter & Phase Aligner.
- [ ] **Week 8:** Code and tune the AM3D Sub-Harmonic Bass Generator & Mid-Side HRTF 3D Widener.
- [ ] **Week 9:** Code and tune the Bongiovi 3-Band Dynamic Compander.
- [ ] **Week 10:** Add FFT Partitioned Convolution so users can load custom `.wav` Impulse Responses (e.g., Viper4Android / studio hardware IRs).

### Phase 5: Android Background Service & UI (Weeks 11–12)
- [ ] Wrap the C++ engine inside an Android `MediaSessionService` (Media3) for lock-screen controls, Bluetooth metadata, and uninterrupted background playback.
- [ ] Build the Jetpack Compose UI: high-precision rotary DSP dials, real-time 60fps FFT spectrum analyzer (fed via lock-free ring buffer from C++), and JSON preset import/export.

---

## 6. Essential Open-Source References to Study

* **Google Oboe:** https://github.com/google/oboe (low-latency C++ audio I/O)
* **JamesDSP:** https://github.com/james34602/JamesDSPManager (open-source C/C++ implementations of Harmonic Exciter, Stereo Widener, Dynamic Compander, and Convolver)
* **Music-DSP Archive:** https://www.musicdsp.org (standard C++ formulas for Biquad filters, waveshapers, and envelope followers)
* **Dr. Libs (dr_flac, dr_mp3, dr_wav):** https://github.com/mackron/dr_libs (single-header C decoders if lightweight builds are needed before full FFmpeg integration)

---

## 7. How to Use This With AI Vibe Coding

Never ask an AI assistant to build the whole app at once. Feed it **one phase at a time**:

1. First, paste **Phase 1** and say: *"Write the `CMakeLists.txt` and C++ `AudioEngine` class using Google Oboe with a lock-free ring buffer."*
2. Once that compiles and plays sound, paste **Module A (Crystalizer)** from Section 4 and ask it to write that single C++ DSP class (`CrystalizerDSP.h` / `.cpp`) with real-time parameter smoothing so turning knobs doesn't cause audio clicks.
