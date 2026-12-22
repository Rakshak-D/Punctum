# Punctum

[![Build](https://github.com/Rakshak-D/Punctum/actions/workflows/build.yml/badge.svg?branch=main)](https://github.com/Rakshak-D/Punctum/actions/workflows/build.yml)
[![License: MIT](https://img.shields.io/badge/licence-MIT-blue.svg)](LICENSE)

**What was the point of today?**

Punctum is an Android app and two home-screen widgets for people who commit code. It turns a day of public GitHub commits into a disc you can read like a clock, play like a music box, and find the point of. No sign-in and no token: it reads public data directly from GitHub.

A *punctum* is the small hole made by a point. It was also a medieval quarter of an hour, and the plainest single note of a chant. This app is all three.

[![Download Punctum 3.0.0 for Android (APK)](https://img.shields.io/badge/Download_for_Android-Punctum_3.0.0_APK-0C1638?style=for-the-badge&labelColor=33466F)](https://github.com/Rakshak-D/Punctum/releases/download/v3.0.0/Punctum-3.0.0.apk)

**[Download Punctum-3.0.0.apk](https://github.com/Rakshak-D/Punctum/releases/download/v3.0.0/Punctum-3.0.0.apk)** · 1.6 MB · Android 8.0 or newer · [checksum](https://github.com/Rakshak-D/Punctum/releases/download/v3.0.0/SHA256SUMS) · [what is new](https://github.com/Rakshak-D/Punctum/releases/tag/v3.0.0)

<p>
  <img src="docs/screenshots/day.png" width="24%" alt="A day as a disc with a hole for each commit">
  <img src="docs/screenshots/day-point.png" width="24%" alt="The same day with its point marked">
  <img src="docs/screenshots/roll.png" width="24%" alt="Months of commits on a long roll of coloured paper">
  <img src="docs/screenshots/points.png" width="24%" alt="The points that have been kept">
</p>
<p>
  <img src="docs/screenshots/widget-disc.png" width="22%" alt="Disc widget">
  <img src="docs/screenshots/widget-disc-wide.png" width="37%" alt="Wide disc widget asking for the point of the day">
  <img src="docs/screenshots/widget-tape.png" width="37%" alt="Tape widget with real holes">
</p>

The pictures use a made-up account on an Android 14 emulator. The widget close-ups come from instrumented render tests, drawn through the same RemoteViews path the launcher uses.

## Install

Punctum needs Android 8.0 (API 26) or newer. Download [`Punctum-3.0.0.apk`](https://github.com/Rakshak-D/Punctum/releases/download/v3.0.0/Punctum-3.0.0.apk) and [`SHA256SUMS`](https://github.com/Rakshak-D/Punctum/releases/download/v3.0.0/SHA256SUMS), check the file, and open it on the phone or install it with `adb`. Every version is on the [releases page](https://github.com/Rakshak-D/Punctum/releases).

```sh
sha256sum -c SHA256SUMS                     # the checksum file is attached to the release
apksigner verify --print-certs Punctum-*.apk # signer SHA-256 must be the one below
adb install -r Punctum-*.apk
```

Signer certificate SHA-256: `1f0a5985e00dc908df214f7a94e37d5fb3686fcb3a11416f0c29343304f8cad5`. Punctum 3.0.0 uses Android versionCode 20 and follows 1.0.1 (19). The name skips 2.x because early development builds used it. Install over the existing app to preserve its data.

Then long-press the home screen, choose **Widgets**, and drag out **Punctum Disc** or **Punctum Tape**. On first launch the app asks for a GitHub username. The earlier *Activity Tape* prototype used another key. Android cannot upgrade that prototype in place. Uninstalling it erases its local data.

## What you get

**Day.** Each commit is a hole at its own minute on a twenty-four hour disc. Drag the edge of the disc and it turns: whatever passes the comb is read out below, and you can keep turning into other days. Touch the number and the disc plays the day. The hour picks the scale, later in the watch is a higher note, and long gaps are folded. Then fill the ring beside one commit. That is the point of the day, and there is room for a sentence on why.

**Roll.** Up to 180 days, one line each, every month on its own paper. Touch a tooth of the comb to see only that part of the day, search the messages, or follow one repository. Touch a line to put that day on the disc. The last 30 days can be played in one go. If you keep a public [Deep-ML](https://www.deep-ml.com) `progress.json`, its solved problems can be read on the roll too.

**Points.** What you marked, by month, with your reasons. Points stay on the phone after the history behind them has gone. **Tell someone what you did** writes a plain summary of yesterday, the last 7 days or this month, with the points first, ready to paste into a stand-up or a review.

**Widgets.** *Punctum Disc* is today as a disc. Larger sizes add the question, or your answer, and a list of commits with rings that mark the point from the home screen. *Punctum Tape* is the last month as punched tape; its holes are real, so your wallpaper shows through. Both can be stepped to other days, resized from a thin strip to a full page, and placed more than once.

**Paper.** The colours change each month with the Indian year, from Mustard in January to Neel in December. Keep one all year, or use your wallpaper's colours on Android 12 and newer. Every paper has a day and a night.

**Sound.** Only when you turn or play something. A phone on silent stays silent, unless headphones are in, and the disc still ticks under your finger.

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

Punctum calls `api.github.com` and `raw.githubusercontent.com` without credentials, and nothing else. There is no Punctum account, backend, analytics or advertising. Android backup is off, so your points are only on your phone: Settings can save a copy. Private repositories are invisible by design.

GitHub allows ten unauthenticated searches a minute, so a sync spends at most eight, fetches 30 days first, and deepens history to 180 days in the background. In **manual** mode only an explicit refresh, an account or Deep-ML change, or a cache reload initiates a sync. That request can continue filling history in the background. Switching accounts clears hidden repositories, the Deep-ML repository and widget selections. Points are kept for each account.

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
