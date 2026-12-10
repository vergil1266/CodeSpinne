# Architecture

CodeSpinne is a single-activity Android app with three layers: a crawler state machine,
a `WebView` that shows the pages, and a `Canvas` view that draws the spiders on top.
Everything runs on the UI thread except the `robots.txt` fetches, which happen on one
background thread.

```
┌────────────────────────────── MainActivity ──────────────────────────────┐
│  WebView (page)                                                          │
│      ▲ loadUrl(url)                    ▲ evaluateJavascript(SCRAPE_JS)  │
│      │                                 │                                 │
│  Crawler (UI-thread state machine) ────┘                                 │
│      │ robots.txt?  ──► [single-thread executor] ──► RobotsRules cache   │
│      │                                                                   │
│  SpiderView (Canvas overlay)  ◄── onScrape / onFeed ── Crawler           │
│      │ touch: hit-test spiders, drag them; everything else falls through │
└──────────────────────────────────────────────────────────────────────────┘
```

## Components

### `MainActivity`

- Builds the layout: `WebView` at the bottom, `SpiderView` overlay, HUD and control
  panel.
- Configures the WebView for privacy: no third-party cookies, no disk cache,
  HTTPS-only, mixed content blocked, tracker interception via
  `shouldInterceptRequest`, DNT/GPC headers are added in `Crawler.loadNow`.
- Manages the private data lifecycle: `wipeBrowserData()` runs in `onPause`, i.e. as
  soon as the app leaves the foreground.
- Stores the prey ledger as JSON Lines in `filesDir/beute.jsonl` (rotated at 2 MB).

### `Crawler`

A small state machine driven by the WebView callbacks.

```
start() ─► nextStep() ─► pick next URL
                          ├─ no candidates / depth ≥ 8 → random seed
                          └─ robots.txt check (background thread)
                                ├─ allowed  → loadNow() ─► onPageFinished()
                                │                            └─ 0.9 s → scrape
                                └─ denied   → mark visited, try another link
onPageFinished → evaluateJavascript → PayloadParser → filter → nextStep after delay
```

Important properties:

- **At most one page in flight.** `loading` plus a `navToken` guard against late
  callbacks from aborted loads.
- **Watchdog:** a 22 s timeout stops a hanging page and schedules the next one.
- **Politeness:** randomized delay per tempo (1.5–9 s), one request at a time.
- **Visited set:** `LinkedHashSet` capped at 2500 entries, FIFO eviction.
- **Domain limits:** max 10 pages per registrable domain, max depth 8.
- **Skip rules:** consent walls, paywalls, non-HTML content types and pages with fewer
  than 15 words are skipped without entering the ledger.

### `SpiderView`

Fully procedural rendering — there are no image assets.

- Each spider is a struct of position, heading, speed, gait phase, pulse and scale.
- **Legs:** eight legs, angles `{0.58, 1.10, 1.72, 2.20}` rad relative to the heading,
  two segments per leg (hip → knee → foot) with a gait-phase-driven swing and lift.
  Each segment is drawn as a chain of monospace glyphs rotated along the segment, so
  the legs literally are code. A translucent dark stroke below each chain keeps them
  readable on bright pages.
- **Body:** rotated ellipse abdomen plus cephalothorax circle, `< />` glyph inside, a
  slowly rotating ring of glyphs around the abdomen, magenta eyes and two fangs.
- **Web:** three quadratic Bézier strands with gravity sag and a slow sway, alpha
  scaled by the spider's pulse.
- **Feeding:** `feed()` spawns glyph particles that travel to a spider and increase its
  pulse.
- **Motion:** wander AI with a random target, smooth turning, wall bounce, occasional
  rest; `setResting` is used while the crawler is paused.
- **Touch:** `onTouchEvent` returns `false` unless the touch starts within
  `64 dp × scale` of a spider, which lets the WebView receive scroll gestures. A
  grabbed spider is moved with the finger and resumes crawling after release.

### Pure-Java helpers (unit tested on the JVM)

| Class | Responsibility |
|---|---|
| `CrawlUtil` | URL normalization, HTTPS-only policy, blocklists, link cleaning, random walk decisions, consent-wall heuristic |
| `RobotsRules` | RFC 9309 parser: groups, `Allow`/`Disallow`, `*` and `$`, longest match, testable without Android |
| `PayloadParser` | Decodes the double-JSON-encoded `evaluateJavascript` result into a page object |
| `TrackerBlocklist` | Host suffix list plus heuristics (`pixel.*`, `analytics.*`, `/pagead/` …) without allocating URIs |

`tests/de/codespinne/app/SelfTest.java` is a plain `main()` test runner — no JUnit —
so the logic can be checked with just a JDK and the org.json jar (`gradlew selfTest`).

## Privacy pipeline

1. `shouldInterceptRequest` blocks tracker hosts before they are fetched and counts them.
2. `Crawler.loadNow` adds `DNT: 1` and `Sec-GPC: 1` to every navigation.
3. WebView settings disable third-party cookies, disk cache, form saving and geolocation;
   only HTTPS is allowed (manifest `usesCleartextTraffic="false"` as a second lock).
4. `onPause` deletes cookies, WebStorage, history, form data, cache and SSL preferences.
5. The app requests only `INTERNET`; there is no analytics, crash reporting or update
   check anywhere in the codebase.

## Build

Two equivalent build paths:

- **Gradle** (Gradle 8.11.1, AGP 8.7.3, Java 11 target) — used by Android Studio and CI.
- **`build-apk.ps1`** — a dependency-free Windows build using `aapt2`, `javac`, `d8`,
  `zipalign` and `apksigner`. Useful when no Gradle/Android Studio installation exists.

CI (`.github/workflows/android.yml`) runs the self-test and builds the debug APK on every
push. The release workflow (`.github/workflows/release.yml`) attaches the APK to a
GitHub release when a `v*` tag is pushed.

## Ideas for contributors

- More glyph leg shapes (e.g. joints rendered as `+`, feet as `•`).
- Spider behaviour when a page fails to load (it could "drop" and rebuild its web).
- A tiny web view of the crawl graph (the prey ledger already knows the domains).
- Reduce allocations in `SpiderView.onDraw` (paths and paints are reused, but the glyph
  text arrays could be pre-built).
