# Punctum

[![Build](https://github.com/Rakshak-D/Punctum/actions/workflows/build.yml/badge.svg?branch=main)](https://github.com/Rakshak-D/Punctum/actions/workflows/build.yml)
[![License: MIT](https://img.shields.io/badge/licence-MIT-blue.svg)](LICENSE)

A home-screen widget and companion app that draw a GitHub account's public commits as **punched paper tape**.

Each day is a column of eight tracks, three hours each. Each commit is a hole punched through the paper, so your wallpaper shows through the widget. It needs no sign-in and no token, and it sends nothing anywhere except GitHub's public API.

<p>
  <img src="docs/screenshots/launcher.png" width="30%" alt="The widget on a Pixel Launcher home screen">
  <img src="docs/screenshots/widget-tall-dark.png" width="30%" alt="Tall widget, dark">
  <img src="docs/screenshots/widget-wide-light.png" width="30%" alt="Wide widget, light">
</p>

| Tape | Rhythm | Repos | Trail |
|---|---|---|---|
| <img src="docs/screenshots/app-tape.png" width="190"> | <img src="docs/screenshots/app-rhythm.png" width="190"> | <img src="docs/screenshots/app-repos.png" width="190"> | <img src="docs/screenshots/app-trail.png" width="190"> |

The pictures use a made-up account. The launcher and app screenshots come from an Android 14 emulator, the other widget images from the instrumented render tests.

## Install

Punctum needs Android 8.0 (API 26) or newer. Download `Punctum-<version>.apk` from the [latest release](https://github.com/Rakshak-D/Punctum/releases/latest), check it, and install it.

```sh
sha256sum -c SHA256SUMS                     # the checksum file is attached to the release
apksigner verify --print-certs Punctum-*.apk # signer SHA-256 must be the one below
adb install -r Punctum-*.apk
```

Signer certificate SHA-256: `1f0a5985e00dc908df214f7a94e37d5fb3686fcb3a11416f0c29343304f8cad5`. Every 2.x release is signed with it, so each one installs over the last and keeps your data.

Then long-press the home screen, choose **Widgets**, and drag out **Punctum**. On first launch the app asks for a GitHub username. Versions 1.x (called *Activity Tape*) were signed with a throw-away key, so uninstall them once first.

## What you get

**Widget**: four layouts picked from the size the launcher gives it (strip, small, wide, tall). Tap a column to inspect that day. The tall layout adds a scrollable list of the day's commits. The sync control shows the last sync, and says so when a sync failed or the widget has no account. Light, dark or the system's choice, applied to the widget as well as the app. A quiet day on a tall widget continues with the latest earlier commits. The paper has real transparent holes, so any wallpaper works.

**App**
- **Tape**: the full tape with a scrubbable day selector. Tap the big number to read a day in eight three-hour intervals, and tap an interval to see just its commits.
- **Rhythm**: when you commit, as a 7 × 24 punch card plus time-of-day and weekday histograms.
- **Repos**: repositories ranked over 7, 30 or 90 days, each with a fingerprint of when you work on it. Any repository can be hidden from every figure.
- **Trail**: progress through a public [Deep-ML](https://www.deep-ml.com) repository's `progress.json`. It appears only when you set such a repository in Settings and the file exists.
- **Settings**: account, a live widget preview with light / dark cards and seven colours, sync interval (including *manual*), pin the widget.

## What the numbers mean

| Term | Meaning |
|---|---|
| Commit | Authored by the account, on the default branch of a **public** repository, as GitHub commit search indexes it. |
| Day | The commit's author date in **India Standard Time** (UTC+05:30), not your local time zone. |
| Streak | Consecutive IST days with a commit, ending today (or yesterday while today is still empty). |
| Unknown day | A day outside the history Punctum has verified. It shows a dash, never zero. |

This is not the green contribution graph on your profile; that needs a token and includes private work, issues and reviews. If a day has more commits than GitHub search will return, the count is shown as a lower bound.

## Privacy

Punctum calls `api.github.com` and `raw.githubusercontent.com` without credentials, and nothing else. There is no account, server, analytics or advertising. Android backup is off. Private repositories are invisible by design.

GitHub allows ten unauthenticated searches a minute, so a sync spends at most eight, fetches 30 days first, and deepens history to 180 days in the background. With the interval set to **manual**, nothing syncs until you ask.

## Build

JDK 17, Android SDK platform 37.2 and build-tools 36.0.0; Gradle 9.9.4, Android Gradle plugin 9.5.3, Kotlin 2.5.0.

```sh
gradle :app:testDebugUnitTest :app:lintRelease :app:assembleRelease
```

An unsigned release APK appears in `app/build/outputs/apk/release/`. Instrumented tests need an emulator: `gradle :app:connectedDebugAndroidTest`. Signing, CI and how releases are made are in [docs/RELEASING.md](docs/RELEASING.md); how the code fits together is in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Tested

Unit tests (JVM) and instrumented tests (UiAutomator and widget rendering) run on every push on Android 14 and Android 17 (API 37) emulators. They have **not** been run on a physical phone, on Android 8–11, with other launchers than Pixel Launcher, or with TalkBack in a full session. Performance figures in the architecture notes come from an emulator, not a device.

## Contributing, security, licence

[CONTRIBUTING.md](CONTRIBUTING.md) · [SECURITY.md](SECURITY.md) · [CHANGELOG.md](CHANGELOG.md) · [Third-party notices](THIRD_PARTY_NOTICES.md)

Punctum is released under the [MIT licence](LICENSE). The bundled fonts are under the SIL Open Font License 1.1.
