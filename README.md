# Punctum

[![Build](https://github.com/Rakshak-D/Punctum/actions/workflows/build.yml/badge.svg?branch=main)](https://github.com/Rakshak-D/Punctum/actions/workflows/build.yml)
[![License: MIT](https://img.shields.io/badge/licence-MIT-blue.svg)](LICENSE)

A home-screen widget and companion app that draw a GitHub account's public commits as **punched paper**: a tape with a column for every day, or a disc with a ring for every day.

On the tape each day is a column of eight rows, three hours each. A hole marks an interval with activity; more commits make a larger hole, up to four. On the Disc, time runs clockwise from midnight. Nearby minutes form a slot. The figure counts each indexed commit, even when several share a minute. The paper has real holes, so the wallpaper (or, in the app, a dusk of your palette's colours) shows through. It needs no sign-in and no token, and it fetches public data directly from GitHub.

<p>
  <img src="docs/screenshots/disc-small-dark.png" width="26%" alt="Compact Disc widget">
  <img src="docs/screenshots/disc-tall-dark.png" width="30%" alt="Disc widget, tall, dark">
  <img src="docs/screenshots/widget-wide-light.png" width="30%" alt="Tape widget, wide, light">
</p>

| Tape | Reader | Rhythm | Repos | Trail |
|---|---|---|---|---|
| <img src="docs/screenshots/app-tape.png" width="160"> | <img src="docs/screenshots/app-reader.png" width="160"> | <img src="docs/screenshots/app-rhythm.png" width="160"> | <img src="docs/screenshots/app-repos.png" width="160"> | <img src="docs/screenshots/app-trail.png" width="160"> |

| Tape in dark mode | Expanded repository | Widget picker | About |
|---|---|---|---|
| <img src="docs/screenshots/app-tape-dark.png" width="190"> | <img src="docs/screenshots/app-expanded.png" width="190"> | <img src="docs/screenshots/app-settings.png" width="190"> | <img src="docs/screenshots/app-about.png" width="190"> |

The pictures use a made-up account on an Android 14 emulator. The widget close-ups come from instrumented render tests, drawn through the same RemoteViews path the launcher uses.

## Install

Punctum needs Android 8.0 (API 26) or newer. Download `Punctum-1.0.1.apk` and `SHA256SUMS` from the [latest release](https://github.com/Rakshak-D/Punctum/releases/latest), check it, and install it.

```sh
sha256sum -c SHA256SUMS                     # the checksum file is attached to the release
apksigner verify --print-certs Punctum-*.apk # signer SHA-256 must be the one below
adb install -r Punctum-*.apk
```

Signer certificate SHA-256: `1f0a5985e00dc908df214f7a94e37d5fb3686fcb3a11416f0c29343304f8cad5`. Punctum 1.0.1 uses Android versionCode 19, following the first stable release 1.0.0 (18) and development builds through 17. Install over the existing app to preserve its data.

Then long-press the home screen, choose **Widgets**, and drag out **Punctum**. On first launch the app asks for a GitHub username. The earlier *Activity Tape* prototype used another key. Android cannot upgrade that prototype in place. Uninstalling it erases its local data.

## What you get

**Widget**: two designs, each its own entry in the launcher's picker. **Punctum** is the tape; **Punctum Disc** is the reel, with as many daily rings as fit and the newest visible day on the outside. Where space permits, use ‹ › to step through the last 30 days. Both have four layouts picked from the size the launcher gives them (strip, small, wide, tall). Tap a column to inspect that day, tap it again to return to today, or tap the number to open the same date in the app. Each widget keeps its own selection for about 20 minutes. With enough height the tall layout adds a scrollable list. When reading a past day, the ledger shows today’s count alongside that day’s repository and occupied track counts. The sync control shows the last sync, and says so when a sync failed or the widget has no account. Light, dark or the system's choice, applied to the widget as well as the app. A quiet day on a tall widget continues with the latest earlier commits, labelled separately. The paper has real transparent holes, so any wallpaper works.

**App**
- **Tape**: scrub a date, switch between 30, 60 and 90 columns, or move through up to 180 days with Older and Newer. Hour marks on the left use IST; round edge marks indicate weekends and notches mark Mondays. Tap the big number to read a day in eight three-hour intervals, or tap a hole to see just its commits.
- **Rhythm** shows when you commit on a 7 × 24 punch card. Tap a cell, a weekday count on the right or an hourly stack below. Drag across the punches to inspect them. Choose a column in the weekly comparison to open either date.
- **Repos**: repositories ranked over 7, 30 or 90 days, each with a fingerprint of when you work on it. Hide a repository across the app and widget, then restore it individually above the rankings.
- **Trail**: progress through a public [Deep-ML](https://www.deep-ml.com) repository's `progress.json`. Enter its repository name in Settings. Trail appears once a sync finds solved problems. Tap a punch or drag across its row to read it. Scroll vertically from anywhere on the chart.
- **Settings**: account, a visual picker for the two widget designs with a live preview (tap the size to cycle through the layouts), three appearance choices and seven palettes, sync interval (including *manual*), pin the widget. **About** explains how to read the tape, where the numbers come from and what stays on the phone.

## What the numbers mean

| Term | Meaning |
|---|---|
| Commit | Authored by the account, on the default branch of a **public** repository, as GitHub commit search indexes it. |
| Day | The commit's author date in **India Standard Time** (UTC+05:30), not your local time zone. |
| Streak | Consecutive IST days with a commit, ending today (or yesterday while today is still empty). |
| Zero | A verified day with no visible commits after repository filters. |
| Partial day | A number with + counts indexed commits on a day that could not be verified. |
| Unknown day | A dash means there is no verified count and no partial reading to show. |

The profile contribution graph also includes other kinds of work, such as issues and reviews. Search can lag. On failure Punctum keeps the last snapshot. A complete search replaces the cached rows in its date range, including commits removed by a rewrite.

## Privacy

Punctum calls `api.github.com` and `raw.githubusercontent.com` without credentials, and nothing else. There is no Punctum account, backend, analytics or advertising. Android backup is off. Private repositories are invisible by design.

GitHub allows ten unauthenticated searches a minute, so a sync spends at most eight, fetches 30 days first, and deepens history to 180 days in the background. In **manual** mode only an explicit refresh, an account or Trail change, or a cache reload initiates a sync. That request can continue filling history in the background. Switching accounts clears hidden repositories, Trail and widget selections.

## Build

JDK 17, Android SDK platform 37.2 and build-tools 36.0.0; Gradle 9.9.4, Android Gradle plugin 9.5.3, Kotlin 2.5.0.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:lintRelease :app:assembleRelease
```

Use gradlew.bat on Windows. By default an unsigned release APK appears in `app/build/outputs/apk/release/`. Instrumented tests need an emulator: `./gradlew :app:connectedDebugAndroidTest`. Signing, CI and how releases are made are in [docs/RELEASING.md](docs/RELEASING.md); how the code fits together is in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Tested

CI runs JVM tests, debug and release lint, and emulator tests at API 34 and 37. These checks do not cover every launcher or replace physical-device and TalkBack testing.

## Contributing, security, licence

[CONTRIBUTING.md](CONTRIBUTING.md) · [SECURITY.md](SECURITY.md) · [CHANGELOG.md](CHANGELOG.md) · [Third-party notices](THIRD_PARTY_NOTICES.md)

Punctum is released under the [MIT licence](LICENSE). The bundled fonts are under the SIL Open Font License 1.1.
