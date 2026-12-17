# Dot-source for local development. Signing is opt-in and never needed for tests.
param([switch]$WithSigning)
$root = Split-Path -Parent $PSScriptRoot
$env:JAVA_HOME = Join-Path $root '.toolchain\jdk\jdk-17.0.21.1+2'
$env:ANDROID_HOME = Join-Path $root '.toolchain\sdk'; $env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$env:Path = "$env:JAVA_HOME\bin;$env:ANDROID_HOME\cmdline-tools\latest\bin;$env:ANDROID_HOME\platform-tools;$env:ANDROID_HOME\emulator;$env:Path"
$env:ANDROID_AVD_HOME = Join-Path $root ".toolchain\avd"

if ($WithSigning) { . (Join-Path $root 'signing\secrets.ps1') }
