# Architecture

How Punctum is put together, and why. For install and usage see the [README](../README.md).

## Layout

```
app/src/main/kotlin/io/activitytape/widget/
  domain/   IST day model, windows, streaks, watches, scores, points and recaps. Pure Kotlin, unit-tested.
  art/      Paper stocks, pricked figures and the geometry of the disc. Shared by the app and the widgets.
  sound/    The synthesised comb and the thread that plays it.
  data/     GitHub client, sync engine, snapshot and point stores, settings, Deep-ML progress.
  work/     WorkManager scheduling and the sync policy.
  widget/   RemoteViews providers, bitmap renderers, commit-list service.
  ui/       Compose app: Day, Roll, Points, settings and About.
app/src/test/         JVM unit tests (sync, coverage, data, art, music, points, widget layout guard, domain).
app/src/androidTest/  Widget render and audit tests, UiAutomator app flows. All offline, in a sandbox.
tools/                Local toolchain, icon, screenshots, frame-time and data-verification scripts.
```

The package id `io.activitytape.widget` predates the name Punctum and stays so installs upgrade in place.

## Data model

A **snapshot** is everything the app knows: commits, pull-request counts, optional learning progress, and the **verified interval** `coverageStart..coverageEnd`. Days are bucketed by author date in India Standard Time. It is stored as `snapshot.json` (atomic replace, previous valid copy kept as `.bak`) with settings in SharedPreferences. Backup is off.

**Points** are the user's own and cannot be fetched again, so they live in a separate file, `points.json`, keyed by account and written the same careful way (temporary file, sync, atomic move, a backup that is only replaced by a file that still reads). A point stores the whole commit, so it outlives the 180-day history. Clearing the cache or changing the account never touches this file.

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

RemoteViews cannot draw custom shapes, fonts or transparency. The widget therefore renders one `ALPHA_8` bitmap mask for each ink (`Layer`: sheet, body, ink, lit, spot) and the launcher tints them, so wallpaper colours and light/dark stay live. A layer that has nothing on it is not sent. Compositions: strip, small, wide, tall, chosen from the size the launcher gives. Android 12+ supplies a size map so the launcher chooses; earlier versions get one render per orientation.

- **Two designs, two providers.** `PunctumWidget` (the tape, `TapeArt`) and `DiscWidget` (a subclass; the day, `DiscArt`) are separate launcher entries, so each has its own preview and every placed widget keeps its own design, size and day. Both use the drawing kit in `Plate.kt` and return the same `Art` (masks) and `Geo` (where things are). `ids()` covers both providers, and the shared alarm is cancelled only when the last widget of either design goes.
- `Geo` places the static views of `widget_punctum.xml` over the picture: 30 column targets on the tape, step and home controls on the disc, the question, the refresh and its spinner. Each widget keeps a separate selection. The next render after 20 minutes returns to today.
- The tape's holes are transparent, so the wallpaper shows through. The disc's are painted, because on a dark disc a real hole reads as a stain.
- The tall layout has a commit list (`RemoteCollectionItems` on Android 12+, a `RemoteViewsService` before). The ring on a row sends `punctum://point/<day>/<key>` to `OpenLinkActivity`, which toggles the point without opening anything. Only a commit that is in the index can be marked.
- Bitmap memory is bounded: if the masks would exceed the launcher's limit the render scales down.
- `WidgetColours` is the single place that turns the paper setting, the month being read and the Light/Dark/System choice into colours. On Android 12+ it sends a light/dark pair the launcher picks from (System) or both set to one side; wallpaper uses system-tone resources (`pt_*`, `pt_l_*`, `pt_d_*`); below 12 it sends one resolved colour. Every colour is set on every update, because launchers reuse views.
- A non-waking, inexact alarm requests a redraw for the earliest of IST midnight, selection expiry and a sync timeout. Android can defer delivery.
- Provider callbacks hand rendering to a serial executor with goAsync. A rejected update falls back to a bitmap-free reload control. Other widget IDs still run.

## App

Compose foundation only, with no Material controls. Three pages share one `Dial`, the state of the disc: which day it is on, how far it is turned, and what has just passed the comb.

- `Rosette` is the disc's geometry: minute to angle and radius, and a stroke back to minutes. The app and the widget draw from it, so a hole is in the same place on both.
- `Printed(month)` lays a page on that month's paper. `LocalPrint` holds its colours. The roll and the points show several months at once and ask `LocalPress` for each.
- The disc claims a stroke only when it goes round (its tangential part is larger than its radial part at touch slop). Other strokes are left to the page, which scrolls.
- What follows a finger is read in the draw phase. The words under the disc change only when the commit at the comb does.
- The settings page shows the real widgets, drawn by the same code that draws them for the launcher.

## Sound

`Scores` turns a day into notes and *beats* (where the disc should be at each moment). Gaps between commits are compressed logarithmically and capped, so a day lasts seconds. `Tine` renders a pitch once by adding the first three modes of a clamped bar, at 1, 6.267 and 17.55 times the fundamental, and a faint octave for the box it stands on. Each has its own decay. `Comb` mixes the ringing notes and limits the sum softly, so sixty at once do not clip. `MusicBox` owns the `AudioTrack` and a thread that ends after a second of quiet, takes audio focus, and stops when headphones are unplugged or the page is left.

The disc follows `MusicBox.position()`, the frames the track has actually played, not a clock of its own, so sight and sound stay together. When sound is off or the phone is silent the same score drives the disc and the haptics alone.

For comparable frame timing, repeat `tools/frame-stats.py turn` and `tools/frame-stats.py scroll` with the same device, build variant, animation scale and data. The instrumented suite compares turning with scrolling in two ways: the time spent on the app's own thread, and whole frames against a scroll that draws on every refresh, as the disc's rings do. It rejects an empty sample. Compare whole frames only at one pace: an emulator that renders in software queues them as soon as anything draws on every refresh. Emulator measurements do not establish phone performance.

## Tests

- **Unit (JVM)**: IST day grouping, windows, streaks, week comparison; the sync engine against a fake GitHub that honours the exact search syntax, including offline gaps, truncation, uncertain windows and backfill on a 45-commits-a-day account; snapshot persistence and legacy decoding; contrast of every paper by day and by night; the pricked figures and the disc's geometry; the pitch, overtones, decay and headroom of the synthesised comb; scores; points, recaps, search and turning; and a guard that every widget layout inflates through RemoteViews.
- **Instrumented**: widget rendering at many sizes, papers and states; marking a point from a widget row; a bound-widget audit (bitmap limit, midnight redraw, offline refresh, per-orientation renders); the manual-sync policy on the widget paths; app flows driven by UiAutomator. Use a disposable emulator. An offline fake replaces GitHub, and fixtures change preferences, files and scheduled work.
- `tools/verify-counts.py <login>` recomputes figures from the GitHub API for comparison with the app.
