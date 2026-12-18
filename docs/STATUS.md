# STATUS (keep under ~60 lines; update every session)

**Last updated:** 2026-12-19
**Current phase:** Phase 1 — Native Audio Foundation
**Project state:** Plan only. No code yet.

## Next task (single)
Create the Android Studio project skeleton with NDK + CMake, add Google Oboe, and play a clean sine wave from C++ with no xruns.

## Phase checklist (summary; details in ROADMAP.md)
- [ ] P1 Native foundation: project, Oboe sine, SPSC ring buffer
- [ ] P2 FFmpeg decoder, resample to float32, gapless, seek
- [ ] P3 Biquad (double), 20-band EQ, ReplayGain, lookahead limiter
- [ ] P4 Crystalizer/BBE, AM3D bass+widener, Bongiovi compander, convolution
- [ ] P5 Media3 service, Compose UI, spectrum analyzer, presets

## File map (add each new file here with 1 line)
- `ROADMAP.md` — master plan
- `AGENTS.md` — agent rules
- `CLAUDE.md` — pointer to AGENTS.md
- `docs/STATUS.md` — this file
- `docs/SESSION_LOG.md` — session history

## Decisions / defaults chosen
- Min SDK, package name: not decided yet (default: minSdk 26, `com.saturn.player`; record here once set).

## Known issues
- none

## Plan changes (dated)
- none
