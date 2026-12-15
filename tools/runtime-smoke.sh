#!/usr/bin/env bash
set -euo pipefail
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w io.activitytape.widget.test/io.activitytape.widget.SmokeRunner | tee runtime-smoke.log
grep -F 'status=PASS' runtime-smoke.log
grep -F 'INSTRUMENTATION_CODE: -1' runtime-smoke.log
