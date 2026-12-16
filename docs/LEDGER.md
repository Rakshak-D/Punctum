# Development ledger

What changed, what was checked, and what was learned. Newest first. Dates are India Standard Time.

## 2.0.1 (versionCode 11), 16 December 2026

### Rename

- GitHub repository `Rakshak-D/activity-tape-build-20261215-210131` renamed to `Rakshak-D/Punctum`. Still private; history and both branches kept; GitHub redirects the old URL.
- The package id stays `io.activitytape.widget`, and so do the Kotlin packages and component names, so installs upgrade and pinned widgets survive.
- The spoken tape label changed from "Activity tape" to "Commit tape"; stale ignore rules from the earlier "Orbit" edition were removed.

### Signing

- Same key as 2.0.0, certificate SHA-256 `1f0a5985e00dc908df214f7a94e37d5fb3686fcb3a11416f0c29343304f8cad5`.
- CI secrets are environment secrets in `release-signing`, released to `main` only. The sign job runs no project code.
- `main` requires the build and both emulator checks, for administrators too, and rejects force pushes and deletion.
- A backup of the keystore and its password was made outside the repository, readable only by the Windows account and SYSTEM. It is on the same disk as the original, so an offline copy is still needed.

### Toolchain

| | Before | After |
|---|---|---|
| Android Gradle plugin | 8.9.2 | 9.5.3 |
| Gradle | 8.11.1 | 9.9.4 |
| Kotlin | 2.1.21 | 2.5.0 |
| Compile / target SDK | 35 / 35 | 37.2 / 37 |
| Compose BOM | 2025.05.01 | 2026.12.00 |

Kotlin 2.5.0 with AGP 9.5 is newer than the combinations in Kotlin's published compatibility table; it is accepted on the strength of the tests below, not of that table.

Still deprecated and suppressed on purpose: the value-based `BasicTextField` in settings (moving to `TextFieldState` changes input handling) and `notifyAppWidgetViewDataChanged` (still how a list widget refreshes below API 31).

### Lessons

- **A green check is not proof.** When instrumentation crashed on the Android 17 emulator, Gradle reported `BUILD SUCCESSFUL` and wrote one failed pseudo-test. The workflow only rejected an empty result set, so the job passed. `tools/check-instrumented.py` now requires every `@Test` in the sources to have run and passed. The run that would have signed on that false result was cancelled before it produced any artifact.
- **The Android 17.0 emulator image is broken for this.** `surfaceflinger` and `system_server` abort with `!rcEnc->featureInfo()->hasReadColorBufferDma` whenever a graphics buffer is read back (emulator 37.3.10; 37.0 and 37.2 `google_apis` images; host GPU and SwiftShader; no emulator feature flag helped). The `google_atd` image for API 37.0 does not have the problem. It ships with drawing disabled (`debug.hwui.drawing_enabled=0`), which leaves the frame-time test with no frames until the test script turns it on.
- A "System UI isn't responding" dialog on a slow runner covered the app and left the frame-time test with no scroll frames. CI now hides system error dialogs.
- The first signing run on `main` failed closed: the runner's newer `apksigner` words the certificate lines differently, so the text match found nothing although the certificate was right. The check now compares every certificate digest and requires exactly one signer. Run the sign steps locally before changing them.
- Launcher testing found a crash that shipped in 2.0.0: making the widget tall on a 1080x2400 phone needed 18.9 MB of bitmaps against Android's 15.6 MB limit for one widget, so `updateAppWidget` threw, the app died and the widget froze with the commit list drawn over the tape. The sheet layer is now an alpha mask like the other two (half the memory, same pixels), a render the system still rejects is redrawn at lower resolution, and a test binds a real widget to hold the limit. Off-screen render tests cannot catch this: only a bound widget is limited.
- Private-repository runners are small: compiling beside a booted emulator starves it, so CI builds the APKs before booting.
