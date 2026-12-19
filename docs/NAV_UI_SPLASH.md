# BATCH N: app shell (navigation, drawers, settings), branding and animated splash

Companion to `docs/DESIGN.md` (silver/navy glass look, mandatory) and `docs/SIGNATURE_SOUND.md`. **Order:** Batch S -> **Batch N (this file)** -> Batch C -> rest of D -> E. Batch N gives the owner a complete, good-looking app shell early, so the Signature effects can be heard and tuned from a real UI.

## 1. Branding and assets
The owner's Saturn image (planet with rings on black space) is the app icon and splash hero. Three processed PNGs are supplied by the owner and committed in the **repo root** (phone-friendly upload):
- `saturn_planet.png` - 1400x627 RGBA cut-out of the planet and rings (transparent space), for the splash and for empty states, drawer header, About.
- `ic_launcher_foreground.png` - 432x432 RGBA adaptive-icon foreground (planet tilted, rings reaching the edge).
- `ic_launcher_monochrome.png` - 432x432 white-on-transparent version for Android 13+ themed icons.
They are plain files at the repo root, not in `res/`. Make the build pick them up **safely**:
1. In `app/build.gradle.kts` add a `Copy` task `copyBrandAssets` that copies those three files from `rootProject.projectDir` into `build/generated/brandRes/drawable-nodpi/` and register that folder as an extra res dir whose dependency is the task (for example `android.sourceSets.getByName("main").res.srcDir(copyBrandAssets.map { ... })`, so Gradle knows `mergeDebugResources` depends on it). Verify the Kotlin DSL carefully; a wrong task dependency fails the build.
2. **Fallbacks so the build never breaks if the files are missing:** also commit vector drawables with the same names in `app/src/main/res/drawable/` (`saturn_planet.xml`, `ic_launcher_foreground.xml`, `ic_launcher_monochrome.xml`): a simplified Saturn (gradient sphere + elliptical ring, tilted 20 degrees) in the palette of `DESIGN.md`. When the PNGs exist, the `drawable-nodpi` versions win automatically (same resource name, different qualifier).
3. Adaptive icon: `res/mipmap-anydpi-v26/ic_launcher.xml` and `ic_launcher_round.xml` with `<background>` = `@drawable/ic_launcher_background` (vector: radial gradient `Navy700` centre -> `Abyss` edge, 20-30 tiny silver stars at 20-60% alpha, no text), `<foreground>` = `@drawable/ic_launcher_foreground`, `<monochrome>` = `@drawable/ic_launcher_monochrome`. Notification small icon: a separate monochrome vector (sphere + ring silhouette).
4. Keep `saturn_planet` usage behind one composable `SaturnMark(size, animated)` so it can be swapped later.

## 2. Splash (animated)
**System splash (Android 12+ and the compat library):** `androidx.core:core-splashscreen`, `installSplashScreen()` in `MainActivity`, window background `Navy900`, icon = foreground drawable, `setKeepOnScreenCondition` held only until the first frame and `NativeEngine.create()` finish. Keep it under 300 ms; it hands off to our own animated splash with no flash (same background colour, planet at the same centre).
**In-app animated splash (`SplashScreen` composable, 1.8 s minimum, 3 s maximum, skippable by tap, setting "Splash animation" on/off in Settings -> Appearance):**
1. `t=0-400 ms`: `SaturnBackground` (navy gradient + procedural twinkling stars drawn in `Canvas`, 60-90 stars, each a slow sine alpha 0.3-1.0, two parallax layers drifting 1-3 dp/s).
2. `t=0-700 ms`: planet fades in (alpha 0->1) and scales 0.86->1.0 with `FastOutSlowIn`; it keeps a slow 2 dp breathing drift and a 1.5 degree rotation sway for the whole splash.
3. `t=300-1500 ms`: a diagonal **ring light sweep**: a soft white-silver linear gradient band (alpha 0.55) moves across the planet bitmap, drawn with `BlendMode.SrcAtop` so it only lights the planet and rings, never the empty space.
4. `t=0-1200 ms`: a soft radial silver glow behind the planet pulses once (alpha 0 -> 0.14 -> 0.06).
5. `t=700-1400 ms`: wordmark **SATURN** below the planet, thin weight, silver, letter-spacing animating 0.6em -> 0.14em while fading in; under it a small caps line "AUDIO ENGINE" in `Silver400`, fading 200 ms later.
6. `t=1400+ ms`: three tiny dots orbit along the ring ellipse as the loader while the app initialises (engine create, DataStore, Room open, library scan kick-off). Real loading never blocks on the animation, and the animation never waits past 3 s.
7. **Exit:** when ready and minimum time passed: scale 1.0 -> 1.06 and alpha 1 -> 0 over 320 ms, crossfading to Home. Respect "Reduce motion": show a static frame, 400 ms cross-fade only.
All animation values via `Animatable`/`rememberInfiniteTransition`; draw in `Canvas`/`graphicsLayer` (no recomposition per frame). Test on a mid-range phone: no dropped frames.

## 3. Navigation shell
### 3.1 Top bar (glass, `GlassTopBar`)
- Height 64 dp, transparent over `SaturnBackground`, becomes a glass panel (blur-less glass recipe) once content scrolls under it.
- **Home / Library:** hamburger (opens left drawer) + title + search + overflow. Library adds sort and view (list/grid) actions and a segmented glass tab row below (Tracks, Albums, Artists, Genres, Folders, Playlists).
- **Detail screens (album/artist/playlist/folder):** back arrow, collapsing header with art, title, play/shuffle glass buttons, overflow.
- **Sound:** title, master Enhancement switch, output-class chip, A/B button.
- **Now Playing:** collapse chevron, "Playing from ..." title, overflow, and the action row (add to playlist, favourite, sound menu, queue/lyrics, sleep timer, Wi-Fi transfer, settings, expand).
- **Selection mode:** top bar morphs into a contextual bar: count, select all, add to playlist, queue next, delete, share, close.
- **Search:** expands inline into a glass field with recent searches, filters (Tracks, Albums, Artists, Playlists, Folders) and instant results.

### 3.2 Bottom navigation (`GlassNavBar` plus `MiniPlayer`)
- Floating glass pill (64 dp high, 16 dp above the bottom inset, 20 dp side margins) with 5 destinations: **Home, Library, Now Playing (centre, larger), Sound, More**. A sliding glass "puck" follows the selected tab (200 ms), selected icon `Silver100`, others `Silver400`, labels shown only on the selected tab.
- The **Now Playing** tab icon is the tiny spinning Saturn mark that pulses subtly with the bass level when music plays (can be disabled).
- **MiniPlayer** sits directly above the pill: art, title/artist, play/pause, thin progress line; swipe up opens Now Playing, swipe left/right = next/previous, long-press = quick sound popover (A/B, Signature, output chip).
- Auto-hide: the pill and mini-player slide down 100% on scroll-down in long lists and return on scroll-up or when a tab is tapped. Never covers list content: lists get bottom padding equal to the combined height.
- **More** tab opens a glass bottom sheet grid: Playlists, Favourites, Recently added, Most played, Folders, Sleep timer, Wi-Fi transfer, Output profiles, Settings, About. (Also reachable from the drawer.)
- Badges: dot on Sound when Signature is on; count on Library during scanning (progress ring).
- Tablet / width >= 840 dp: replace the pill with a glass **navigation rail** on the left; Library + Now Playing two-pane.

### 3.3 Drawers
- **Left main drawer** (`ModalNavigationDrawer`, glass panel 304 dp, scrim `Abyss` 55%): swipe from the left edge or hamburger. Header: `SaturnMark` (slowly rotating ring), app name, subtitle "N tracks - X h Y min". Sections with thin dividers and caps labels:
  - Library: Songs, Albums, Artists, Genres, Folders, Playlists, Favourites, Recently added, Recently played, Most played.
  - Sound: Equalizer, Signature (Power / Spatial / Crystal), Effects, Output profiles.
  - Tools: Sleep timer, Wi-Fi transfer (shows address when running), Scan library, Backup/Restore.
  - App: Settings, About, Quit (stops playback and the service after confirmation).
  Selected row = glass highlight with a 3 dp silver bar on the left. Counts on the right in `Silver400`.
- **Right queue drawer** (landscape and tablets; on phones it is the Now Playing bottom sheet): drag to reorder, swipe to remove, "Clear", "Save as playlist", current item pinned with a mini equaliser glyph.
- **Settings detail drawer** (tablets): master-detail, categories on the left, content on the right.
- All drawers and sheets: predictive back animations, scrim tap closes, 260 ms enter, 200 ms exit, focus trapped for accessibility.

### 3.4 Transitions, gestures, insets
- NavHost with fade-through (200 ms + 8 dp vertical shift) between tabs; shared-element-style art transition between MiniPlayer and Now Playing; album grid -> detail uses container transform.
- Edge-to-edge, gesture-navigation aware, display cutouts, IME insets on search. Landscape and tablet layouts usable.
- Predictive back, state restoration (selected tab, scroll positions), deep links from notification (open Now Playing) and widget (open Library).

## 4. Settings (complete and well organised)
**Structure:** `Settings` screen = searchable list of glass category cards; each opens a page. Components (all custom, glass): `SettingSwitch`, `SettingSlider` (value label, units, reset-to-default on long-press), `SettingChoice` (opens a bottom sheet with radio rows, never the stock dropdown), `SettingStepper`, `SettingAction`, `SettingInfo`, section headers in caps. Every row has a title, a one-line description, and a content description. Top-right of each page: "Reset this page". A search field at the top finds any setting by name and jumps to it, highlighting the row. Changes apply live and persist (DataStore); sound-related ones go through `ParamStore` and presets.
**Categories (every item from `PARITY_PLAN.md` 2.1/2.2 and `EFFECT_MODES.md` must exist):**
1. **Playback:** fade in/out on pause/resume, resume position (threshold choices), crossfade manual / auto + time, gapless on/off, gap time, ReplayGain mode + preamp, playback speed + pitch correction, balance, mono output, FF/REW interval, repeat/shuffle defaults, stop after current, skip silence (optional).
2. **Sound and output:** master Enhancement switch, Signature defaults, output class per device (auto/manual), native sample rate / high-resolution mode, DSD to PCM rate, bit-perfect when enhancements off, limiter ceiling, output info (rate, burst, buffer, exclusive, xruns, CPU), safe-start volume.
3. **Library:** folders to scan / exclude, minimum track length, scan now, rescan, hide short files, sort defaults, grouping (album artist), show/hide tabs.
4. **Tags and lyrics:** tag character set (with live preview and extra charsets incl. Arabic/Greek/Turkish/Thai/Vietnamese), album art from tag, lyrics sources (embedded, .lrc), lyric font size, keep screen on for lyrics.
5. **Headset and Bluetooth:** auto-start on headset, auto-start on Bluetooth, ignore first Bluetooth Play, pause on unplug, resume after call, headset button actions (single/double/triple press mapping), shake gestures (on/off, sensitivity, actions).
6. **Appearance:** theme (Navy, AMOLED Abyss, Silver Mist light), reduce transparency, reduce motion, splash animation on/off, now-playing background style (art blur / ambient / solid), spectrum style, show bass-pulse on the nav icon, font scale, haptics, language (System, English, Amharic) with proper Ethiopic font fallback.
7. **Storage and transfer:** Wi-Fi transfer (port, PIN, auto-stop), import/export folder, cache size and clear, playlist auto-backup (interval, keep N), restore.
8. **Notifications and widget:** notification style, actions shown, lock-screen controls, widget style/opacity.
9. **Advanced and developer:** debug workbench (the old Batch A/B screen), audio buffer multiplier, logging, reset all settings (confirm), export settings/presets as one JSON file, import.
10. **About:** version, build, `SaturnMark` animation, licences (Oboe Apache-2.0 etc.), "What is Saturn", links.

## 5. Cool details (keep subtle, all respect Reduce motion)
- Orbit loader (three dots around a thin ellipse) for loading and scanning; pull-to-refresh uses the same ring.
- Empty states use `saturn_planet` small with a caption (no library yet, no results, empty queue).
- Cover fallback when a track has no art: generated navy/silver gradient with the track's initial letter and a faint ring arc, derived from the track id so it is stable.
- Ambient colours: extract a dominant colour from the art (Palette-style, own implementation) and tint the navy background by at most 12% so the palette stays silver/navy.
- Skeleton loaders with a glass shimmer; haptic tick on tab change and toggles; drawer header ring rotates a few degrees following scroll.
- Sound-reactive: the Now Playing tab icon and the drawer mark pulse with the low-band level from `AnalyzerTap` (2-3% scale, off in Reduce motion).

## 6. Acceptance
- No default Material look anywhere; only tokens from `DESIGN.md`; contrast >= 4.5:1; works with Reduce transparency.
- Splash starts instantly, never blocks, hands off with no white/black flash; icon is the supplied Saturn on navy in all launcher shapes, and themed icon works.
- Every setting listed exists, persists across restart, and is searchable. Settings search finds items by name.
- Drawer, bottom pill, mini-player and sheets behave as specified at 360 dp phone width, landscape, and 840 dp tablet; predictive back works.
- `docs/STATUS.md` and `docs/SESSION_LOG.md` updated; CI build passes with and without the three PNGs present.
