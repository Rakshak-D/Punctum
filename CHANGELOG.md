# Changelog

## 2.3.0

**Fixed**
- Choosing Light (or Dark) in the app now applies to the widget too. Before, the widget followed only the phone's own appearance, so Light in the app left a dark widget on a phone in dark mode. Only System leaves the choice to the launcher.

**Changed**
- Settings leads with the widget itself, drawn by the same renderer and tinted with what the home screen will show. Tap a column on it to read a day. Appearance is three paper cards, System / Light / Dark, instead of a paragraph and chips.
- Two more colours: Tide (teal) and Slate (one grey ink, no accent).
- A tall widget no longer leaves a blank list when the selected day has no commits. It continues with the latest earlier commits, each marked with its day (YDAY, TUE 15, 15 DEC) in place of the clock time.
- Less explanatory text in Settings.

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
