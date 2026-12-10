# Changelog

All notable changes to this project are documented here.
The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and the project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [1.0.0] – 2026-12-10

First public release.

### Added

- Procedural "code spider" rendering: body, eight glyph legs, walk cycle, rotating
  glyph ring, glowing eyes, web strands and feeding particles, all drawn on a `Canvas`.
- Random web crawling in an in-app `WebView`: curated seeds (Wikipedia random article,
  Hacker News, Lobsters, heise, Ars Technica, Project Gutenberg, NASA, Smithsonian,
  tagesschau, …) and random link following with 80 % same-domain preference.
- Scraping of title, text and up to 280 links per page, plus a local "prey" ledger
  (`beute.jsonl`) with share support.
- `robots.txt` support (RFC 9309: longest match, `Allow`/`Disallow`, wildcards,
  `$` anchors) with per-host caching.
- Politeness: one page at a time, configurable delays (ruhig/normal/flink),
  22 s watchdog against hanging loads, domain and depth limits.
- Skip logic for consent walls, paywalls, non-HTML responses (RSS/XML/JSON) and pages
  without readable text.
- Spider interaction: drag a spider with a finger, toggle the spider layer on/off,
  spiders multiply while crawling (up to six).
- Privacy: tracker blocklist with live counter, HTTPS-only crawling, DNT and
  Global Privacy Control headers, no third-party cookies, no disk cache, minimal
  permissions, browser data wiped when the app leaves the foreground, privacy dialog
  with "wipe now" action.
- Build: Gradle project (Gradle 8.11.1, AGP 8.7.3) and a dependency-free PowerShell
  build script; GitHub Actions CI that builds the APK and runs the tests.
- Tests: 60-check JVM self-test for the pure-Java logic (`CrawlUtil`, `RobotsRules`,
  `PayloadParser`, `TrackerBlocklist`).

[1.0.0]: https://github.com/vergil1266/CodeSpinne/releases/tag/v1.0.0
