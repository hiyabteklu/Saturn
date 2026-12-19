# BATCH U — Smooth, Fast, Alive (single-pass plan)

Owner-authorized override of AGENTS.md section 2 for THIS batch only: the "about 5 files per task" limit does **not** apply. Do the whole batch in one pass, pushing a commit after each numbered work item (`u1: ...`, `u2: ...`). If context runs short, stop at the end of a work item, run the STATUS update, and list what is left. Everything in AGENTS.md section 5 (audio callback rules, chain order, limiter last, default gain 0.2) stays in force. Do not touch DSP maths in this batch except where a work item says so.

Files are named from the STATUS.md file map. Grep for the real symbol before editing; if a name differs, use the real one and note it in SESSION_LOG.

---

## Priority order (do in this order, so the most painful problems die first)

1. U1 Smoothness and speed (lag)
2. U2 Broken controls (favorite, heart reaction, toggles that do not come back)
3. U3 Playback error after a track ends
4. U4 Touch feel (iOS-like press, fast clean motion)
5. U5 Bottom nav capsule pills
6. U6 Mini player and overlay overlap
7. U7 Saturn hero (vector rotation on Now Playing)
8. U8 Settings speed and look
9. U9 Tune Guard (soft warnings)
10. U10 Effects-on defaults
11. U11 Onboarding (9 slides)
12. U12 About screen rewrite
13. U13 STATUS / SESSION_LOG update

---

## U1. Smoothness and speed (the app feels laggy)

Goal: steady 60 fps on a mid-range phone, 90/120 where the display allows. Find causes, do not guess:

- **Meter and analyzer data**: anything fed from `AnalyzerTap` (bass-reactive nav Saturn, visualizers, level meters, progress bar) must NOT push a new Compose state 60 times a second into big screens. Rule: read fast-changing values inside `graphicsLayer { }` / `drawWithCache { }` / `Canvas` lambdas via `State` read in the draw phase, never in composition. Throttle UI snapshots from the engine to about 30 Hz, interpolate on the UI side.
- **Recomposition**: collect every flow with `collectAsStateWithLifecycle()`. Split `PlayerViewModel` UI state into small `StateFlow`s (playback, queue, sound params, settings) with `stateIn(WhileSubscribed(5000))` so a progress tick does not recompose Settings or Library. Use `remember`, `derivedStateOf`, stable/immutable types (`@Immutable`/`ImmutableList` or `@Stable` holders), and `key = { it.id }` on every `LazyColumn`/`LazyGrid` item.
- **Expensive modifiers**: remove or cap `Modifier.blur` on large areas, stacked shadows, and nested alpha layers on scrolling content. Glass look = one pre-rendered translucent brush + 1px border, not a live blur per frame. Use `Modifier.graphicsLayer { compositingStrategy = Offscreen }` only where needed.
- **Main thread**: Room queries, MediaStore scans, artwork decoding, search filtering run on `Dispatchers.Default/IO`. Cover art via Coil with fixed `size()`, `crossfade(120)`, memory cache on, no full-size decode.
- **Release build**: make sure the release type has `isMinifyEnabled = true`, `isShrinkResources = true`, and add a minimal Baseline Profile rule file if it can be done without extra tooling (otherwise skip and note it).
- Add one helper `Motion.kt` (see U4) so all animation uses the same specs.

Acceptance: opening Library, Sound, Settings and scrolling them never drops frames from analyzer ticks; progress bar updates without recomposing the whole screen.

---

## U2. Broken controls

Symptoms: favorite button does nothing, reaction heart does nothing, some toggles flip once and cannot be flipped back.

Audit every interactive control in `components/Controls.kt`, `screens/NowPlayingScreen.kt`, `screens/SoundScreen.kt`, `screens/SettingsComponents.kt`, `screens/SettingsScreen.kt`, `MiniPlayer` (in `ShellComponents.kt`):

- State must be **single source of truth in the ViewModel**, passed down as `value` + `onChange`. No `remember { mutableStateOf }` that shadows ViewModel state. A toggle that "does not return" almost always means local state diverged from the stored value, or the `onCheckedChange` writes a constant instead of `!current`.
- Favorite and heart: write to Room (or DataStore) on `Dispatchers.IO`, expose `isFavorite` / `isReacted` as a Flow per track id, and update the UI **optimistically** (flip instantly, roll back only if the write throws). Animate: scale pop 1.0 -> 1.25 -> 1.0 with spring, fill color cross-fade, light haptic (`HapticFeedbackType.TextHandleMove` or `LongPress` as available).
- Make sure the click target is at least 48dp and nothing transparent overlaps it (check the mini player and Now Playing overlay layers: a full-size `clickable`/`pointerInput` sibling drawn above is a common cause).
- Every `Switch`/toggle: confirm the param round-trips `ParamStore` -> JNI -> read-back -> UI. If the native side clamps or ignores a value, the UI must show the read-back value, not the requested one.
- Add a tiny JVM unit test in `app/src/test/` for toggle round-trip (set true, set false, value is false) and for the favorite toggle logic.

Acceptance: every toggle can be turned on and off repeatedly; favorite and heart persist after leaving and re-entering the screen and after app restart.

---

## U3. Playback error after the track ends

Bug: after a song finishes, pressing Play shows an awkward red "decoding error" overlay for a track that already played fine.

Fix (check `PlaybackService`, `PlayerCore`, `jni_bridge.cpp`, `decode/`):

- Treat end-of-stream as a normal state, never an error. When Play is pressed in `STATE_ENDED` (or the native player reports EOF): `seekTo(0)` (or restart the same item), reset decoder position and EOF flag, flush the SPSC ring buffer and DSP tails (reverb, limiter lookahead), then `prepare()` if needed and `play()`.
- Native: make sure a re-open of the same file does not reuse a closed fd or a decoder in a finished state. Reopen cleanly.
- Auto-retry once silently on a genuine decode failure (reopen decoder, seek to the last good position). Only if the retry also fails, show the error.
- Error UI: no red full overlay. Use a small bottom-anchored message in Saturn tone, soft amber text on the glass surface, auto-dismiss after 3 s, tappable to dismiss, text like "This file would not open. Skipping to the next one." and then skip to the next track automatically. Never block the controls.
- Host test in `tests/` if the EOF/reset logic lives in C++: decode to the end, reset, decode again, bit-identical output.

Acceptance: play a track to the end, press Play, it restarts from 0:00 with no message.

---

## U4. Touch feel: iOS-like press and fast clean motion

Problem: Material ripple and the square highlight on press look hard and cheap on glass surfaces.

Create `ui/theme/Motion.kt` and `ui/components/Press.kt`:

- `object Motion` with shared specs. Press: `spring(dampingRatio = 0.62f, stiffness = 1400f)`. Release: `spring(dampingRatio = 0.75f, stiffness = 900f)`. Screen/tab transitions: `tween(220, easing = FastOutSlowInEasing)` or a spring with no overshoot for slides, `tween(160)` for fades. Nothing longer than 320 ms except onboarding and the Saturn spin.
- `Modifier.saturnClickable(onClick, shape, enabled, haptic = true)`:
  - `indication = null` (no ripple, no square highlight).
  - While pressed: `graphicsLayer { scaleX = s; scaleY = s; alpha = a }` with scale 0.96 and alpha 0.88 (0.92 / 0.94 for big cards).
  - Optional soft glow: a 12% white overlay clipped to the **same rounded shape** as the element, fading in 80 ms and out 160 ms. Never a rectangle.
  - Release triggers `onClick` immediately on pointer up (do not wait for the animation).
- Replace every `clickable`, `IconButton`, `Button` ripple and `ListItem` highlight in the app with `saturnClickable`, or set `LocalIndication provides NoIndication` at the theme root as a safety net.
- Screen transitions in `MainActivity.kt` NavHost: shared fast slide + fade (enter: slide 12% from the right + fade in, exit: fade out + slide 4% left). Bottom sheets and popovers: spring in, fast fade out.
- Switch/slider thumbs: spring, no overshoot beyond 5%.

Acceptance: tapping anything feels like a soft press, with no hard-edged highlight anywhere.

---

## U5. Bottom nav: smooth horizontal capsule pills

Problem: nav items look like tall vertical circles.

In `GlassNavBar` (`ShellComponents.kt` / `Chrome.kt`):

- Bar: floating capsule, height **64dp**, horizontal margin 16dp, bottom margin = system inset + 10dp, `RoundedCornerShape(50)`, 1px border, solid-enough glass (see U6).
- Each tab cell: `weight(1f)`, `fillMaxHeight()`, content centered. **Never** use `aspectRatio(1f)` or equal width/height on tab items.
- Selected indicator: one single pill that **slides** between tabs with `animateDpAsState`/`Animatable` offset (spring, no overshoot), size = cell width minus 8dp (min 56dp) by **40dp high**, `RoundedCornerShape(50)`. Horizontal pill, clearly wider than tall.
- Icon 24dp, optional 10sp label under it only for the selected tab; unselected tabs show icon only. Icon color cross-fade 160 ms.
- The center Saturn tab: do the bass reaction with `graphicsLayer { scaleX/scaleY }` only (max 1.08). Never change its layout size, because that stretches the cell and produces the tall circle.
- Keep the Signature dot badge and the More sheet. Tablet `GlassNavRail` keeps the same capsule idea, vertical rail with 56x40dp horizontal-ish pill indicator.

Acceptance: five equal cells, one horizontal pill indicator that glides, no circles.

---

## U6. Mini player and overlay overlap

Problem: the translucent mini player and nav show the text beneath them through the glass, so words collide.

- Mini player and nav bar backgrounds: vertical gradient brush from `surface @ 0.96` to `surface @ 0.99` over a base `Color` (so effective opacity is at least 0.94), plus a 1px top border. No see-through to content text.
- Add a **bottom scrim** behind both: a 48dp gradient fading from transparent to background color, so scrolling lists fade out under the bars rather than cut.
- Every scrolling screen gets `contentPadding(bottom = navBarHeight + miniPlayerHeight + systemBarsInset + 24.dp)` taken from one shared `LocalChromeInsets` (create it in `Chrome.kt`, provided by the shell). The last item must be fully visible above the bars.
- Spacing between mini player and nav bar: 8dp, consistent. Mini player shows only when something is loaded.
- Title in the mini player: single line, ellipsize, `clipToBounds`. Title/artist texts never draw outside their box.
- Check the long-press popover and any dialog/scrim: scrim alpha at least 0.5 so text below does not fight with popover text.

Acceptance: with any list scrolled under the bars, no underlying text is readable through them.

---

## U7. Saturn hero: high-resolution vector rotation while music plays

This is the identity of the app. Build it properly.

- New composable `SaturnHero(isPlaying: Boolean, energy: () -> Float, modifier)` in `components/Branding.kt`. Draw it as **pure vector in Compose `Canvas`** (resolution independent, crisp at any size and on tablets):
  - Planet body: circle with horizontal banded gradient (5 to 7 warm cream/gold/amber bands, soft blend), subtle limb darkening (radial gradient edge), soft terminator shadow, faint specular on the lit side.
  - Rings: 3 to 4 concentric ellipses (different widths, alpha, thin gaps) drawn in **two passes**: back half behind the planet, front half over it, so the planet passes through the rings correctly. Ring tilt about 18 to 22 degrees.
  - Shadow of the planet on the rings and a soft glow behind the whole thing in the brand blue.
  - Use `drawWithCache` for static geometry; only the rotation/band offset change per frame.
- Motion while playing: whole assembly rotates around its center with `rotationZ` via `graphicsLayer`, linear, **one full turn every 28 s**, plus the band layer drifts horizontally (planet spin) a little faster. Rotation speed gets a gentle lift from `energy()` (max +25%), smoothed.
- On pause: ease out to a stop over about 600 ms and **keep the current angle**; on resume ease in from that angle. Never snap back to 0.
- Respect the system "remove animations" setting: if animator duration scale is 0, show the static hero.
- Place it as the focal point of Now Playing (large, about 55 to 60% of screen width, centered above the title). Album art moves to a small rounded thumbnail beside the title (or a heavily dimmed backdrop). If a track has no art, nothing else is needed, the hero is the art.
- Reuse the same composable (static, smaller) on the About screen, splash handoff, and onboarding slide 1 so the identity is one asset. If `saturn_planet.png` is still needed for launcher/splash resources, keep it, but the in-app hero must not be that bitmap.

Acceptance: Now Playing shows a sharp rotating Saturn at any zoom, spinning while playing and easing to a stop on pause, no jank.

---

## U8. Settings: fast, light, not terminal-like

- `SettingsScreen.kt`: `LazyColumn` with stable keys; section headers as soft cards with an icon, a human title and a one-line plain subtitle. Remove monospace fonts, raw key names, log-like strings, and dense uppercase blocks. Use the app's normal typeface and 15sp row text, 12sp secondary text.
- Rows: icon, title, short subtitle, control on the right. 56dp minimum height, 16dp padding, `saturnClickable`.
- Hoist all state: each row receives `value` and `onChange`; settings flows collected once in a `SettingsViewModel`/`PlayerViewModel` slice with `stateIn`. No synchronous DataStore reads in composition.
- Search: 150 ms debounce, filter on `Dispatchers.Default`, animate list changes with `animateItem()`.
- Sub-screens open with the shared fast transition from U4. Sliders update the UI immediately and send to the engine at most every 16 ms.
- Heavy sections (EQ, room convolution) are lazy: only composed when their category is open.
- Group keeps the existing 10 categories; do not remove settings.

Acceptance: opening Settings and any category is instant, scrolling is smooth, and the screen reads like a normal friendly settings page.

---

## U9. Tune Guard (soft warnings for conflicting or harmful settings)

New file `ui/TuneGuard.kt` (plain Kotlin, unit-testable) plus a small `GuardHint` composable.

It watches the current parameter snapshot and the limiter gain-reduction meter (from `AnalyzerTap`, throttled to 4 Hz) and emits at most one hint at a time.

Rules (thresholds are starting values; keep them in one `GuardThresholds` object):

1. **Headroom**: sum of positive EQ gain on the strongest band + Saturn Power drive + Crystal amount pushes estimated pre-limiter peak above -1 dBFS -> "Boosts are stacking up. The limiter is working hard. Lower one of them for cleaner sound."
2. **Limiter overworked**: limiter gain reduction above 6 dB for more than 3 s of playback -> "Heavy limiting right now. Reducing Power or the EQ boost will bring the punch back."
3. **Bass stacking**: Power low-end boost + EQ low shelf/bands below 120 Hz boost together above +9 dB -> "Bass is boosted in two places. This can sound muddy on small speakers."
4. **Over-widening**: Spatial width above 85% together with Crystal above 70% -> "Very wide and very bright together can feel tiring. Try easing one."
5. **Mono clash**: Mono downmix on while any Spatial module is active -> "Spatial effects need stereo. Mono is turned on, so they will not be heard."
6. **Room + Spatial overload**: room convolution mix above 50% with Spatial above 80% -> "Lots of room and lots of width at once can blur the details."
7. **Useless EQ**: all four EQ slots on but all bands within +/-0.3 dB -> "EQ is on but flat, so it is not changing the sound."

Behavior:
- A hint appears as a small pill at the top of Now Playing and Sound screens: soft amber text (`#FFD68A`) with a thin glowing dot, 12sp, on the glass surface. Fade in 200 ms, stays 5 s, fade out. Tap dismisses. Optional "Fix" text button that applies the gentle correction (for example lowers the offending value by 25%).
- Never a dialog, never red, never blocks touch.
- Debounce: a rule must hold for 1.5 s before showing, same rule not shown again for 10 minutes unless the user changes the related setting by more than 10%. A Settings toggle "Tune Guard" (default on).
- JVM tests for rules 1, 3, 5 and 7.

---

## U10. Effects-on defaults

Note from the owner's message (the sentence was cut off): when the **master effects switch is turned on**, every engine should come up with a good sound by itself, instead of sitting at 0.0 until the user presses Apply Signature.

Implement:
- Turning the master effects switch on applies the **Signature default profile** for all three engines (Saturn Power, Spatial Suite, Crystal) at the tuned balanced values already in `SignatureTables`, with the 4-slot EQ flat, room off, AGC on, loudness-matched so the A/B does not jump in level, limiter always last at the honored ceiling, default gain stays 0.2.
- Ramp in over 300 ms using the existing smoothing, never a click or jump.
- Turning it off ramps back to the dry path. If the user changed values manually, turning effects back on restores **their** last values, not the defaults. Only the very first time uses the Signature defaults.
- Update the STATUS known-issue line about engines defaulting to 0.0 accordingly.
- Host test: first enable gives the default profile, off/on keeps user edits.

---

## U11. Onboarding (9 animated slides)

New file `screens/OnboardingScreen.kt`. Shown once on first launch (DataStore flag `onboarding_done`), re-openable from Settings > About > "Replay the tour". `HorizontalPager` with a drifting starfield background (cheap, 40 dots in one Canvas, parallax with page offset), page dots shaped as small pills, Skip top right, big Next at the bottom (becomes "Start listening" on the last slide).

Each slide: a drawn visual on top (animated, built from Canvas, driven by `pagerState.currentPageOffsetFraction`), a short title, two plain sentences, and a thin row of 2 or 3 spec chips in monospace-free small caps. Transitions: content fades and slides 24dp with parallax, visuals scale 0.92 to 1. Nothing slower than 500 ms. Copy is final; use it as written (typographic apostrophes).

**1. Meet Saturn** (visual: SaturnHero spinning, planets of stars behind)
Title: Meet Saturn
Body: We built this player because we wanted our own music to sound the way we hear it in our heads. It is a small engine, tuned by hand, and it is all yours.
Chips: float32 stereo · 64-bit filters · zero clipping path

**2. Nothing gets rounded away** (visual: a waveform drawn as smooth steps that refine into a clean curve)
Title: Nothing gets rounded away
Body: Your music runs through the whole chain as 32-bit floating point, from the first sample to your headphones. Where other players lose a little detail at every step, Saturn keeps it.
Chips: float32 pipeline · double-precision biquads · denormal guard

**3. Saturn Power** (visual: low-frequency waves pulsing a planet ring)
Title: Saturn Power
Body: This is where the weight comes from. It shapes the low end with harmonic reinforcement, so bass is felt on small speakers too, not just heard on big ones.
Chips: sub-harmonic synthesis · psychoacoustic bass · dynamic drive

**4. Spatial Suite** (visual: two dots widening into a 3D sound field, rotating)
Title: Spatial Suite
Body: Stereo is only left and right. The Spatial Suite builds depth and width around you by working on the phase and timing between your ears, with the center kept solid.
Chips: mid/side matrix · inter-aural delay · phase-coherent widening

**5. Saturn Crystal** (visual: a flat spectrum sprouting thin bright harmonics at the top)
Title: Saturn Crystal
Body: Compressed music loses its sparkle. Crystal brings the missing top-end air back by regenerating high harmonics, gently, so voices open up without turning harsh.
Chips: harmonic exciter · band-limited regeneration · air restoration

**6. Your own curve** (visual: four EQ curves stacking, bands appearing as 5, 10, 15, 20, 31)
Title: Four EQ slots, your own curve
Body: Four independent EQ slots, from 5 up to 31 bands each, with up to 20 dB of range and 28 starting presets. Stack them, switch them, compare them, nothing clicks while you move.
Chips: 5–31 band graphic EQ · ±20 dB · smoothed 10–30 ms

**7. Real rooms** (visual: ripples reflecting off a rectangle)
Title: Rooms, not echoes
Body: Room convolution places your music inside a real space, with early reflections and a natural tail. Small studio or open hall, you decide how much of it you want.
Chips: convolution reverb · early reflections · wet/dry mix

**8. Safe, always** (visual: a peak meter hitting a soft ceiling and bending under it)
Title: Loud, but never harsh
Body: A lookahead limiter sits at the very end of the chain and sees peaks before they arrive. Automatic gain control and loudness matching keep every comparison honest, so louder never fools you into thinking it is better.
Chips: lookahead limiter · AGC · loudness-matched A/B

**9. Hear it for yourself** (visual: A/B switch sliding, Saturn rotating)
Title: Now, hear the difference
Body: Flip between Signature and the untouched original at the same volume. If you cannot tell why you like one more, that is the engine doing its job. Your music is waiting.
Chips: Signature profile · bit-perfect bypass · tuned by ear
Button: Start listening

Implementation notes: `HorizontalPager(beyondViewportPageCount = 1)`, visuals use `graphicsLayer` for page-offset effects, one shared `InfiniteTransition` for ambient motion, haptic tick on page change, back on page 1 exits the tour only after a second back press. The last slide marks `onboarding_done`, then fades into Home.

---

## U12. About screen rewrite (Settings > About)

Keep the top block (Saturn hero, "SATURN", version line) but replace the short description and add scrollable spec sections below it. Keep the **Open source licences** block exactly as it is at the bottom (legal requirement). No other company or product names anywhere. Credit line is fixed: **Developed by Wisdom Tower LAB and its audio engineers.**

Layout: `LazyColumn`, each section is a soft glass card with a small section label in spaced caps, then a title line, then plain sentences, then a 2-column mini spec table (label left, value right). Cards fade/slide in as they enter the viewport (staggered 40 ms, once). Add a "Replay the tour" row and a "Tune Guard" shortcut row at the bottom of the first card.

Use this copy as written. It states only what the engine really does today.

**Header description (replaces the current paragraph)**
Saturn is a personal audio engine built by Wisdom Tower LAB. We wanted one place where precision, depth and clarity were the starting point, so every stage is built in house and tuned by ear by our audio engineers.

**SECTION: The engine**
Title: Float32 from first sample to last
Text: Decoded audio is converted once to 32-bit floating point stereo and stays that way through every stage. Filter state is kept in 64-bit double precision, so low frequencies stay accurate and long filters do not drift. Every control is smoothed over 10 to 30 ms, which is why nothing clicks or zips when you move it.
Spec: Internal format · float32 interleaved stereo | Filter state · 64-bit double | Parameter smoothing · 10–30 ms | Live parameters · 77 | Output · low-latency native path

**SECTION: Saturn Power**
Title: Bass you can feel, not just hear
Text: Power reinforces the low end with harmonics the ear reads as deep bass, so weight survives on phone speakers and small earbuds. It follows the music dynamically, tightening on fast kicks and opening up on long notes.
Spec: Method · harmonic low-end reinforcement | Behavior · dynamic, level-aware | Safety · always feeds the final limiter

**SECTION: Saturn Spatial Suite**
Title: Width and depth, with a solid center
Text: Spatial works on mid and side content separately and on the timing and phase between channels, so the stage opens up without hollowing out vocals. It stays phase-coherent, which means it folds down to mono without surprises.
Spec: Processing · mid/side with timing and phase shaping | Center image · preserved | Mono compatibility · maintained

**SECTION: Saturn Crystal**
Title: The air that compression took away
Text: Crystal restores high-frequency detail by regenerating the harmonics above what the file still holds, kept inside a controlled band and level. Voices gain presence, cymbals regain shimmer, and sibilance is watched so it never turns sharp.
Spec: Method · band-limited harmonic regeneration | Focus · presence and air | Control · amount with built-in ceiling

**SECTION: Equalizer**
Title: Four slots, one clean curve
Text: Each of the four slots is an independent EQ. Choose 5, 10, 15, 20 or 31 bands, set up to 20 dB of range, start from one of 28 presets or draw your own. Slots can be stacked or switched, and every move is smoothed.
Spec: Slots · 4 | Band layouts · 5 / 10 / 15 / 20 / 31 | Range · ±20 dB | Presets · 28

**SECTION: Room**
Title: A space around the sound
Text: Convolution places the music inside a measured-style space, with early reflections first and a natural tail after. You decide the mix, from a hint of air to a full hall.
Spec: Method · convolution reverb | Control · wet/dry mix | Tail · natural decay

**SECTION: Level and protection**
Title: Loud enough, never too loud
Text: Automatic gain control keeps loudness steady between songs. A lookahead limiter, always the last stage, sees peaks before they arrive and holds them under the ceiling. Starting volume is kept low on purpose, to protect your ears.
Spec: Final stage · lookahead limiter | Gain control · AGC | A/B comparison · loudness-matched | Default gain · 0.2

**SECTION: Playback**
Title: Built for a real library
Text: Playlists, lyrics, presets, a home-screen widget and offline playback all sit on the same engine. Nothing is sent anywhere. Your library and your settings stay on your device.
Spec: Library · on-device | Playlists · yes, with M3U | Lyrics · yes | Widget · 4×2

**SECTION: Made by**
Title: Wisdom Tower LAB
Text: Saturn is designed, written and tuned by Wisdom Tower LAB and its audio engineers. Every preset was auditioned on headphones, speakers and cheap earbuds before it shipped, because good sound should hold up everywhere.
Spec: Developer · Wisdom Tower LAB | Version · (read from BuildConfig)

Then the unchanged **OPEN SOURCE LICENCES** block.

If any spec line above is not true in code when you check it (for example the widget, M3U or lyrics are not wired), delete that spec line rather than keep a false claim, and note it in SESSION_LOG.

---

## U13. Finish

One final commit `docs: update status` per AGENTS.md section 4:
- STATUS.md: phase = Batch U implemented, Next task = push, run GitHub Actions, then device checks (list below). Add file-map lines for `Motion.kt`, `Press.kt`, `TuneGuard.kt`, `OnboardingScreen.kt`, new tests. Mark everything not compiled as UNVERIFIED.
- SESSION_LOG.md: 5-line entry.
- Do not tick ROADMAP boxes (nothing here is device-verified).

Device checks for the owner after CI builds: 1) scroll Library and Settings, no stutter; 2) favorite and heart toggle on/off and persist; 3) every switch flips back; 4) play to the end, press Play, restarts silently; 5) nav shows horizontal pill that glides; 6) mini player never shows text through it; 7) Saturn spins on play, eases on pause; 8) Tune Guard hint appears when stacking bass boosts; 9) first run shows 9 slides; 10) About reads clean and licences are intact.
