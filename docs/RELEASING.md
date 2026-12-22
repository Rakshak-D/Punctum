# Building and releasing

## Local build

JDK 17, Android SDK platform 37.2 and build-tools 36.0.0. `tools/env.ps1` points a PowerShell session at a project-local `.toolchain/` if you keep one (it is git-ignored).

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:lintRelease :app:assembleRelease
./gradlew :app:connectedDebugAndroidTest   # needs a running emulator
python tools/check-instrumented.py      # fails unless every @Test ran and passed
```

Use the checked-in Gradle 9.9.4 wrapper. Verify the wrapper JAR and distribution checksums against Gradle before changing either. On Windows use gradlew.bat. The optional local environment script only sources signing material with -WithSigning. Run instrumentation on a disposable emulator because tests replace the cache and change work scheduling.

Release builds are minified and resource-shrunk. Locally the release APK is signed only when a keystore is configured (`signing/punctum.jks` or `PUNCTUM_KEYSTORE`, with `PUNCTUM_KEYSTORE_PASSWORD`; `PUNCTUM_KEY_ALIAS` defaults to `punctum`). Otherwise it is unsigned.

## Signing

Updates must be signed with the key the app was first released with, or Android refuses them. The keystore never enters the repository (`signing/`, `*.jks`, `*.keystore` are ignored). Keep an offline copy of it and its password; GitHub secrets cannot be read back, so they are not a backup.

The expected signer certificate is SHA-256 `1f0a5985e00dc908df214f7a94e37d5fb3686fcb3a11416f0c29343304f8cad5`.

## Continuous integration

`.github/workflows/build.yml` runs on every branch push and pull request.

1. **build**: unit tests, debug and release lint, release APK, package-identity check. No secrets.
2. **emulator** (API 34 and API 37): boots an emulator and runs the instrumented suite through `tools/ci-emulator.sh`. The display is shrunk to 720 × 1600 at 280 dpi (the same layout, 2.25× fewer pixels) because the runner renders in software.
3. **sign**: only on `main`, only after the jobs above pass. It signs the unsigned APK with `apksigner`, refuses any certificate other than the expected one, verifies signature and alignment, and uploads `Punctum-signed-APK` with checksums. It checks out no code and runs no Gradle.

The signing secrets (`PUNCTUM_KEYSTORE_B64`, `PUNCTUM_KEYSTORE_PASSWORD`, `PUNCTUM_KEY_ALIAS`) are environment secrets in `release-signing`, released only to runs on `main`. Third-party actions are pinned to commit SHAs and the workflow token is read-only. `main` requires the three checks, applies to administrators, and rejects force-pushes and deletion.

## Making a release

1. Set the public name and increment the Android code in `app/build.gradle`. Match the APK identity check in `.github/workflows/build.yml` and update `CHANGELOG.md`. For 3.0.0 (20), test an in-place upgrade from 1.0.1 (19). The name skips 2.x because development builds up to 2.5.0 (17) used it. Only the code controls Android upgrade order.
2. Merge to `main` through the required checks.
3. Download `Punctum-signed-APK` from the `main` run.
4. Verify: `apksigner verify --print-certs`, `zipalign -c -P 16 4`, the certificate hash above, and `aapt dump badging` for id, version and minSdk. Install it over the previous release on an emulator and confirm the data survives.
5. Rename the signed APK, regenerate SHA256SUMS for that filename and publish against the verified main SHA. Keep the single local release copy in `release-output/`. Download both assets into an empty directory, compare bytes and repeat step 4’s identity checks.

`gh release create vX.Y.Z Punctum-X.Y.Z.apk SHA256SUMS --target <verified-main-sha> --notes-file …`.
