# Dot-source to get the project-local JDK / Android SDK / Gradle on PATH:  . .\tools\env.ps1
$root = Split-Path -Parent $PSScriptRoot
$env:JAVA_HOME = Join-Path $root '.toolchain\jdk\jdk-17.0.21.1+2'
$env:ANDROID_HOME = Join-Path $root '.toolchain\sdk'; $env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$env:Path = "$env:JAVA_HOME\bin;$env:ANDROID_HOME\cmdline-tools\latest\bin;$env:ANDROID_HOME\platform-tools;$env:ANDROID_HOME\emulator;$root\.toolchain\gradle\gradle-8.11.1\bin;$env:Path"
$env:ANDROID_AVD_HOME = Join-Path $root ".toolchain\avd"

if (Test-Path (Join-Path $root 'signing\secrets.ps1')) { . (Join-Path $root 'signing\secrets.ps1') }
