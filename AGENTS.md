# AGENTS.md — Rules for any AI agent working on Saturn

Owner uses free-tier accounts and works **from a phone** (no local Android Studio). Limited context, limited messages. Be fast, small, and push often.

## 1. Start (max 2 file reads before working)
1. Read `docs/STATUS.md` (current phase, next task, file map).
2. Read only the **one** ROADMAP.md section for the current phase (use offset/limit or search; never read the whole file).
3. Open only files listed in the file map for the task. **Never scan or read the whole repo.** If a needed file is not in the map, search by name/grep, then add it to the map.

## 2. Work
- One task at a time: the "Next task" in STATUS.md. Do not start other phases.
- Touch about 5 files or fewer per task. Prefer small edits over rewriting files.
- Do not stall: if a detail is unclear, pick the sensible default, note it in the session log, and keep going. Ask the owner only if truly blocked.
- Do not re-print large files or long explanations in chat. Output code, push, report in 3 lines.
- **Build/test loop = GitHub Actions.** `.github/workflows/build-apk.yml` (template in `docs/ci/build-apk.yml`; the owner must add it via the GitHub web UI because agent connectors cannot write to `.github/workflows`) builds a debug arm64 APK on pushes touching `app/` and uploads artifact `saturn-debug-apk`. After pushing native/Kotlin changes, tell the owner to check the Actions run and paste any error. Pure-C++ logic should also get a host test in `tests/` (g++ only, no Android).
- CI: keep only that lean workflow. No other workflows or big binaries unless asked.

## 3. Push quickly
- Commit and push after **every working step**, not at the end. Unfinished work is pushed too, with `wip:` prefix.
- Push to `main` directly unless the owner asks for branches.
- Commit format: `<phase>: <what>` e.g. `p1: add SPSC ring buffer`, `p4: crystalizer exciter`, `docs: update status`, `wip: ...`.
- Use a single multi-file push when a step changes several files.

## 4. Self-maintenance (end of EVERY session, even a short one)
In one final commit `docs: update status`:
1. **`docs/STATUS.md`**: update current phase, tick finished items, set a clear single **Next task**, update the file map (add new files with 1-line purpose, remove deleted ones), note known issues and what is **verified vs unverified**.
2. **`docs/SESSION_LOG.md`**: add one entry at the top, max 5 lines (date, done, next, issues). Keep only the latest 15 entries; roll older ones into one line in the "Older" section.
3. **`ROADMAP.md`**: tick a checkbox only when the whole roadmap item is done **and verified** (builds + runs). Do not rewrite the plan. If the plan must change, add a dated line under "Plan changes" in STATUS.md instead.

If the session may end abruptly (low context/messages left), do step 4 **first**, then continue.

## 5. Audio engine rules (quality guard)
- Audio callback thread: **no allocation, no locks, no logging, no JNI calls, no file I/O**. Use lock-free SPSC queues and preallocated buffers.
- Internal processing is `float32` interleaved stereo; filter state (biquads) in `double`.
- Every user-facing DSP parameter is smoothed (about 10-30 ms ramp) to avoid clicks.
- Keep the chain order from ROADMAP.md section 3. The limiter is always last.
- Each DSP module = own `.h/.cpp` in `app/src/main/cpp/dsp/`, with a `process(float*, int frames)` method and a bypass flag.
- Guard against denormals and NaN. Test with silence, full-scale and sweep inputs before pushing when possible.
- Never ship a default volume that can hurt ears: default gain stays low (0.2), limiter ceiling honored.

## 6. Repo map (top level)
- `ROADMAP.md` — master plan (read per-phase only)
- `docs/STATUS.md` — live state, next task, file map (always read first)
- `docs/SESSION_LOG.md` — short history
- `docs/ci/build-apk.yml` — APK build workflow template
- `app/` — Android app (Kotlin UI + C++ engine under `app/src/main/cpp/`)
- `tests/` — host-side C++ tests
