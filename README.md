# CodeSpinne 🕷️

**A living web crawler made of code glyphs.** Spiders drawn from characters like
`/ \ | < > { } ; = + # *` crawl across an in-app browser, visit random pages,
scrape them and follow links — while a neon web stretches over the screen.

[![Android CI](https://github.com/vergil1266/CodeSpinne/actions/workflows/android.yml/badge.svg?branch=main)](https://github.com/vergil1266/CodeSpinne/actions/workflows/android.yml)
[![Latest release](https://img.shields.io/github/v/release/vergil1266/CodeSpinne)](https://github.com/vergil1266/CodeSpinne/releases/latest)
[![License: MIT](https://img.shields.io/badge/license-MIT-46f59b.svg)](LICENSE)
[![minSdk 26](https://img.shields.io/badge/Android-8.0%2B-3ddc84.svg)](https://developer.android.com/about/versions/oreo)

> 📥 **Download:** grab `CodeSpinne-v1.0.0.apk` from the [latest release](https://github.com/vergil1266/CodeSpinne/releases/latest)
> and install it (Android 8+, tested on Android 14/15).

![Demo: spiders crawling over the page, dragging one, and toggling them off](docs/demo.gif)

## What it is

A tiny Android toy with a real crawler inside:

- The page area is a `WebView`. A custom `Canvas` view draws **procedural spiders out of
  code characters** on top of it — body, eight legs, a rotating ring of glyphs, glowing eyes.
- The crawler picks a random seed site (Wikipedia random article, Hacker News, heise,
  Ars Technica, Project Gutenberg, …), scrapes title, text and up to 280 links, then
  follows a random link. 80 % of the time it stays on the current domain.
- When it eats a page, data glyphs (`0 1 { } < >`) fly into the spider and it pulses.
  Every four pages it spins a juvenile spider (up to six spiders at once).
- You can **grab a spider with your finger and move it**. Everywhere else, touches go
  through to the page, so scrolling still works.

## What it is not

Honest version: **it's a gimmick, not a tool.** It is not a browser, not a bulk scraper,
not an anonymity tool. It visits a handful of pages per minute, skips paywalls and cookie
walls, respects `robots.txt`, and the "data" it collects is a list of page titles in a
local file. If you want a real crawler, use one. If you want a spider made of code
crawling the web on your phone, this is the app.

- No accounts, no analytics, no ads, no telemetry.
- No Play Store release — the APK is self-signed for sideloading.
- Not a replacement for Brave/Firefox: the in-app browser is Android's `WebView`
  (Chromium engine, the same base Brave uses), not the Brave app itself.

## Features

| | |
|---|---|
| **Crawl** | random seeds, link following, domain/depth limits, 3 speed levels |
| **Scrape** | title, text, links, word count — stored locally as "prey" |
| **Spider graphics** | procedural Canvas rendering, 8 glyph legs, walk cycle, web strands, feeding animation |
| **Interaction** | drag spiders, tap to wake, toggle spider layer on/off |
| **Robots** | `robots.txt` parser with `Allow`/`Disallow`, wildcards, longest-match |
| **Privacy** | tracker blocklist, HTTPS-only, no third-party cookies, data wiped on exit |
| **Fun** | spiders multiply while the crawler works |

## Screenshots

| Overview | Dragging a spider |
|---|---|
| ![Overview](docs/screenshots/01-overview.png) | ![Drag](docs/screenshots/02-drag.png) |
| **Privacy dialog** | **Spiders hidden** |
| ![Privacy](docs/screenshots/03-privacy.png) | ![Spiders off](docs/screenshots/04-spiders-off.png) |

## Install

1. Download [`CodeSpinne-v1.0.0.apk`](https://github.com/vergil1266/CodeSpinne/releases/latest).
2. Copy it to the phone, tap it, allow "install unknown apps" for the file manager.
3. Install and open. The spider starts crawling after a second.

Or build it yourself, see [Build](#build).

## How the crawl works

```
seed → load → wait 0.9 s → scrape (title, text, links)
     → filter links (login walls, PDFs, social networks, trackers, visited)
     → pick next: 80 % same domain, 20 % somewhere else
     → polite delay (1.5–9 s) → robots.txt check → next load
```

- Pages without readable text, consent walls and paywalls are skipped quickly.
- Only one page is loaded at a time; a 22 s watchdog aborts hanging loads.
- `robots.txt` is fetched per host and cached; blocked paths are logged instead of visited.
- Every page is capped at 280 links and 3,500 characters of text.

## Privacy

CodeSpinne was built privacy-first, because a toy that browses the web should not
become a tracking device:

- **Tracker blocking** for ads, analytics, session recording and fingerprinting
  (`TrackerBlocklist`), with a live counter in the app.
- **HTTPS only** — plaintext `http://` targets are never opened; `usesCleartextTraffic`
  is disabled in the manifest as well.
- **Do Not Track + Global Privacy Control** headers on every page load.
- **No third-party cookies**, no form data saving, geolocation disabled, no disk cache.
- **Wiped on exit:** cookies, WebStorage, history, form data, cache and SSL preferences
  are deleted when the app leaves the foreground.
- **Only `INTERNET` permission**, no backup, no accounts, no analytics.

Details and limits: [docs/PRIVACY.md](docs/PRIVACY.md).

## Tech

- Java only, no Kotlin, no AndroidX, no runtime dependencies — a ~50 KB APK.
- `minSdk 26`, `targetSdk 35`, portrait.
- Gradle 8.11.1 + Android Gradle Plugin 8.7.3, wrapper with pinned SHA-256.
- JVM self-test (60 checks) for the pure-Java logic — no emulator needed.
- GitHub Actions builds the debug APK and runs the tests on every push.

### Project layout

```
app/src/main/java/de/codespinne/app/
├── MainActivity.java      UI, WebView, privacy controls, prey list
├── SpiderView.java        Canvas rendering, walk cycle, drag & drop, spawning
├── Crawler.java           crawl state machine, robots.txt, DNT/GPC headers
├── CrawlUtil.java         URL filtering, domain logic, link picking (tested)
├── RobotsRules.java       robots.txt parser (RFC 9309, tested)
├── PayloadParser.java     parses the JavaScript scrape result (tested)
└── TrackerBlocklist.java  tracker detection (tested)
tests/de/codespinne/app/SelfTest.java
docs/                      screenshots, German README, architecture, privacy
```

Deeper dive: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Build

```bash
./gradlew assembleDebug     # app/build/outputs/apk/debug/app-debug.apk
./gradlew selfTest          # pure-Java logic tests
```

Windows without Gradle installed (JDK 17 + Android SDK required):

```powershell
powershell -ExecutionPolicy Bypass -File build-apk.ps1
```

This path compiles resources with `aapt2`, Java with `javac`, builds the dex with `d8`,
aligns with `zipalign` and signs with a local debug key. Output: `dist/CodeSpinne-1.0.apk`.

## Contributing

Ideas, bug reports and pull requests are welcome — see [CONTRIBUTING.md](CONTRIBUTING.md).
The golden rule: keep it a toy, keep it private, keep it dependency-free.

## License

[MIT](LICENSE) © CodeSpinne contributors

---

🇩🇪 [Deutsche Version](docs/README.de.md)
