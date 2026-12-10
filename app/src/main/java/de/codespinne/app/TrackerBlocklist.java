package de.codespinne.app;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Blockliste fuer Werbe-, Analyse- und Fingerprinting-Dienste. Wird im
 * WebViewClient bei jedem Request geprueft (Hauptdokument und Subressourcen),
 * damit Seiten zwar aussehen wie gewohnt, aber keine Tracker mehr laden.
 */
public final class TrackerBlocklist {

    private TrackerBlocklist() {
    }

    private static final Set<String> HOSTS = new HashSet<>(Arrays.asList(
            // Google Werbung und Analyse
            "doubleclick.net", "googlesyndication.com", "googleadservices.com",
            "google-analytics.com", "googletagmanager.com", "googletagservices.com",
            "adservice.google.com",
            // Meta
            "connect.facebook.net", "graph.facebook.com", "facebook.net",
            // Werbenetzwerke, SSPs, Datenhaendler
            "adnxs.com", "rubiconproject.com", "pubmatic.com", "openx.net",
            "casalemedia.com", "criteo.com", "criteo.net", "taboola.com",
            "outbrain.com", "adform.net", "smartadserver.com", "adsrvr.org",
            "demdex.net", "omtrdc.net", "everesttech.net", "mathtag.com",
            "bluekai.com", "rlcdn.com", "agkn.com", "tapad.com",
            "adsafeprotected.com", "moatads.com", "doubleverify.com",
            "quantserve.com", "scorecardresearch.com", "comscore.com",
            "ads-twitter.com", "analytics.twitter.com", "ads.yahoo.com",
            "advertising.com",
            // Produktanalyse, Session-Recording, Crash-/Fingerprint-Dienste
            "hotjar.com", "hotjar.io", "mixpanel.com", "segment.io", "segment.com",
            "amplitude.com", "fullstory.com", "mouseflow.com", "clarity.ms",
            "heapanalytics.com", "bugsnag.com", "sentry.io",
            "chartbeat.com", "parsely.com",
            // Consent-/Werbe-Sync-Netzwerke
            "consensu.org", "sourcepoint.com", "sp-prod.net", "privacy-mgmt.com"
    ));

    /** Heuristik: typische Tracker-Subdomains. */
    private static final String[] HOST_PREFIXES = {
            "ads.", "ads-", "adserver.", "ad.", "track.", "tracking.",
            "analytics.", "stats.", "pixel.", "metrics.", "telemetry."
    };

    /** Heuristik: Pfade, ueber die Tracker Daten sammeln. */
    private static final String[] PATH_BITS = {
            "/pagead/", "/adsbygoogle", "/collect?", "/beacon?", "/pixel?",
            "/pixel.gif", "/tracking/", "/analytics.js", "/gtag/js"
    };

    /** Prueft eine Request-URL (auch relative/leere Strings sind erlaubt). */
    public static boolean isBlocked(String url) {
        if (url == null || url.isEmpty()) {
            return false;
        }
        String lower = url.toLowerCase(Locale.ROOT);
        if (lower.startsWith("data:") || lower.startsWith("blob:") || lower.startsWith("about:")) {
            return false;
        }
        int schemeEnd = lower.indexOf("://");
        if (schemeEnd < 0) {
            return false;
        }
        String rest = lower.substring(schemeEnd + 3);
        int hostEnd = rest.length();
        for (int i = 0; i < rest.length(); i++) {
            char c = rest.charAt(i);
            if (c == '/' || c == '?' || c == '#' || c == ':') {
                hostEnd = i;
                break;
            }
        }
        String host = rest.substring(0, hostEnd);
        if (host.isEmpty()) {
            return false;
        }
        for (String blocked : HOSTS) {
            if (host.equals(blocked) || host.endsWith("." + blocked)) {
                return true;
            }
        }
        for (String prefix : HOST_PREFIXES) {
            if (host.startsWith(prefix)) {
                return true;
            }
        }
        int pathStart = rest.indexOf('/');
        String path = pathStart < 0 ? "/" : rest.substring(pathStart);
        for (String bit : PATH_BITS) {
            if (path.contains(bit)) {
                return true;
            }
        }
        return false;
    }

    /** Nur fuer Tests/Diagnose: Anzahl der fest eingetragenen Tracker-Hosts. */
    public static int knownHostCount() {
        return HOSTS.size();
    }
}
