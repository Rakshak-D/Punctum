# Security

Punctum reads public GitHub data without credentials and stores a cache on the device. It has no accounts, servers or tokens.

## Reporting a vulnerability

Please report it privately through GitHub: **Security → Report a vulnerability** on this repository. Do not open a public issue for it. Include the version, what you did, and what happened. You will get a reply as soon as the maintainer can; this is a one-person project, so allow a few days.

## What is in scope

- The commit link opener, which must accept only `https://github.com/…` links.
- Anything that would make the app send data to a host other than `api.github.com` and `raw.githubusercontent.com`.
- Exported components, backup and storage behaviour.
- Release integrity: APKs are signed with one certificate (SHA-256 in the README) and published with checksums. An APK with another signer is not a Punctum release.

## Supported versions

Only the latest release is supported.
