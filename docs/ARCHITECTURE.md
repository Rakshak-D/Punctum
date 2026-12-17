# Architecture

How Punctum is put together, and why. For install and usage see the [README](../README.md).

## Layout

```
app/src/main/kotlin/io/activitytape/widget/
  domain/   IST day model, windows, streaks, comparisons, insights. Pure Kotlin, unit-tested.
  data/     GitHub client, sync engine, snapshot store, settings, Deep-ML progress.
  work/     WorkManager scheduling and the sync policy.
  widget/   RemoteViews provider, tape bitmap renderer, commit-list service.
  ui/       Compose app: pages, tape scrubber, punched-hole controls.
app/src/test/         JVM unit tests (sync, coverage, data, widget layout guard, domain).
app/src/androidTest/  Widget render and audit tests, UiAutomator app flows. All offline, in a sandbox.
tools/                Local toolchain, screenshots, frame-time and data-verification scripts.
```

The package id `io.activitytape.widget` predates the name Punctum and stays so installs upgrade in place.

## Data model

A **snapshot** is everything the app knows: commits, pull-request counts, optional learning progress, and the **verified interval** `coverageStart..coverageEnd`. Days are bucketed by author date in India Standard Time. It is stored as `snapshot.json` (atomic replace, previous valid copy kept as `.bak`) with settings in SharedPreferences. Backup is off.

The verified interval is the only source of exact counts, including zero. Version 2 snapshots also record sampled days outside the interval. A sampled day can show indexed rows with a trailing +, while a missing reading shows a dash. Disconnected cache islands stay on disk outside the index. Hiding repositories happens before indexing. The app, widget and Android 8–11 collection service share the same index for a snapshot, filter set and IST day.

### Sync

GitHub commit search without a token allows ten requests a minute and returns at most 1000 results per query. The engine spends at most eight requests per sync and asks with timestamp-exact IST bounds (`author-date:2026-12-17T00:00:00+05:30..2026-12-17T23:59:59+05:30`), because a plain date is a UTC day.

On a cold sync the profile endpoint must confirm the username. Each search row must belong to that author. Reject malformed counts and distrust inconsistent page lengths, unexpected dates and out-of-order results. Repository languages come from up to three pages of recently pushed public repositories, refreshed every six hours.

Each query is judged:

| Outcome | When | Effect |
|---|---|---|
| complete | every result seen, total ≤ 1000 | the whole window becomes verified |
| truncated | the 1000-result cap or the page limit cut it off | only the days newer than the oldest fetched commit are verified |
| uncertain | `incomplete_results`, a total mismatch, duplicates, malformed rows | no new verification. Retire today’s prior exact count and reopen earlier days if new rows contradict them |

1. **Recent window**: from three days before the verified end (or the last 30 days when there is none) to today. If it does not touch the existing interval, the interval restarts at the new window rather than claiming the gap between them. Old commits are kept, but outside the interval.
2. **Backfill**: one 14-day chunk per sync, newest first, up to 180 days, extending the interval by whatever the chunk verified. A day too busy for any chunk to verify sets a history floor. Its retrieved rows remain available even when the chunk verified no complete day.
3. **Pull-request counts** run last, and keep their previous value marked cached when the budget is spent.

### Sync policy

`SyncPolicy.allows(syncHours, login, userAsked)`: nothing runs without an account; an explicit request always runs; everything else needs a sync interval above zero. App start, widget add or refresh, the midnight redraw, the periodic job and the backfill chain all go through it, so **manual** means manual.

One-time requests carry a persistent revision. Changing accounts, clearing the cache or changing the learning source invalidates pending work. Each worker checks again inside the serialization lock and before publishing. An explicit request replaces pending immediate work and may continue backfill even in manual mode.

There is no built-in account. A first run shows a welcome page. Installs that predate this keep the account found in their stored snapshot.

## Widget

RemoteViews cannot draw custom shapes, fonts or transparency. The widget therefore renders three `ALPHA_8` bitmap masks (paper with real transparent holes, ink, accent), and the launcher tints them, so wallpaper colours and light/dark stay live. Compositions: strip, small, wide, tall, chosen from the size the launcher gives. Android 12+ supplies a size map so the launcher chooses; earlier versions get one render per orientation.

- 30 column click targets select a day. Each widget keeps a separate selection. A narrower tape shifts to keep that date visible. The next render after 20 minutes returns to today.
- The tall layout has a commit list (`RemoteCollectionItems` on Android 12+, a `RemoteViewsService` before).
- Bitmap memory is bounded: if the masks would exceed the launcher's limit the render scales down.
- A non-waking, inexact alarm requests a redraw for the earliest of IST midnight, selection expiry and a sync timeout. Android can defer delivery.
- Provider callbacks hand rendering to a serial executor with goAsync. A rejected update falls back to a bitmap-free reload control. Other widget IDs still run.

## App

Compose, with no stock Material controls: buttons, switches and chips are built from the same punched-hole vocabulary, which keeps touch targets at 48 dp or more.

The tape can show up to 180 days in sheets of 30, 60 or 90. Each sheet is anchored to today. A deep link starts a fresh reading, resetting the scroll position and interval filter.

Anything that follows a finger (the selected index, the hero numeral, the date) is read in the draw phase, so a drag changes no composition state. Draw modifiers are `remember`ed with stable keys: a `drawWithCache` rebuilt from a fresh lambda every recomposition would rebuild its cache every time.

## Design

A printer's proof of a day's work: one sheet, a punched focusing slot, an off-centre figure. Ink on paper, with two accents; every other tone is the ink at some opacity.

- Type: Fraunces (variable, optical size and softness) for figures and headlines, Instrument Sans for prose, JetBrains Mono tracked and upper-case for machine markings. The widget numerals are drawn into the bitmap so no launcher substitutes a font.
- Palettes: ember (fallback), signal, moss, orchid, tide, slate and wallpaper (default, Android 12+ dynamic colour). `WidgetColours` is the single place that turns palette + the app's Light/Dark/System choice into widget colours: on Android 12+ a light/dark pair the launcher picks from (System) or both set to one side (Light/Dark); wallpaper uses system-tone resources (`pt_l_*`, `pt_d_*`, `pt_*`); below 12 one resolved colour. Changing appearance re-renders every widget.
- **Selection** is one idea everywhere: a column being read (`ui/Reader.kt`; `TapeArt` draws the same geometry into the widget's accent mask). Pawls close on it from above and below, its holes fill with the accent, and an empty position shows a small accent dot, so an empty day is as visible as a busy one. The app glides the pawls between columns and snaps them while a finger is down or when reduced motion is on. Nothing is outlined. `theSelectedColumnIsReadOnEveryKindOfDay` checks the widget geometry for today, a quiet day and a busy day at every layout.
- Settings cycles through size samples with the same renderers and hues as the launcher gets, so what is shown is what will be drawn.
- **Two designs, two providers.** `PunctumWidget` (the tape, `TapeArt`) and `DiscWidget` (a subclass; the reel, `DiscArt`) are separate launcher entries, so each has its own picker preview and every placed widget keeps its own design, size and day. `PunctumWidget.designOf` reads the design from the provider that owns the id; everything else (sync, selection TTL, the midnight alarm, serialised rendering, palette tinting) is shared. Both renderers produce the same `Art` (paper/ink/accent masks) and `Geo`; the Disc reports `prev`/`next`/`home` rectangles that the three static `step_*` views in `widget_punctum.xml` are placed over, instead of the tape's 30 column targets. `ids()` covers both providers; the shared alarm is cancelled only when the last widget of either design goes.
- **The dusk.** `ui/Desk.kt` (`Aurora`) is the field behind the paper: a pure function of position evaluated on a 36-column grid and stretched, so palette contrast can be asserted on a device without rendering (`AtmosphereDeviceTest`). `paperWithHoles` clears holes (`BlendMode.Clear`) so the field shows through, and rims them in ink. `ui/Status.kt` draws empty, offline, paused and first-sync states as feeding tape.
- No score, achievement marks, shadows or extra gradients. Reduced motion (animator scale 0) is honoured; font scale is honoured up to 1.3× on the widget.
- Considered and rejected: a contribution-grid clone (indistinguishable from GitHub's), ring charts (poor at 4 × 2), a card dashboard.

## Performance

Measured on an Android 14 emulator (host GPU, 1080 × 2400, 60 Hz) with `adb shell dumpsys gfxinfo … framestats` (`tools/frame-stats.py scrub|scroll`), on the minified release build, scrubbing the tape across fixture data in four runs of 120 frames. These are emulator figures, not a phone's. Total frame time includes waiting for vsync, so it sits near 17 ms however cheap the frame is.

| Scrub, release build | 2.1.0 (3 repeats) | 2.2.0 (3 repeats) |
|---|---|---|
| Frame total p95 | 20.1 – 21.7 ms | 19.0 – 19.3 ms |
| Main thread p95 / p99 | 4.4 – 4.8 / 11.0 – 16.4 ms | 3.9 – 4.4 / 8.1 – 13.7 ms |
| Main thread max | 14.3 – 20.5 ms | 9.1 – 19.2 ms |

The gain is small. On a **debug** build the same gesture showed one ~40–60 ms main-thread frame per swipe, when the selected day settled and about fourteen commit rows were recomposed and measured. Release builds (R8, no debug composition checks) do not show it, so that number says more about debug builds than about the app. Draw caches are now stable across recompositions, which is what the small release-build gain comes from.

Nothing here supports a claim of a constant 60 FPS, and nothing was measured on a phone. A frame-time test in the instrumented suite asserts that scrubbing costs no more than about twice scrolling the same screen, and it fails when no frames were captured instead of passing on nothing.

## Tests

- **Unit (JVM)**: IST day grouping, windows, streaks, week comparison; the sync engine against a fake GitHub that honours the exact search syntax, including offline gaps, truncation, uncertain windows and backfill on a 45-commits-a-day account; snapshot persistence and legacy decoding; and a guard that every widget layout inflates through RemoteViews.
- **Instrumented**: widget rendering at many sizes, palettes and states; a bound-widget audit (bitmap limit, midnight redraw, offline refresh, per-orientation renders); the manual-sync policy on the widget paths; app flows driven by UiAutomator. Use a disposable emulator. An offline fake replaces GitHub, and fixtures change preferences, files and scheduled work.
- `tools/verify-counts.py <login>` recomputes figures from the GitHub API for comparison with the app.
