# Sound V2 and simple navigation (plan for AI Studio)

Goal: Saturn sounds like the owner's reference V-shaped equalizer setup, is about as loud as other players, and is easy to navigate.

**Do the whole plan (S1, S2, N1, N2) in one session. Do not stop or ask between phases.** For this plan, this overrides the AGENTS.md limits of one task at a time, about 5 files per task and no other phases. The other AGENTS.md rules still apply. Work in the order below, commit after each phase so problems are easy to trace, and finish all four.

Found by reading the code at `b434ddf`; nothing was built or measured.
Paths: `cpp/` = `app/src/main/cpp/`, `kt/` = `app/src/main/java/com/saturn/player/`.

## Why it is quiet and chaotic now
| Cause | Where | Effect |
|---|---|---|
| Auto preamp subtracts the whole largest EQ boost | `cpp/dsp/ParametricEq.cpp` `updateCoeffsFromAtomics` | A +9 dB band lowers everything by about 9 dB |
| AGC pulls toward -18 dBFS RMS (depth 55) | `cpp/dsp/AgcDsp.cpp` | Loud modern tracks are turned down by several dB |
| Loudness-matched A/B is on | `cpp/dsp/DspChain.cpp` | Cancels loudness added by the Signature engines |
| Bass is boosted by Power, Z-Bass, Sub Bass, Clarity, Dynamics and EQ together | `kt/prefs/EngineStateStore.kt` `heavyDefaults` | Heavy, muddy, uses up headroom a phone speaker cannot reproduce |
| Low-latency exclusive stream, no audio session id | `cpp/engine/AudioEngine.cpp` `open` | Phone sound enhancers and equalizer apps may not apply to Saturn |
| Auto output preset re-applies on route change | `kt/service/PlaybackService.kt` | Overrides the user's sound |

## S1. Loudness
1. Auto preamp: `preamp = userPreamp - min(0.4 * maxBoostDb, 4.0)`. The limiter catches the remaining peaks. Update `tests/eq_test.cpp` if it expects the old rule.
2. Defaults OFF: AGC, Dynamics, Power, Crystal, Clarity, Sub Bass, AB loudness match. Also change `toggleMasterEffects`, which turns AGC and loudness match on and applies the Signature profile.
3. Limiter stays last, ceiling -1.0 dBFS, release 120 ms. Master gain stays 1.0 (owner's choice).
4. Normal playback: `PerformanceMode::None`, `SharingMode::Shared`, `setSessionId(oboe::SessionId::Allocate)`; pass the id to Kotlin and send the open/close audio effect control session broadcasts. Keep the current path for bit-perfect mode.

## S2. One default sound: "Saturn V"
The engine's 10 bands already match these frequencies. The curve is an estimate of the reference sliders plus its tone knobs, so the owner tunes it by ear.

| Hz | 31 | 62 | 125 | 250 | 500 | 1k | 2k | 4k | 8k | 16k |
|---|---|---|---|---|---|---|---|---|---|---|
| Earphones (dB) | 5.5 | 3.5 | 0 | -3 | -6 | -6 | -1.5 | 2 | 6 | 8.5 |
| Phone speaker (dB) | 0 | 0 | 2 | -1 | -2 | -1 | 0 | 2 | 3 | 2 |

- Space: a small amount only. Spatial Suite with Z-Surround 16 and Z-Bass, Z-Treble, Z-Boost at 0 (add a test that zero means unchanged). Reverb Room, level 10, depth 40. Both off on the phone speaker.
- Pick the curve from the detected output. `autoOutputPreset` defaults to false, but the two Saturn V curves still follow the route until the user edits the EQ.
- Migration: existing installs keep the old heavy values. Save under a new key `engine_state_v2`, apply Saturn V once, and replace EQ slot 1. Keep user presets and slots 2-4.
- Presets: Saturn V, Flat, Vocal, Bass. Hide the rest under "More presets".

## N1. Navigation
Today: 5 tabs, a More sheet, a drawer of about 20 items, and 5 sections inside Sound, with many duplicates.

- Bottom bar: **Library, Sound, Settings**. Nothing else.
- Mini player above the bar; tap or swipe up opens Now Playing.
- Remove the drawer, `MoreSheetDialog` and the More and Playing tabs.
- Library: chips Songs, Albums, Artists, Folders, Playlists. Favourites and Recently added are rows at the top of Playlists. Search in the top bar. Home's recent lists move here or go.
- Now Playing: sleep timer and car mode in its overflow menu.
- Settings: Scan, Wi-Fi transfer, Backup, About. Developer stays under Advanced.
- Keep `onboarding` and `developer` routes. Tablet rail uses the same three items.
- Files: `kt/MainActivity.kt`, `kt/ui/components/Chrome.kt`, `kt/ui/components/ShellComponents.kt`, `kt/ui/screens/LibraryScreen.kt`.

## N2. Sound screen (one page)
In this order: on/off switch, output name, 4 preset chips, 10-band EQ, then Bass, Treble, Space knobs (center = no change, except Space: 0 = off).
Everything else (Signature engines, dynamics, reverb detail, convolver, limiter, AGC) goes to an "Advanced" page.
File: `kt/ui/screens/SoundScreen.kt`.

## Done when
- With Saturn V on, a loud track sounds within a small step of the same track with effects off, and of another player at the same phone volume.
- No crackling on a bass-heavy track at full phone volume (check briefly).
- Effects off really is the untouched file.
- Settings survive an app restart; an edited EQ is not overwritten by plugging in earphones.
- Every screen is at most 2 taps from the bottom bar.
- `bash tests/run_all.sh` passes and the GitHub Actions APK build succeeds.

Limit: a phone speaker cannot play deep bass and will stay weaker than earphones.
