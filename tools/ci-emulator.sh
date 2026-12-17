#!/usr/bin/env bash
# Runs inside the booted emulator (see .github/workflows/build.yml).
# The exit status is Gradle's, which can be zero even when instrumentation crashed: the workflow checks the results too.
set -uo pipefail

mkdir -p evidence/shots

# The CI emulator renders in software. Keep the same layout in dp (720 px / 280 dpi = 1080 px / 420 dpi = 411 dp wide)
# but draw 2.25x fewer pixels, so frames take tens of milliseconds instead of seconds.
# A slow runner can make System UI itself stop responding, and its dialog then covers the app and swallows the gestures.
# Set before the size change: that configuration change is when Android reads it.
adb shell settings put global hide_error_dialogs 1
adb shell wm size 720x1600
adb shell wm density 280
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
# Automated-test images switch drawing off; the frame-time test needs real frames. No effect on other images.
adb shell setprop debug.hwui.drawing_enabled 1

./gradlew --no-daemon --console=plain :app:connectedDebugAndroidTest \
  -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true 2>&1 | tee instrumented.log
status=${PIPESTATUS[0]}

# The tests write their screenshots and the scrub measurement into the app's external files dir.
adb pull /sdcard/Android/data/io.activitytape.widget/files/shots/. evidence/shots/ || true
adb logcat -d -s PunctumWidget:I AndroidRuntime:E > evidence/logcat.txt || true
adb logcat -d -b crash > evidence/crash.txt || true
grep -ho 'SCRUB_PERF.*' instrumented.log app/build/outputs/androidTest-results -r 2>/dev/null | head -1 > evidence/scrub_perf.txt || true

adb shell wm size reset; adb shell wm density reset

# Stop the emulator here, ourselves. In one CI run the action's own teardown hung for 28 minutes after every test
# had finished and passed (qemu did not exit after `emu kill`). Everything needed has been pulled above.
adb emu kill || true
for _ in 1 2 3 4 5 6 7 8; do pgrep -f qemu-system >/dev/null || break; sleep 2; done
pkill -9 -f qemu-system || true

exit "$status"
