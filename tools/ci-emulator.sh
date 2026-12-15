#!/usr/bin/env bash
# Runs inside the booted emulator (see .github/workflows/build.yml).
# The exit status is Gradle's own: it is non-zero if any instrumented test fails, or if none could be run.
set -uo pipefail

mkdir -p evidence/shots
gradle --no-daemon --console=plain :app:connectedDebugAndroidTest \
  -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true 2>&1 | tee instrumented.log
status=${PIPESTATUS[0]}

# The tests write their screenshots and the scrub measurement into the app's external files dir.
adb pull /sdcard/Android/data/io.activitytape.widget/files/shots/. evidence/shots/ || true
adb logcat -d -s PunctumWidget:I AndroidRuntime:E > evidence/logcat.txt || true
grep -ho 'SCRUB_PERF.*' instrumented.log app/build/outputs/androidTest-results -r 2>/dev/null | head -1 > evidence/scrub_perf.txt || true

exit "$status"
