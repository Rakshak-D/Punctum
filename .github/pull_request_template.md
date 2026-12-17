## What and why

## How it was checked
- [ ] `./gradlew :app:testDebugUnitTest :app:lintDebug :app:lintRelease :app:assembleRelease`
- [ ] `./gradlew :app:connectedDebugAndroidTest` (if the widget or app UI changed)
- [ ] A test covers the fix or the new behaviour
