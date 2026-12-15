# Activity Tape

A native, dependency-free Android home-screen widget for public GitHub activity. Default account: `Rakshak-D` (editable). No Claude, AI API, tokens, backend, or personal branding on the widget. Java + native `RemoteViews`, minimum Android 8 (API 26), target Android 14, compile API 35.

## Status of this delivery

This archive contains the Android source and build automation, **not an APK**. Android SDK, Gradle, and emulator are not available in the authoring environment, and network downloads there are blocked. The standalone Java statistics tests and XML/source checks were run; the real Android compilation, signing, lint, launcher behavior, live GitHub requests, and physical phone test remain unverified. The GitHub Actions workflow is included to perform the first real build.

## Easiest build on Windows (no Android Studio)

Prerequisites: Git, GitHub CLI (`gh`), a GitHub account with Actions enabled, and permission to push workflow files. The script creates a NEW PRIVATE repository, runs one GitHub Actions build, and downloads the signed debug APK. No existing repository is modified. GitHub Actions uses your account's included minutes or configured billing; check your allowance before running it. Do not run the script if you do not want a repository created.

1. Extract the ZIP to a folder. Open PowerShell in the extracted `activity-tape` folder.
2. Run `gh auth status`. If not logged in, run `gh auth login`. If the push is rejected for missing workflow scope, run `gh auth refresh -h github.com -s workflow` and follow the GitHub authorization prompt.
3. Run:

   ```powershell
   powershell -NoProfile -ExecutionPolicy Bypass -File .\Build-APK.ps1
   ```

4. Type `YES` to approve the creation of a new private build repository. The script watches the workflow and downloads `APK\Activity-Tape.apk`. If the script stops after creating the repo, open its Actions page, choose **Build Android widget**, run it if needed, and download the `Activity-Tape-APK` artifact from a successful run. Extract the artifact ZIP to obtain the APK.

The APK is debug-signed by Android's build tools. This is appropriate for personal testing, not a Play Store release. A future CI run may generate a different debug signing key; uninstall the old version before installing a new build if Android reports a signing mismatch. Uninstalling clears widget settings and cache.

### Local alternative

Install Android Studio with JDK 17, Android SDK platform 35 and build-tools 35.0.0. Open this folder as an existing Gradle project, choose JDK 17, and select **Build > Generate App Bundles or APKs > Generate APKs** (menu wording varies). Alternatively, with Gradle 8.11.1 on PATH and `ANDROID_HOME` configured, run `gradle :app:assembleDebug :app:lintDebug`. The APK will be at `app/build/outputs/apk/debug/app-debug.apk`.

## Phone installation

1. Transfer the APK to the Android phone, open it, and grant permission to install unknown apps to the file manager if prompted. Only install the APK you built yourself. Disable that permission after installing if desired.
2. Open Activity Tape. The username is already set; change it if desired and tap **Save & sync**. Internet access is required.
3. Tap **Add widget**, or long-press the home screen > Widgets > Activity Tape. Resize it to roughly 4 by 4 cells for best readability. Launcher widget support and exact sizing vary.
4. Tap left/right controls to inspect earlier dates, SYNC to request a fresh fetch, or the diagonal arrow to open the full activity detail screen. Tap the latest commit to open GitHub directly.

## Features

- Cream, charcoal, copper, and muted blue activity instrument, no green/terminal styling.
- Large date-specific commit counter, 30-day waveform, trailing seven- and thirty-day totals.
- Previous/next-day selection; full timeline date selection in the app; recent commits and direct links.
- Open public pull request count, recent merged PR count, active repositories, latest release and Actions run for the most active public repository where available.
- IST day bucketing for commits, UTC GitHub search window for merged PR counts.
- Cached results, explicit partial/stale/error state, hourly background sync and manual refresh, subject to OS scheduling and connectivity.
- Refresh indicator uses a standard Android indeterminate progress indicator when supported by the launcher. Continuous idle animation and animated flip counters are intentionally not promised: native home-screen widgets run in a restricted launcher host. No repeated timers or foreground service to drain battery.

## Data semantics and limitations

GitHub's public commit search indexes commits on default branches; it is not the exact GitHub contribution graph and does not guarantee all activity or private repositories. Commit counts group indexed repository + commit SHA pairs by author date in IST. Search is limited to 1,000 returned items; counts marked `~` may be incomplete. Seven and thirty days are trailing calendar periods ending on the snapshot date, not the selected date. PRs refer to public indexed issues/PR search; counts may be delayed. Release and CI status are for the most active repository, not every repository. Optional API failures are shown as unavailable. A network failure preserves the last good snapshot. Public API rate limits apply; no GitHub credentials are stored or requested.

Deep-ML is not implemented because an authorized public API has not been verified. Private GitHub data would require an explicitly authorized, securely stored credential flow, which is outside this token-free first version.

## Sources / build references

- https://developer.android.com/develop/ui/views/appwidgets/advanced
- https://developer.android.com/build/releases/agp-8-9-0-release-notes
- https://docs.github.com/en/rest/search/search#search-commits
- https://docs.github.com/en/rest/search/search#search-issues-and-pull-requests

## Version 1.1 — Signal edition

The widget now uses a dark ink, ivory, lavender and peach visual system with an LED-style 30-day signal, separate 7- and 30-day statistics, 48 dp navigation controls, and a second recent commit when the widget is tall enough. The companion app puts the data first, with optional account setup, a tap-selectable timeline, date-transition fades respecting Android animation settings, repository ranking bars, and distinct loading/empty/error states. The signal shows relative levels (one sixth of the peak per segment), not an exact linear plot; the selected count and peak are exact for the retrieved data. GitHub fetch, cache, scheduling and date math are unchanged. No continuous home-screen animation, no new network dependency, no private-repository authorization. CI produces a debug-signed APK; an old debug install may require uninstalling first if the signing keys differ.

## Version 1.2 — Daybook

One paper-and-ink canvas, a cobalt monthly stamp and a relative activity trace. The widget uses a native vertically scrollable 30-day daybook (Android 12+ direct RemoteCollectionItems; legacy collection service on Android 8–11). Each day shows the newest indexed commit and the count; tapping it opens that date in the app. Tap the sync timestamp for manual refresh. Home-screen horizontal gestures belong to the launcher. The app supports swiping the large count, scrubbing the trace, tapping the date to open a picker, and a menu for account and widget installation. Date changes animate only when Android animations are enabled. The original GitHub fetch and refresh scheduler are unchanged. The graph is square-root scaled, not a linear quantitative chart; exact counts are displayed separately. Debug signing may require reinstalling when upgrading.

## Version 1.3 — Orbit

The redesign uses data-driven radial artwork (30 daily marks; mark length increases with the square root of each day's indexed commit count relative to the window peak), an unclipped touch-scrubbable activity curve in the app, variable Bricolage Grotesque display typography and Manrope reading typography, and organic date medallions instead of divider lines. Android 12+ uses the system dynamic palette (wallpaper-derived or user-selected) with dark/light resource variants; older Android versions use a designed fallback palette. No wallpaper image access or runtime font download. The widget keeps the latest day's row and skips other zero-commit dates for compact browsing; all 30 dates remain accessible in the app. Public GitHub data, caching and sync cadence are unchanged. The wallpaper-derived palette is refreshed when the widget updates or the companion app opens; launcher behaviour varies.

For a local build run `python tools/prepare-fonts.py` first. The script uses pinned Google Fonts revision 99c71a05dd6b9e1224bd42d3ecef52ad91f72f65, verifies Git blob SHA-1 hashes, and includes the original OFL license notices in the APK. CI runs this automatically. Bricolage Grotesque: Mathieu Triay; Manrope: Mikhail Sharanda. See Google Fonts repositories for sources and licenses.

## Version 1.4 — Runtime reliability

Preserves the Orbit appearance and wallpaper-derived colours. The widget uses launcher-safe platform typography rather than variable-font resources; the companion app retains Bricolage Grotesque and Manrope. Monthly values explicitly show commits in the last 30 days. The app keeps a single indexed snapshot and retained graph/orbit views. Dragging updates the selected date and count immediately, with no bitmap allocation or GitHub request; the selected-day list changes on release and repository rankings remain untouched. The old stock popup has been replaced by a themed settings sheet. App startup refreshes existing widget instances. The Android 14 instrumentation smoke suite exercises parcelled RemoteViews inflation from a host context, light/dark widget states and collection rows, actual drag events, fixture-derived counts, stable graph and repository views, and settings. The standard build still runs logic checks and Android lint. CI publishes the compiled candidate before the emulator test; a successful complete run is required before declaring it runtime-tested. Vendor launchers still require actual device verification.
