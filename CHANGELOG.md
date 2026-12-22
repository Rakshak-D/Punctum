# Changelog

## 3.0.0 · The point of the day

Punctum has been rethought from the beginning. It used to count commits. Now it helps you look at a day, listen to it, and say what mattered.

**New**
- **The day is a disc.** One hole for each commit at its own minute, on eight arms of three hours. Drag it round to read commit by commit, and on into other days.
- **It plays.** Touch the number and the day sounds like a music box. Each part of the day has the scale of a raga for those hours. All sound is made on the phone, only when asked for, and never on a silent phone without headphones.
- **The point of the day.** Mark one commit, and say why if you like. Work past midnight and yesterday's question is still offered. Points are kept on the phone after the 180-day history has moved on, and they survive clearing the cache.
- **The roll.** All 180 days on one long strip in place of four pages of charts. Search messages, follow a repository, or pick a part of the day.
- **Tell someone what you did.** A plain summary of yesterday, 7 days or this month to copy or share.
- **Twelve papers**, one for each month, by day and by night.

**Widgets**
- Punctum Disc now shows one day as the app does. Larger sizes ask for the point of the day, and rows have a ring to mark it without opening the app.
- Punctum Tape keeps its real holes and its touchable columns, with the new figures and papers.
- Widgets already on the home screen stay where they are.

**Changed**
- The app opens on today. Rhythm, Repos and Trail are now part of the roll.
- The seven palettes are replaced by the papers. If you had chosen wallpaper colours, they stay.
- New letters, Atkinson Hyperlegible, and new figures pricked hole by hole.

**The same as before**
- No sign-in, no analytics, the same two hosts, the same permissions, the same signing key. Counts, unknown days and the sync rules have not changed.

## 1.0.1 · Chart interaction

- Keep scrolling when a chart gesture turns vertical. Leave margins free for paging and restore the selection after an interrupted scrub.
- Read hours 00 through 23 across Rhythm. Select weekday counts on the right and hourly totals below for their share of activity.
- Continue accessibility navigation from the selected total. Keep readings when scrolling away and back, and reset them when changing accounts.
- Align weekly comparison targets with their punches and reuse measured day labels while scrubbing Tape.

## 1.0.0 · First stable release

- Keep the atmospheric field across the full screen during a swipe. Respect reduced motion and light status bars.
- Scroll from a chart, tap to choose, or drag across it to inspect. Compare two rolling weeks in IST.
- Read Trail by topic in a scrolling sheet with a fixed-height key. Long histories render in rows.
- Mark weekends on the paper edge. Group close Disc punches into slots and fit the rings to the available space.
- Upgrade 2.x installations in place with versionCode 18 and the same certificate.

The entries below describe development iterations in their original order. Their version names predate the stable numbering scheme.

## 2.5.0 · The dusk returns

**Look**
- The colour is back. A dusk of soft lights from your palette sits behind the paper, the holes are real again, and the masthead is printed on it with contrast checked for every palette. 2.4.0's flat black field made holes read as black dots.
- **The tape no longer looks like a track.** The dotted centre line and the per-column feed holes are gone. Weekends are darker stock, a notch marks each Monday with its date underneath, an unread day is a dashed strip rather than a run of empty dots, and touching a hole reads just that interval. The same marks are on the widget.
- **Less text, more picture.** Explanations and footnotes are gone from every screen; the day's repositories, a drawn progress row and short status words replace them. Empty, offline, rate-limited and first-sync states are drawn with a feeding tape. Methods, privacy, limits and licences moved to **About** (Settings → About), which explains the tape with drawn examples.
- Rhythm is one punch card with weekday totals and hour stacks around it, and a reader that glides to your busiest hour. Repos are tapes of their own, one daily strip per repository on a shared scale. Trail is a punched card: a row per topic, a hole per problem, sized by difficulty.
- Settings is shorter. The widget has its own section with a visual design picker and a live preview over the same dusk.

**Widget**
- **New: Punctum Disc.** A second widget in the launcher's picker (2×2 and up) that rolls the tape into a reel: a ring for each day, a hole for each commit at its minute. Step through days with ‹ ›, return with the label, tap the number to open the app on that day. It shares the sync, the per-widget day and the real transparent holes. The classic tape widget is unchanged in function and gains the new tape marks and a solid tick for today while another day is read.
- Installed widgets keep working and keep their selections and sizes.

**Under the hood**
- New tests for the dusk's contrast in every palette, the 24-hour dial, repository strips, and the Disc's geometry, controls and launcher registration across sizes, font scales and states. The app-flow tests follow the new screens.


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
