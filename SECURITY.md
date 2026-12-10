# Security Policy

## Supported versions

CodeSpinne is a hobby project. Only the latest release (`1.0.x`) receives fixes.

| Version | Supported |
|---|---|
| 1.0.x | ✅ |
| < 1.0 | ❌ |

## Reporting a vulnerability

Please **do not open a public issue** for security problems. Use GitHub's
[private vulnerability reporting](https://github.com/vergil1266/CodeSpinne/security/advisories/new)
instead. You will get a response as soon as possible; this is a spare-time project, so
please allow a few days.

Useful reports include a clear description, the app version, the Android version and
reproduction steps. If the issue involves a specific website, a minimal URL pattern is
enough — no need to scrape anything special.

## Scope

CodeSpinne's attack surface is deliberately small: one activity, a `WebView`, a
background crawler thread, and a local JSONL file. Things worth looking at:

- URL handling: could a malicious page redirect the crawler to `javascript:`,
  `file:`, `content:` or `intent:` URLs? (Should be filtered in `CrawlUtil` and
  `MainActivity.shouldOverrideUrlLoading`.)
- Scrape parsing: could a crafted page break the JSON parsing or inject something?
  (`PayloadParser` only reads strings, nothing is evaluated.)
- Tracker blocking bypasses that are trivial to fix.
- Data leakage: anything that would send browsing data to a third party.

## Known limitations (not vulnerabilities)

- The in-app browser is the system `WebView`. Its security level depends on the
  installed WebView version; keep it updated via the Play Store.
- Tracker blocking is best-effort. First-party fingerprinting inside a page cannot be
  prevented by an app; use a VPN/Tor plus a hardened browser if you need anonymity.
- The APK is self-signed for sideloading. It is not distributed through the Play Store.
- `robots.txt` is respected, but websites can still decide to block or rate-limit the
  crawler; the app then moves on.

## What the app does *not* do

- No telemetry, analytics, crash reporting or update checks.
- No accounts, no cloud sync, no advertising IDs.
- No access to contacts, location, camera, microphone, storage or phone state.
- No data is sent anywhere except to the websites being visited and their
  `robots.txt`.
