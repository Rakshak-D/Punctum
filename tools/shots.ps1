# Build, install, run the widget render tests on the connected emulator and pull the PNGs into ./shots
param([string]$Test = 'WidgetRenderTest', [switch]$SkipBuild)
$root = Split-Path -Parent $PSScriptRoot; Set-Location $root; . "$PSScriptRoot\env.ps1"
if (-not $SkipBuild) { .\gradlew.bat -q :app:assembleDebug :app:assembleDebugAndroidTest 2>&1 | Select-Object -Last 30; if ($LASTEXITCODE -ne 0) { throw 'build failed' } }
adb install -r -t app\build\outputs\apk\debug\app-debug.apk | Select-Object -Last 1
adb install -r -t app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk | Select-Object -Last 1
adb shell "rm -rf /sdcard/Android/data/io.activitytape.widget/files/shots"
adb shell am instrument -w -e class "io.activitytape.widget.$Test" io.activitytape.widget.test/androidx.test.runner.AndroidJUnitRunner 2>&1 | Select-Object -Last 30
New-Item -ItemType Directory -Force shots | Out-Null; Remove-Item shots\widget_*.png -ErrorAction SilentlyContinue
$env:MSYS_NO_PATHCONV = 1; adb pull /sdcard/Android/data/io.activitytape.widget/files/shots/. shots/ | Select-Object -Last 1
