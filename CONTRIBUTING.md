# Contributing

Bug reports and focused pull requests are welcome. Punctum is a small, opinionated app, so please open an issue before starting anything large.

## Before you send a change

```sh
gradle :app:testDebugUnitTest :app:lintRelease
gradle :app:connectedDebugAndroidTest   # emulator; widget and app flows
```

- A bug fix comes with a test that fails without it.
- Do not weaken or delete a test to make it pass. If a test is wrong, say why in the pull request.
- Do not add a dependency, network host, permission or analytics without discussing it first. The app reads public GitHub data with no credentials, and that is a feature.
- Keep copy short and plain. No decoration that carries no information.
- Do not raise `minSdk` (26) casually.

## Where things are

[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) explains the data model, the sync rules and the widget. The one rule worth knowing before touching sync: a day outside the verified interval is **unknown**, never zero.

## Pull requests

CI must pass: unit tests, lint, and the instrumented suite on API 34 and 37. Keep the change small and say what you ran. Commit messages describe what changed and why.
