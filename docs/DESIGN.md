# SATURN DESIGN SYSTEM: Silver + Navy Glass

Mandatory for every screen. It overrides any visual detail in `docs/AI_STUDIO_BRIEF.md` section 4.4. Feature lists there still apply.

## 1. Look in one sentence
A dark navy night-sky background, with brushed-silver controls and frosted-glass panels floating on it. Precise, calm, expensive, like high-end hi-fi gear. No playful colour.

## 2. Banned (looks like generic AI/Material output)
- Stock Material 3 purple, teal, green or bright blue. Turn **off** dynamic color. Do not use `MaterialTheme` default colour schemes anywhere visible.
- Rainbow/mesh gradient blobs, neon glows, emoji icons, stock filled Material buttons, default `Switch`/`Slider`/`FloatingActionButton` look, heavy drop shadows, rounded-everything cartoon style, pure white text blocks.
- Third-party blur libraries unless they build with Kotlin 1.9.24 + Compose compiler 1.5.14 (Haze 1.x does not, assume no). Use the techniques in section 5.

## 3. Colour tokens (define once in `ui/theme/SaturnColors.kt`, reference only tokens)
| Token | Hex | Use |
|---|---|---|
| `Abyss` | #03070F | AMOLED base / deepest layer |
| `Navy900` | #060D1E | default screen base |
| `Navy800` | #0A1530 | gradient mid |
| `Navy700` | #0F1F44 | gradient top / raised surfaces |
| `Navy600` | #1A2D5C | outlines on navy, inactive tracks |
| `Silver100` | #F1F4F9 | primary text on dark, highlights |
| `Silver200` | #DDE3EC | titles, active icons |
| `Silver300` | #B7C0CE | secondary text |
| `Silver400` | #8E99AB | tertiary text, inactive icons |
| `Silver500` | #5F6B80 | disabled, ticks |
| `GlassFill` | white at 7% (dark) | panel fill |
| `GlassFillStrong` | white at 12% | pressed/selected panel |
| `GlassStroke` | white at 22% top-left to 4% bottom-right gradient | 1 dp panel border |
| `Warn` | #E8B04A | limiter gain reduction, clipping hint (functional only) |
| `Danger` | #E5646E | errors only |
There is **no accent hue**. Emphasis = brighter silver, white highlight, a little more glass opacity, and a soft ice-white glow (`Silver100` at 25% alpha, blur 12 dp) on the active element only.
Text contrast: body text on glass must stay >= 4.5:1 (Silver200 or lighter on Navy). Check this on every screen.

## 4. Typography and shape
- Use system fonts (no downloads). Large numerals (time, dB): `FontWeight.Light`/`Thin`, tabular figures (`fontFeatureSettings = "tnum"`). Titles: `Medium`, tight tracking (-0.2 sp). Small labels: ALL CAPS, `Medium`, +1.2 sp tracking, 11-12 sp, Silver400.
- Scale: 11 / 13 / 15 / 18 / 24 / 34 / 56 sp. Spacing grid: 4 dp base (4, 8, 12, 16, 24, 32).
- Corners: panels 24 dp, chips/buttons 16 dp, small controls 12 dp, mini-player 28 dp, album art 20 dp. Consistent concentric radii (inner = outer - padding).
- Icons: a custom, thin-stroke (1.75 dp) set drawn in code as `ImageVector`/Canvas paths in `ui/icons/SaturnIcons.kt`: play, pause, next, previous, shuffle, repeat, repeat-one, heart, heart-filled, queue, equalizer, sliders, search, settings, folder, album, artist, playlist, more, back, close, timer, speed, bluetooth, headphones, speaker. No emoji. Do not pull the big Material icons-extended dependency.

## 5. Glass recipe (implement as one reusable `GlassPanel` composable + `Modifier.glass()`)
Compose has no cheap live backdrop blur, so build the look from layers:
1. **Ambient background** (`SaturnBackground`, full screen, behind everything): vertical gradient Navy700 -> Navy800 -> Navy900, plus 2-3 very soft radial silver light pools (silver at 6-10% alpha, radius ~60% of width) that drift extremely slowly (60-90 s loops, disabled when reduce-motion is on). On the Now Playing screen, add the current album art, scaled to fill, blurred (`Modifier.blur(48.dp)` on API 31+, pre-downscaled 32x32 bitmap scaled up with bilinear filtering below 31), tinted toward navy with a Navy900 55% overlay, cross-faded 400 ms on track change.
2. **Panel**: rounded rect, fill = vertical gradient white 11% -> white 5% (top lighter), 1 dp border using `GlassStroke` gradient, inner top highlight line (white 18%, 1 dp, inset 1 dp), soft outer shadow `Abyss` 35% blur 24 dp offset y 8 dp (draw with a cheap layered rect, not elevation).
3. **Grain**: a 64x64 pre-generated noise bitmap tiled at 3% alpha over panels to avoid banding and give a frosted feel.
4. **Reduced transparency fallback**: if the user enables Settings -> "Reduce transparency", or the device is low-end (RAM <= 4 GB or API < 29), switch panels to solid Navy700 at 94% with the same border. Same layout, no blur layers.
Performance rules: at most one blurred layer on screen; never blur inside lists; use `drawWithCache`; the spectrum and meters draw in `Canvas` from a `State` read inside the draw scope so they do not recompose.

## 6. Components (all custom, in `ui/components/`)
- **RotaryKnob**: 72 dp. Outer ring = brushed silver (sweep gradient Silver400 -> Silver100 -> Silver400 -> Silver300 with fine radial hairlines), centre = navy glass disc with value text, 270 degree arc track (Navy600) with the active arc in Silver100 and a small white indicator dot. Drag vertically or in a circle; fine adjust with long-press then drag (1/10 speed); double-tap resets to default; haptic tick at the centre detent and at ends; label above (caps), value below. Spring animation 220 ms, no overshoot.
- **GlassSwitch**: 44x26 pill, track glass, thumb silver disc, on = thumb moves right and a faint ice-white glow appears.
- **GlassSlider** (seek and volume): 3 dp track (Navy600), played part Silver200, thumb 14 dp silver disc with soft glow only while dragging. Seek shows a floating time bubble in a glass chip while dragging.
- **TransportButtons**: play/pause = 72 dp circular glass disc with a silver ring and a 2 dp inner highlight; prev/next 48 dp ghost glass. Press = scale 0.96 + fill brighter, 120 ms.
- **SpectrumView**: 48-64 thin rounded bars, Silver300 -> Silver100 vertical gradient, tiny peak-hold caps (Silver100) that fall slowly, 60 fps, mirrored soft reflection below at 12% alpha. Smooth with attack 20 ms / release 160 ms.
- **MeterView**: slim horizontal L/R bars with dB ticks; limiter gain-reduction bar drawn downward in `Warn` only when GR > 0.5 dB.
- **EqCurveView**: glass card, log-frequency grid (faint Navy600 lines at 100 Hz, 1 k, 10 k), the response curve as a 2 dp Silver100 line with a soft filled gradient below (Silver100 at 14% -> 0%), 20 draggable band handles (14 dp silver discs; selected one gets a glow and a glass tooltip showing freq/gain/Q), pinch to change Q, optional live spectrum behind at 8% alpha.
- **ChainStrip**: horizontal row of glass chips in signal order (Gain, Clarity, Sub Bass, Spatial, EQ, Dynamics, Room, Limiter). Chip = icon + name + bypass dot; tap toggles, long-press opens that module's panel. Active chips have the ice glow.
- **GlassNavBar**: floating pill (height 64 dp, 16 dp from the bottom, 20 dp side margins) with 5 icons: Home, Library, Now Playing (centre, slightly larger), Sound, Settings. Selected icon = Silver100 with a small glass "puck" behind it that slides between tabs (200 ms).
- **MiniPlayer**: glass bar above the nav pill, 56 dp, album art 40 dp, title/artist, thin progress line along the bottom edge, play/pause; swipe up opens Now Playing (shared-element-style art transition).
- **Lists**: track rows 64 dp, no dividers, 12 dp art, title Silver100 15 sp, artist Silver400 13 sp, currently playing row has a glass highlight and a 3-bar animated equaliser glyph.

## 7. Screens (layout intent)
- **Now Playing**: blurred art background; square art (88% width) on a glass frame with a faint reflection; title (24 sp Medium) + artist; format badge chip (e.g. "FLAC 96 kHz / 24-bit", "Enhanced" when the chain is on); seek slider with times in Light tabular numerals; transport row; below, the spectrum; a bottom sheet (glass, drag up) holds queue, lyrics, and quick sound toggles (Clarity, Sub Bass, Spatial, Dynamics as 4 small knobs).
- **Sound**: top master switch + preset selector chip; ChainStrip; tab row (EQ | Enhance | Room | Output). EQ tab = curve + band editor + preamp + auto-preamp toggle. Enhance tab = 2x2 grid of knobs per module with a short caps description. Room tab = IR loader card, wet/dry, pre-delay. Output tab = device info card (rate, burst, buffer, mode, xruns, CPU %) + limiter ceiling + bit-perfect toggle.
- **Library**: large glass search field, segmented glass tabs (Tracks, Albums, Artists, Folders, Playlists), alphabet fast-scroller as a thin glass rail.
- **Home**: greeting-less, just: Continue listening card, Recently added row, Most played row, Playlists row. Cards 140 dp art with glass caption.
- **Settings**: grouped glass cards; theme (Navy / AMOLED Abyss / optional light "Silver Mist" last), reduce transparency, reduce motion, ReplayGain, crossfade, gapless, sleep timer default, library folders, licences.
- **Car mode**: huge glass transport buttons, art, title only.

## 8. Motion and feedback
- Durations: 120 ms press, 200-300 ms transitions, 400 ms art cross-fade. Easing `FastOutSlowIn`; springs only for knobs/handles, `dampingRatio` ~0.8, no bounce.
- Screen transitions: fade-through with 8 dp vertical shift. No slide-overs that fight the nav pill.
- Haptics: light tick on toggles and detents, none on scrolling.
- Honour system "Remove animations" and the in-app Reduce motion switch.

## 9. Home-screen widget and notification
- Widget: 4x2 glass-look (solid navy with 1 dp silver border, since widgets cannot blur): art, title/artist, 3 transport buttons in silver.
- Notification: Media3 style, colour-tinted to Navy700, silver icons; small icon is a monochrome silver Saturn ring glyph.
- App icon: navy rounded square, thin silver ring tilted like a planet ring around a soft silver sphere. Provide as adaptive icon vectors (no PNGs required).

## 10. Acceptance check for UI work
Each screen is reviewed against: only tokens from section 3 used; no banned items; text contrast >= 4.5:1; works with Reduce transparency on; spectrum/meters do not trigger recomposition; 60 fps scroll on library lists; every control has a content description.
