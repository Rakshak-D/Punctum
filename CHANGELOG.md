# Changelog

## 2.4.0

- Page through 180 days of tape, read the hour scale, return to today or open a date from the weekly comparison. Quiet days link to the last active day.
- The tall widget keeps today’s count beside a historical reading. Earlier rows are labeled, and resizing keeps the selected date on paper. Preview all four sizes and restore individual hidden repositories.
- Preserve partial days without converting them to exact counts. Validate new GitHub accounts and reject unrelated authors, out-of-range rows and inconsistent search pages.
- Keep queued refreshes tied to the account and cache generation. Share indexing across widgets and the app, draw widgets away from the main thread and fall back to a reload control if a launcher rejects the artwork.
- Pin the Gradle wrapper and check both lint variants in CI. The application ID and signing identity stay the same.

## 2.3.0

**Fixed**
- Choosing Light (or Dark) in the app now applies to the widget too. Before, the widget followed only the phone's own appearance, so Light in the app left a dark widget on a phone in dark mode. Only System leaves the choice to the launcher.

**Changed**
- **Selection is a column being read.** The rounded rectangle around the selected day is gone. Two small pawls, one above and one below, close on the column, every hole in it fills with the accent, and the feed hole engages. A day with no commits still shows a column of accent dots between the pawls, so it is as visible as a busy one. The same mark is used on the tape, the hour grid, the time-of-day and weekday charts, the week comparison, the interval chips and the home-screen widget; a pawl under the tab names marks the page you are on and slides with the pager.
- Settings leads with the widget itself, drawn by the same renderer and tinted with what the home screen will show. Tap a column on it to read a day. Appearance is three paper cards, System / Light / Dark. Two more colours: Tide (teal) and Slate (one grey ink). Less explanatory text.
- The week comparison names its days (the same weekday sits above both rows), reads out any column on touch, and says which two dates it is comparing.
- Rhythm no longer repeats itself. The sentence about your busiest hours and the percentage change are shown once, as charts. What remains under *Readings* are figures: streak, weekday and weekend averages, peak day (touch it to open that day on the tape) and the week's main repository. The time-of-day and weekday charts read out a column on touch and name their peak.
- Repository fingerprints carry their hours (00, 06, 12, 18).
- A tall widget no longer leaves a blank list when the selected day has no commits. It continues with the latest earlier commits, each marked with its day (YDAY, TUE 15, 15 DEC) in place of the clock time.
- A widget whose numbers were last synced on an earlier day says so in the sync control (YDAY 13:37).
- The widget's ledger figures use the same Fraunces weight as the app's.

**Reliability**
- A widget that fails to redraw no longer stops the others, or the sync that asked for the redraw.
- If a sync is killed mid-way, the widget used to stay on its spinner, showing old numbers, until something else woke it. It now redraws when that sync is assumed dead.

## 2.2.1

No change to what the app does. The release is rebuilt from a cleaned repository history, and the instrumented test that starts the app no longer fails when a loaded emulator drops its first launch.

## 2.2.0

**Fixed**
- Days outside the history Punctum has actually verified now show as unknown, never as zero. A long offline gap no longer turns into quiet days.
- Search windows use exact IST bounds, so a day's commits are neither over- nor under-fetched at the UTC edge.
- History backfill now progresses on busy accounts, and a day too busy to read stops being retried.
- With the sync interval set to **manual**, nothing syncs on its own: not on app start, not when the widget is added or refreshed, not at midnight, and not as a backfill chain.
- Scrubbing the tape no longer rebuilds its drawing caches when the selected day settles.

**Changed**
- There is no built-in account. A first run asks whose commits to read. Existing installs keep their account.
- Trail appears only when a Deep-ML repository is set in Settings and its progress file exists. Existing installs that used one keep it.
- Shorter copy on the tape footer, the Rhythm page and the widget settings.

## 2.1.0

The Paper Register redesign: read a day in eight three-hour intervals, a calmer type scale and punched-hole controls. Not published as a release.

## 2.0.1, 2.0.0

First builds signed with the persistent release key. 2.0.1 fixed a crash on very tall widgets caused by bitmap memory.

## 1.x (Activity Tape)

Earlier versions, signed with a throw-away key. Uninstall once before installing 2.x.
