# Punctum

[![Build and verify Punctum](https://github.com/Rakshak-D/Punctum/actions/workflows/build.yml/badge.svg?branch=main)](https://github.com/Rakshak-D/Punctum/actions/workflows/build.yml)

A home-screen widget and companion app for your public GitHub commit activity, drawn as **paper tape**.

Every day is a column of eight tracks (three hours each, India Standard Time). Every commit is a hole punched through the paper, so the wallpaper shows through the widget and the aurora shows through the app. Hole size grows with the number of commits. A commit made in the last three hours glows. A sprocket hole runs down the middle of the tape, between the fourth and fifth track (noon IST).

The package id is unchanged: `io.activitytape.widget`.

| Widget on a real launcher | Dark | Resized to a short strip |
|---|---|---|
| ![](docs/screenshots/launcher-light.png) | ![](docs/screenshots/launcher-dark.png) | ![](docs/screenshots/launcher-resized.png) |

| Tape | Rhythm | Repos | Trail | Settings |
|---|---|---|---|---|
| ![](docs/screenshots/app-tape.png) | ![](docs/screenshots/app-rhythm.png) | ![](docs/screenshots/app-repos.png) | ![](docs/screenshots/app-trail.png) | ![](docs/screenshots/app-settings.png) |

The launcher and app captures above come from the signed release build on an Android 14 emulator with the real GitHub account `Rakshak-D`. The widget gallery images (`docs/screenshots/widget-*.png`) are rendered by the instrumented tests from a fixed fixture, not from live data.

## 2.1 review branch

See [the audit and limits](docs/REGISTER.md). The qualification below belongs to 2.0.1. Tap the large number in Tape to read a day in eight three-hour intervals (IST). Tap one interval to isolate its commits, then tap again to release. A dash means coverage is missing. A count with a plus on an incomplete day is the number indexed so far.

## What it does

**Widget (the primary product)**

- Four layouts chosen from the size the launcher actually gives it: strip, small, wide, tall. On Android 12+ it supplies a size map so the launcher picks the layout itself; on older versions it supplies one render per screen orientation and redraws when resized. The smallest sizes drop the month ticks and labels before they shrink the commit count.
- Tap a day column to select that day. The big numeral, the date, the range line and the commit list all follow. Tap the same column again, or wait 20 minutes, to return to today. Selection is per widget.
- Tall layout: a scrollable list of that day's commits. Tapping a row opens that commit on github.com (only `https://github.com` links are accepted). On Android 12+ the list holds the 30 newest commits of the day and says how many more there are; the big number opens the app on all of them.
- The sync control shows the last sync time, *SYNCING* while it runs, and *RETRY* if the last attempt failed or you asked for one with no network. A widget with no data says so rather than showing zeros. It redraws after midnight IST, so *today* moves on without waiting for a sync.
- Light and dark follow the system. The paper is drawn with real transparent holes, so it follows any wallpaper. Four fixed accents plus wallpaper (`wallpaper`, `ember`, `moss`, `orchid`, `signal`) in settings; `wallpaper` takes its colours from the system on Android 12+.
- Font scaling is honoured up to 1.3x; larger values are clamped so the numerals never clip.

| Tall | Wide | Small | Strip | Compact wide |
|---|---|---|---|---|
| ![](docs/screenshots/widget-tall-light.png) | ![](docs/screenshots/widget-wide-dark.png) | ![](docs/screenshots/widget-small-light.png) | ![](docs/screenshots/widget-strip-dark.png) | ![](docs/screenshots/widget-compact-wide.png) |

| Selected day | Syncing | Error | No data yet |
|---|---|---|---|
| ![](docs/screenshots/widget-selected-day.png) | ![](docs/screenshots/widget-syncing.png) | ![](docs/screenshots/widget-error.png) | ![](docs/screenshots/widget-no-data.png) |

**App**

- **Tape**: the full tape with a scrubbable day selector, the day's commits, and a ledger (7 days with week-over-week change, 30 days with active days, current streak, pull requests in 30 days).
- **Rhythm**: a 7 x 24 punch card of when you commit (touch it to read a cell), three-hour time-of-day and weekday histograms, week-against-week rows, and a few plain-language observations computed on the device.
- **Repos**: repositories ranked by commits over 7, 30 or 90 days, each with an eight-track fingerprint of when you work on it. Repositories can be hidden from the statistics.
- **Trail**: progress through the public `deep-ml` learning repository, read from its `progress.json`.
- **Settings**: account, light / dark / system, palette, haptics, pin the widget from inside the app, sync interval, learning repository, clear cache, and an explanation of what the numbers mean.
- Empty, first-run, loading, offline and error states are all designed screens, not blank panes.
- Reduced-motion and the system font scale are respected. The tape and its day selector expose custom accessibility actions, so TalkBack can step through days without a drag gesture.

## What the numbers mean

This matters, because GitHub shows several different "activity" numbers.

| Term | Meaning here |
|---|---|
| **Commit** | A commit authored by the account on the **default branch of a public repository**, as indexed by GitHub commit search. |
| **Day** | The commit's **author date converted to India Standard Time** (UTC+05:30), not the viewer's time zone and not UTC. |
| **7 days / 30 days** | Rolling windows ending today. The week comparison is the last 7 days against the 7 before them. |
| **Streak** | Consecutive IST days with at least one commit, ending today, or yesterday if today is still empty (it is shown as alive until midnight). A streak that reaches the oldest indexed day is shown with a plus (for example `16d+`) because older history may exist. |
| **Contributions** | The green graph on your GitHub profile. **Not implemented.** It includes issues, reviews, private work and commits on non-default branches, and GitHub only exposes it through GraphQL, which needs a token. The app never shows its numbers and never calls them commits. |

Nothing is invented. Every figure is derived from commits fetched from GitHub; there are no hard-coded sample statistics in the shipped app. Test fixtures exist only in the test source sets and in the widget gallery images.

## Data, privacy and battery

- **Read-only, unauthenticated.** The app calls the public GitHub REST API and `raw.githubusercontent.com`. There is no token, no sign-in and no secret in the app. Private repositories are therefore invisible by design.
- **No server of mine, no paid API, no analytics.** The only network hosts are `api.github.com` and `raw.githubusercontent.com`.
- **Request budget.** Commit search allows 10 unauthenticated requests per minute, so a sync spends at most 8. The first sync fetches 30 days; older days are back-filled in 14-day chunks, up to 180 days, in the background. History is kept for 400 days.
- **Background work** is a single WorkManager periodic job (2 hours by default, configurable) plus one-shot jobs for *sync now* and the back-fill. It requires a network connection, backs off on failure, and a fresh start only re-fetches when the data is older than 20 minutes.
- **Storage** is an atomically replaced `snapshot.json`, a previous valid copy for recovery, and a small preferences file. Backup and device-transfer are switched off (`allowBackup=false`, empty data-extraction rules), so nothing leaves the device through Android backup.
- Opening a commit link goes through a validating activity that accepts only `https://github.com/...`.

## Honest limits

- **RemoteViews cannot do everything.** The widget cannot swipe, scrub continuously or run arbitrary animations; Android only allows taps, a scrolling list and view flipping there. The widget's interaction is therefore tap-to-select, and the *scrubbing* lives in the app. The "glow" on a fresh commit is part of the drawn image, not an animation.
- **The tape is a bitmap.** To get real transparent holes and a custom variable font inside RemoteViews, the paper and numerals are drawn to bitmaps. The widget re-renders on size change, selection change, sync and the change of day. Screen-reader users get a text description of the selected day on the widget.
- **Widget-picker preview** is a rendered image built from sample data (picker previews cannot show live data). It is the only place sample numbers appear.
- **GitHub search is not instant.** A commit can take some minutes to appear in search results, and each query returns at most 1000 results. Very heavy days (more than about 1000 commits in the window) will under-count; the app does not hide that, but it cannot fix it without a token.
- **Public, default-branch commits only.** Commits on other branches, in private repositories, or authored with an email not linked to the account are not counted.
- **Contribution graph, issues, reviews and stars** are out of scope (see above).
- **Performance numbers below are from an emulator**, not a physical phone.

## Tests that were actually run

For 2.0.1, on the signed APK built from commit `bc674f3` (run 49838319908). Everything here ran on emulators. **Nothing has been tested on a physical phone.**

| Check | Result |
|---|---|
| Unit tests: IST day grouping, streaks, week comparison, windows, sync engine and merge, search paging and rate limits, persistence, and a guard against views RemoteViews cannot inflate | **25 run, 0 failed** |
| Lint (`:app:lintDebug`) | **No issues** |
| Instrumented tests, GitHub Actions, Android 14 (API 34) emulator | **21 of 21**, 0 skipped, no crash lines |
| Instrumented tests, GitHub Actions, API 37.0 automated-test-device emulator | **21 of 21**, 0 skipped, no crash lines |
| Signed APK | One signer, the 2.0.0 certificate (under [Install](#install)); `io.activitytape.widget` 2.0.1 (11); SHA-256 `f2fad93b6bcb57e2e6345879dde86448e0494ed9c65dc42f7acf170d4a9e5d25` |
| Upgrade from the 2.0.0 APK to that signed APK (API 34 emulator, Pixel Launcher) | Cached data and settings byte-identical, widget kept its id and place, no crash |
| The 2.0.0 tall-widget crash | Reproduced on 2.0.0 (18,855,648 bytes of bitmaps against a 15,552,000 limit); the same size renders after the upgrade |
| Widget on the launcher, same emulator | Short, wide, 2 x 2 and full height; five rounds of resizing (no errors, app memory 75-86 MB with no upward trend); day selection; opening the app on the selected day; refresh with no network; dark mode; holes showing the wallpaper; launcher restart; device reboot; the day changing at midnight IST |
| Data accuracy (last run on 2.0.0, 2026-12-15; the sync code has not changed) | `tools/verify-counts.py` recomputed today, 7 and 30 day, previous week, active days and streak from the GitHub API and matched the app on every figure |

The 21 instrumented tests in 2.0.1:

- **Widget rendering (9):** the gallery at full and cramped sizes in light and dark; every palette; inflation with real controls and the correct state; day selection and its expiry; no-data, error and syncing states; a zero-commit day and very large counts; all launcher size shapes; the portrait/landscape pairing that once stretched the widget.
- **Widget audit (6):** the bitmap limit on a really bound widget; a 1,000-commit day; the midnight redraw; refresh with no network; one render per orientation before Android 12; and a sweep of 13 widths by 20 heights, two font scales and five states checking that the count is legible and nothing overlaps.
- **App (6, driven with UiAutomator):** seeded numbers and nothing invented; scrubbing; every tab; the theme setting; hiding a repository; frame times.

Every instrumented test runs in a sandbox: an offline fake replaces GitHub, and the account, theme, palette and cached data are saved first and restored afterwards.

**Not tested:** a physical phone; Android 8-11 (the pre-12 code paths are only exercised by calling them on newer emulators); launchers other than Pixel Launcher; TalkBack.

### Scrub responsiveness

Dragging across the tape was the reported sluggishness. The cause was the hero numeral and date recomposing on every pointer move. They are now drawn in the draw phase from the live index, so a drag changes no composition state.

| Measurement (emulator, host GPU, 1080 x 2400) | Scrub | Scroll the same screen |
|---|---|---|
| Before the fix, frame p50 | about 65 ms | about 23-28 ms |
| After the fix, frame p50 (adb gfxinfo) | about 25 ms | about 18 ms |
| After the fix, in the instrumented test (FrameMetrics total duration), local host-GPU emulator | 17.7 ms | 25.3 ms |
| Same test on GitHub Actions (software rendering, 720 x 1600), 2.0.1, API 34 | 167 ms | 186 ms |

These emulator durations include the wait for vsync, so they are not frame rates and every row is above 16.7 ms. The claim I can support is relative: **scrubbing now costs about the same as scrolling a list**, and the test asserts that (scrub p50 <= 2 x scroll p50 + 8 ms), failing when no frames were captured instead of passing vacuously. **I have not measured on a physical phone.**

## Install

Punctum needs Android 8.0 (API 26) or newer. It is not on a store and there is no public release: you install the APK that CI signs.

### 1. Download the signed APK

1. Open the latest green run on `main`: <https://github.com/Rakshak-D/Punctum/actions/workflows/build.yml?query=branch%3Amain>.
2. Under **Artifacts**, download **Punctum-signed-APK** (kept for 90 days) and unzip it. It holds `Punctum.apk`, `SHA256SUMS`, the package identity and the certificate report.

With the GitHub CLI: `gh run download <run-id> -R Rakshak-D/Punctum -n Punctum-signed-APK`.

### 2. Check it

- `Get-FileHash Punctum.apk -Algorithm SHA256` must match `SHA256SUMS`.
- `apksigner verify --print-certs Punctum.apk` must show certificate SHA-256 `1f0a5985e00dc908df214f7a94e37d5fb3686fcb3a11416f0c29343304f8cad5`.

### 3. Install or upgrade

- **From a computer:** with USB debugging on, `adb install -r Punctum.apk`.
- **On the phone:** copy the APK across, open it, and allow your file manager to install unknown apps when asked.
- **Upgrading from 2.0.0** installs over the top. Do not uninstall first: that would delete your settings and cached history.
- **Coming from 1.x (Activity Tape):** uninstall it once, see below.

### 4. Add the widget

Long-press an empty part of the home screen, choose **Widgets**, find **Punctum** and drag it out. Long-press the placed widget to resize it. You can also pin it from the app's settings.

## Build, sign, install

Requirements: JDK 17, Gradle 9.9.4, Android SDK platform 37.2 and build-tools 36.0.0. The build uses Android Gradle plugin 9.5.3 and Kotlin 2.5.0, compiles against API 37.2, targets API 37 and runs on Android 8.0 (API 26) and newer.

```powershell
. .\tools\env.ps1     # project-local JDK, Gradle and SDK, if you have .toolchain/
gradle :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
```

- Release builds are minified and resource-shrunk (R8). A local build signs when `signing/punctum.jks` (or `PUNCTUM_KEYSTORE`) exists and `PUNCTUM_KEYSTORE_PASSWORD` is set; `PUNCTUM_KEY_ALIAS` (default `punctum`) and `PUNCTUM_KEY_PASSWORD` are optional. Otherwise the release APK is **unsigned**.
- `signing/` is git-ignored. **Keep an offline copy of `signing/punctum.jks` and its password.** Updates must be signed with the same key or Android refuses to install them, and a lost key cannot be recovered. GitHub secrets cannot be read back, so they are not a backup.
- **One-time reinstall from 1.x.** Versions 1.0 and 1.3 (then called *Activity Tape*) were signed with a throw-away debug key that differed on every CI run. Android will not let another key replace them (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`), so uninstall that app once. 2.0.0 and later upgrade in place and keep their data.
- Local helpers: `tools/env.ps1` (point a shell at the local toolchain), `tools/shots.ps1` (run render tests and pull screenshots), `tools/verify-counts.py` (independent data check), `tools/test-summary.py` (summarise JUnit results).

### Continuous integration and signing

`.github/workflows/build.yml` runs on every push and pull request:

1. **build**: unit tests, lint, release APK and package-identity check. Uploads **Punctum-unsigned-APK** and the reports. No secrets are available to it.
2. **emulator** (twice: API 34 on a Google APIs image, API 37 on an automated-test-device image): frees disk space, boots the emulator, runs `connectedDebugAndroidTest` through `tools/ci-emulator.sh`. `tools/check-instrumented.py` then fails the job unless every `@Test` in the sources ran and passed.
3. **sign**: only on `main`, and only after all the jobs above pass. It downloads the unsigned APK, signs it with `apksigner`, refuses any certificate other than the 2.0.0 one, and uploads **Punctum-signed-APK**. It checks out no code and runs no Gradle.

Who can use the key:

- `PUNCTUM_KEYSTORE_B64`, `PUNCTUM_KEYSTORE_PASSWORD` and `PUNCTUM_KEY_ALIAS` are encrypted **environment** secrets in `release-signing`. There are no repository-level secrets.
- That environment only releases them to workflow runs on `main`. A pull request or another branch cannot read them even if it edits the workflow.
- `main` rejects force pushes, deletion, and any commit whose build and emulator checks have not passed, administrators included. Push a branch first, then fast-forward `main`.
- Third-party actions are pinned to commit SHAs, and the workflow token is read-only.

Anyone with write access to `main` could still change the workflow to misuse the key; today that is only the owner.

What the first CI runs taught, and what changed (the tests were fixed, not disabled):

- The old smoke gate looked for a string that `am instrument` never prints, so it could not pass. It was replaced by Gradle's own exit status.
- The old disk check set a variable on one line and read it on the next; the emulator action runs every line in its own shell, so it failed even with 28 GB free.
- On a software-rendered emulator a frame takes 1-2 seconds at 1080 x 2400, which made fixed 4-second UI waits expire and detached the frame listener too early. CI now runs the emulator at 720 x 1600 / 280 dpi (the same 411 dp layout, 2.25x fewer pixels), UI waits are bounded by 20 s but return as soon as the condition holds, and the frame measurement waits for late frames.
- One UI test clicked a row while the pager was still sliding in. It now waits until the row's bounds stop changing.
- Once, after all tests had passed, the action's emulator teardown hung until the job timeout. The script now stops the emulator itself, and the test step is capped at 25 minutes.

## Design decisions

- **Why paper tape.** Commit activity is a record of *when*, and a punched tape is the oldest honest way to record events over time. Holes are real transparency, not grey dots, so on a home screen the wallpaper becomes part of your data. Barthes' *punctum* is the detail that pricks you in a photograph; here it is the one hole that is lit because you just committed.
- **Considered and rejected:** a contribution-grid clone (indistinguishable from GitHub and from every other widget); radial / ring charts (poor at 4 x 2); a card-based dashboard (the brief asked for the opposite).
- **Type.** Fraunces (variable, optical size and softness axes) for numerals and headlines; JetBrains Mono, upper-case and tracked, for labels and tape captions; Instrument Sans for body text. The numerals are drawn into the widget bitmap so a launcher never substitutes a font.
- **Controls.** The app has no stock Material buttons or switches; every control is built from the same punched-hole vocabulary, which also keeps touch targets at 48 dp or more.
- **One tape, two surfaces.** The widget and the app draw the same tape from the same code, so a day looks identical in both.
- **Performance contract.** Anything that follows a finger (the selected index, the hero numeral, the date) is read in the draw phase only; nothing recomposes during a scrub, and the paper bitmaps are cached per size.

## Fonts and licences

Bundled fonts are under the SIL Open Font License 1.1, with the licence texts in `app/src/main/assets/licenses/` and linked from Settings:

- Fraunces (`Fraunces-OFL.txt`)
- Instrument Sans (`InstrumentSans-OFL.txt`)
- JetBrains Mono (`JetBrainsMono-OFL.txt`)

The app icon and widget artwork are original and drawn in code or vector XML. "Punctum" is a working name picked to be descriptive rather than distinctive; I did not run a trademark search, so check before publishing it in a store.

## Layout

```
app/src/main/kotlin/io/activitytape/widget/
  domain/    IST day model, streaks, comparisons, insights (pure Kotlin, unit-tested)
  data/      GitHub client, sync engine, store, Deep-ML progress
  work/      WorkManager scheduling
  widget/    RemoteViews provider, tape bitmap renderer, commit list service
  ui/        Compose app: pages, tape scrubber, controls
app/src/main/res/       layouts, fonts, widget metadata, themes
app/src/test/           unit tests
app/src/androidTest/    widget render + UiAutomator tests (offline fixtures)
tools/                  local toolchain, screenshots, verification scripts
```

