# CodeSpinne 🕷️

**Ein lebendiger Web-Crawler aus Code-Glyphen.** Spinnen aus Zeichen wie
`/ \ | < > { } ; = + # *` krabbeln über einen In-App-Browser, besuchen zufällige
Seiten, lesen sie aus und folgen Links — während ein Neon-Netz über den Bildschirm
gespannt ist.

![Demo](demo.gif)

> 📥 **Download:** `CodeSpinne-v1.0.0.apk` aus dem
> [letzten Release](https://github.com/vergil1266/CodeSpinne/releases/latest) laden und
> installieren (Android 8+, getestet auf Android 14/15).

## Was es ist

Eine kleine Android-Spielerei mit einem echten Crawler darin:

- Der Seitenbereich ist ein `WebView`. Eine eigene `Canvas`-View zeichnet
  **prozedurale Spinnen aus Code-Zeichen** darüber — Körper, acht Beine, ein
  rotierender Glyphen-Kranz, leuchtende Augen.
- Der Crawler startet auf einer zufälligen Seed-Seite (Wikipedia-Zufallsartikel,
  Hacker News, heise, Ars Technica, Project Gutenberg, …), liest Titel, Text und bis zu
  280 Links aus und folgt einem zufälligen Link. Zu 80 % bleibt er auf der Domain.
- Beim Fressen fliegen Daten-Glyphen (`0 1 { } < >`) in die Spinne, sie pulsiert und
  hält kurz an. Alle vier Seiten spinnt sie ein Junges (bis zu sechs Spinnen).
- Du kannst eine Spinne **mit dem Finger packen und verschieben**. Überall sonst gehen
  Berührungen an die Seite — Scrollen funktioniert normal.

## Was es nicht ist

Ehrliche Version: **eine Spielerei, kein Werkzeug.** Kein Browser, kein
Massen-Scraper, kein Anonymitätstool. Es werden ein paar Seiten pro Minute besucht,
Paywalls und Cookie-Wände übersprungen, `robots.txt` respektiert — und die „Daten“
sind eine lokale Liste von Seitentiteln. Wer einen echten Crawler braucht, nimmt einen
echten. Wer eine Spinne aus Code auf dem Handy crawlen sehen will, nimmt diese App.

- Keine Konten, keine Analyse, keine Werbung, keine Telemetrie.
- Kein Play-Store-Release — die APK ist selbst signiert fürs Sideloaden.
- Kein Ersatz für Brave/Firefox: der In-App-Browser ist Androids `WebView`
  (Chromium-Engine, dieselbe Basis wie Brave), nicht die Brave-App selbst.

## Funktionen

| | |
|---|---|
| **Crawlen** | Zufalls-Seeds, Link-Following, Domain- und Tiefenlimit, drei Tempi |
| **Scrapen** | Titel, Text, Links, Wortzahl — lokal als „Beute“ gespeichert |
| **Spinnen-Grafik** | prozedurales Canvas-Rendering, acht Glyphen-Beine, Laufzyklus, Netzfäden, Fress-Animation |
| **Interaktion** | Spinnen ziehen, antippen, Spinnen-Ebene ein-/ausschalten |
| **Robots** | `robots.txt`-Parser mit `Allow`/`Disallow`, Wildcards, Longest-Match |
| **Privatsphäre** | Tracker-Blockliste, nur HTTPS, keine Drittanbieter-Cookies, Löschung beim Verlassen |
| **Spaß** | Spinnen vermehren sich, während der Crawler arbeitet |

## Screenshots

| Übersicht | Spinne ziehen |
|---|---|
| ![Übersicht](screenshots/01-overview.png) | ![Drag](screenshots/02-drag.png) |
| **Tracking-Schutz** | **Spinnen aus** |
| ![Privacy](screenshots/03-privacy.png) | ![Spinnen aus](screenshots/04-spiders-off.png) |

## Installation

1. [`CodeSpinne-v1.0.0.apk`](https://github.com/vergil1266/CodeSpinne/releases/latest) laden.
2. Aufs Handy kopieren, antippen, „Unbekannte Apps installieren“ für den Dateimanager
   erlauben.
3. Installieren und öffnen. Die Spinne startet nach einer Sekunde von selbst.

Oder selbst bauen, siehe [Bauen](#bauen).

## So läuft der Crawl

```
Seed → laden → 0,9 s warten → scrapen (Titel, Text, Links)
     → Links filtern (Login-Wände, PDFs, soziale Netze, Tracker, besucht)
     → nächsten wählen: 80 % gleiche Domain, 20 % woanders
     → höfliche Pause (1,5–9 s) → robots.txt-Check → nächste Seite
```

- Seiten ohne lesbaren Text, Einwilligungswände und Paywalls werden schnell übersprungen.
- Es wird immer nur eine Seite gleichzeitig geladen; ein 22-s-Watchdog bricht hängende
  Ladevorgänge ab.
- `robots.txt` wird pro Host einmal geladen und gecacht; verbotene Pfade werden geloggt
  statt besucht.
- Pro Seite max. 280 Links und 3.500 Zeichen Text.

## Privatsphäre

CodeSpinne ist privacy-first gebaut, weil eine Spielerei, die im Web surft, kein
Tracking-Gerät werden soll:

- **Tracker-Blocker** für Werbung, Analyse, Session-Recording und Fingerprinting
  (`TrackerBlocklist`), mit Live-Zähler in der App.
- **Nur HTTPS** — `http://`-Ziele werden nie geöffnet; `usesCleartextTraffic` ist auch im
  Manifest deaktiviert.
- **Do Not Track + Global Privacy Control** bei jedem Seitenaufruf als HTTP-Header.
- **Keine Drittanbieter-Cookies**, kein Speichern von Formulardaten, kein Standort,
  kein Platten-Cache.
- **Löschung beim Verlassen:** Cookies, WebStorage, Verlauf, Formulardaten, Cache und
  SSL-Preferences werden gelöscht, sobald die App in den Hintergrund geht.
- **Nur `INTERNET`-Berechtigung**, kein Backup, keine Konten, keine Analyse.

Details und Grenzen: [PRIVACY.md](PRIVACY.md).

## Technik

- Nur Java, kein Kotlin, kein AndroidX, keine Runtime-Abhängigkeiten — APK ca. 50 KB.
- `minSdk 26`, `targetSdk 35`, Hochformat.
- Gradle 8.11.1 + Android Gradle Plugin 8.7.3, Wrapper mit gepinntem SHA-256.
- JVM-Selbsttest (60 Prüfungen) für die reine Java-Logik — ohne Emulator.
- GitHub Actions baut bei jedem Push die Debug-APK und führt die Tests aus.

### Projektstruktur

```
app/src/main/java/de/codespinne/app/
├── MainActivity.java      UI, WebView, Privatsphäre, Beute
├── SpiderView.java        Canvas-Rendering, Laufzyklus, Drag-and-Drop, Nachwuchs
├── Crawler.java           Crawl-Zustandsmaschine, robots.txt, DNT/GPC-Header
├── CrawlUtil.java         URL-Filter, Domain-Logik, Link-Auswahl (getestet)
├── RobotsRules.java       robots.txt-Parser (RFC 9309, getestet)
├── PayloadParser.java     Scrape-Ergebnis auswerten (getestet)
└── TrackerBlocklist.java  Tracker-Erkennung (getestet)
tests/de/codespinne/app/SelfTest.java
docs/                      Screenshots, englische README, Architektur, Privacy
```

Mehr Tiefe: [ARCHITECTURE.md](ARCHITECTURE.md).

## Bauen

```bash
./gradlew assembleDebug     # app/build/outputs/apk/debug/app-debug.apk
./gradlew selfTest          # JVM-Tests der reinen Logik
```

Windows ohne Gradle (JDK 17 + Android SDK nötig):

```powershell
powershell -ExecutionPolicy Bypass -File build-apk.ps1
```

Dieser Weg kompiliert Ressourcen mit `aapt2`, Java mit `javac`, baut das Dex mit `d8`,
richtet mit `zipalign` aus und signiert mit einem lokalen Debug-Key.
Ergebnis: `dist/CodeSpinne-1.0.apk`.

## Mitmachen

Ideen, Bug-Reports und Pull Requests sind willkommen — siehe [CONTRIBUTING.md](../CONTRIBUTING.md).
Die goldene Regel: bleib bei einer Spielerei, bleib privat, bleib ohne Abhängigkeiten.

## Lizenz

[MIT](../LICENSE) © CodeSpinne contributors

---

🇬🇧 [English version](../README.md)
