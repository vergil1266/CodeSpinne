# Privacy

CodeSpinne is a toy that browses the web, so it was built to leave as little trace as
possible. This page describes exactly what the app does, and — just as importantly —
what it cannot do.

## What the app stores on the device

| Data | Where | Lifetime |
|---|---|---|
| Prey ledger: time, domain, page title, URL, word count | `filesDir/beute.jsonl` (app-private) | until you uninstall, or the app rotates the file at 2 MB |
| Cookies, WebStorage, history, cache, form data | WebView's app-private storage | wiped on every `onPause` (leaving the app) |
| Nothing else | — | — |

There is no database, no preferences file with browsing data, no logs of what you looked
at, and no backup (`android:allowBackup="false"`).

## Network traffic

The app only talks to:

1. The websites the spider visits (HTTPS only).
2. `https://<host>/robots.txt` for those hosts, once per host and session.
3. Subresources the page itself loads — minus anything on the tracker blocklist.

No traffic goes to the developer or any third party. There is no analytics endpoint, no
crash reporter, no update check, no advertising SDK.

## Tracking protection

- **Tracker blocklist** (`TrackerBlocklist.java`): ~50 known advertising, analytics,
  session-recording and fingerprinting hosts, plus heuristics for `pixel.*`, `track.*`,
  `analytics.*` and common tracking paths. Blocked requests are counted and shown in the
  in-app privacy dialog.
- **Third-party cookies off**: only cookies for the visited site are accepted.
- **Only HTTPS**: `http://` links are filtered before loading; the manifest disables
  cleartext traffic system-wide for the app.
- **No disk cache**: `LOAD_NO_CACHE` and `clearCache(true)` on exit.
- **Do Not Track / Global Privacy Control**: sent as headers on every navigation.
- **No permissions** beyond `INTERNET`: no location, camera, microphone, contacts,
  storage, phone state or advertising ID.
- **Wipe on exit**: from `onPause`, the app calls `removeAllCookies`, deletes WebStorage,
  clears history, form data, cache and SSL preferences.

## What privacy protection *cannot* do here

- The browser engine is the system `WebView`. Its fingerprint is whatever Chromium build
  the device ships, and the app cannot change that. Keep WebView updated via the Play
  Store.
- **First-party fingerprinting still works.** A site can combine canvas, fonts, screen
  size and timing within its own page context; an app cannot prevent that. Tracker
  blocking only stops third parties.
- No VPN, Tor or proxy is included. For real anonymity, combine the app with a
  system-wide VPN/Tor and a hardened browser.
- `robots.txt` is respected; that protects site operators, not your anonymity.
- The APK is self-signed. Verify downloads only from the official release page.

## Permissions

```xml
<uses-permission android:name="android.permission.INTERNET" />
```

That is the complete list. The app cannot read your files, location, contacts, camera or
microphone.

## Reporting a privacy problem

If you find a path where the app sends data somewhere it should not, or keeps data after
`onPause`, please report it privately — see [SECURITY.md](../SECURITY.md).
