# Contributing to CodeSpinne

Thanks for stopping by! CodeSpinne is a small, playful project — a crawler disguised
as a spider toy. Contributions of any size are welcome: bug reports, ideas, better
glyph art, documentation, or code.

## Ground rules

The project has three invariants. Please keep them intact:

1. **It stays a toy.** CodeSpinne is not a bulk scraper, not a browser replacement and
   not an anonymity tool. Features that would turn it into one (mass crawling, login
   automation, paywall bypassing) are out of scope.
2. **Privacy stays first.** No analytics, no ads, no crash reporting, no extra
   permissions, no third-party cookies, HTTPS only, data wiped on exit.
3. **No runtime dependencies.** The app uses the Android framework only. A new library
   needs a very good reason and a discussion in an issue first.

Also: respect `robots.txt` and the sites you visit. The crawler already does.

## Development setup

Requirements: JDK 17 and an Android SDK with `platforms;android-35`,
`build-tools;35.0.0`.

```bash
./gradlew assembleDebug     # build the APK
./gradlew selfTest          # run the pure-Java tests (60 checks)
```

Windows without Gradle installed:

```powershell
powershell -ExecutionPolicy Bypass -File build-apk.ps1
```

The app is written in Java 11 (no Kotlin). Code comments are in German, documentation
in English. That is intentional: the app is German, the project is international.

## Where to start

| Area | Files |
|---|---|
| Spider rendering, movement, drag | `SpiderView.java` |
| Crawl loop, robots.txt, rate limiting | `Crawler.java`, `RobotsRules.java` |
| URL filtering and link picking | `CrawlUtil.java` |
| Scrape result parsing | `PayloadParser.java` |
| Tracker blocking | `TrackerBlocklist.java` |
| UI, privacy controls, prey list | `MainActivity.java` |
| Tests | `tests/de/codespinne/app/SelfTest.java` |

The pure-Java helpers (`CrawlUtil`, `RobotsRules`, `PayloadParser`,
`TrackerBlocklist`) have no Android imports and are tested on the desktop JVM. If you
change their behavior, add a check to `SelfTest.java`.

## Pull requests

- Keep changes focused; one topic per PR.
- Run `./gradlew selfTest` and make sure it is green.
- For UI or graphics changes, attach a screenshot (or short screen recording).
- Describe *what* changed and *why*, and mention whether privacy behavior changed.
- The CI workflow builds the debug APK and runs the tests on every push.

## Reporting bugs

Use the GitHub issue templates. Useful details: phone model, Android version, what you
expected, what happened, and if possible a `logcat` excerpt filtered for `CodeSpinne`.

Security issues: please do not open a public issue — see [SECURITY.md](SECURITY.md).

## Code of conduct

By participating you agree to the [Code of Conduct](CODE_OF_CONDUCT.md). Be kind;
this is a hobby project maintained in spare time.
