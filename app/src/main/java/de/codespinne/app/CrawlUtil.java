package de.codespinne.app;

import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Reine Java-Hilfslogik (keine Android-Abhaengigkeiten): URL-Hygiene,
 * Domain-Erkennung und Auswahl des naechsten Links. Damit laesst sich das
 * Verhalten der Spinne auf der JVM testen, ohne Emulator.
 */
public final class CrawlUtil {

    private CrawlUtil() {
    }

    /** Hosts, die die Spinne meidet (Werbung, Social-Media-Login-Waende, schwere Seiten). */
    private static final Set<String> BLOCKED_HOSTS = new HashSet<>(Arrays.asList(
            "doubleclick.net", "googlesyndication.com", "googleadservices.com",
            "googletagmanager.com", "google-analytics.com", "gstatic.com",
            "facebook.com", "fb.com", "instagram.com", "twitter.com", "x.com",
            "tiktok.com", "linkedin.com", "pinterest.com", "pinterest.de",
            "youtube.com", "youtu.be", "reddit.com", "netflix.com", "twitch.tv",
            "spotify.com", "whatsapp.com", "amazon.de", "amazon.com",
            "ebay.de", "ebay.com", "paypal.com", "apple.com", "microsoft.com",
            "veepee-ad.com", "cookiepedia.co.uk", "jsdelivr.com", "list-manage.com",
            "mailchimp.com", "doubleverify.com", "criteo.com", "taboola.com",
            "outbrain.com", "adnxs.com", "buysellads.com"
    ));

    /** Pfad-Bestandteile, die auf Login / Warenkorb / Einwilligungs-Bloecke deuten. */
    private static final Set<String> BLOCKED_PATHS = new HashSet<>(Arrays.asList(
            "login", "signin", "sign-in", "signup", "sign-up", "register",
            "checkout", "warenkorb", "cart", "logout", "password", "passwort",
            "oauth", "/auth/", "captcha", "sitemap.xml"
    ));

    /** Dateiendungen, die keine lesbaren HTML-Seiten sind. */
    private static final Set<String> BLOCKED_EXT = new HashSet<>(Arrays.asList(
            ".pdf", ".jpg", ".jpeg", ".png", ".gif", ".webp", ".svg", ".ico",
            ".mp3", ".mp4", ".avi", ".mov", ".webm", ".zip", ".rar", ".7z",
            ".tar", ".gz", ".exe", ".apk", ".dmg", ".iso", ".woff", ".woff2",
            ".ttf", ".css", ".js", ".json", ".xml", ".rss", ".atom"
    ));

    private static final String[] SEEDS = new String[]{
            "https://de.wikipedia.org/wiki/Spezial:Zuf%C3%A4llige_Seite",
            "https://en.wikipedia.org/wiki/Special:Random",
            "https://news.ycombinator.com/",
            "https://lobste.rs/",
            "https://www.heise.de/",
            "https://arstechnica.com/",
            "https://www.gutenberg.org/ebooks/",
            "https://developer.android.com/",
            "https://www.nasa.gov/",
            "https://www.smithsonianmag.com/",
            "https://www.deutschlandfunk.de/",
            "https://www.tagesschau.de/"
    };

    public static String[] seeds() {
        return SEEDS.clone();
    }

    /** Liefert den Host einer URL (klein geschrieben) oder null. */
    public static String hostOf(String url) {
        if (url == null) {
            return null;
        }
        String u = url.trim();
        try {
            URI uri = new URI(u);
            String host = uri.getHost();
            if (host != null) {
                return host.toLowerCase(Locale.ROOT);
            }
        } catch (Exception ignored) {
            // weiter unten wird noch ein einfacher Fallback versucht
        }
        if (u.startsWith("//")) {
            try {
                URI uri = new URI("https:" + u);
                String host = uri.getHost();
                if (host != null) {
                    return host.toLowerCase(Locale.ROOT);
                }
            } catch (Exception ignored) {
                // ignore
            }
        }
        return null;
    }

    /** Entfernt "www." und reduziert auf die registrierbare Domain (best effort). */
    public static String registrableDomain(String host) {
        if (host == null) {
            return "";
        }
        String h = host.toLowerCase(Locale.ROOT);
        if (h.startsWith("www.")) {
            h = h.substring(4);
        }
        if (h.isEmpty()) {
            return "";
        }
        String[] parts = h.split("\\.");
        if (parts.length <= 2) {
            return h;
        }
        String tld = parts[parts.length - 1];
        String sld = parts[parts.length - 2];
        if (tld.length() == 2 && Arrays.asList(
                "co", "com", "org", "net", "gov", "ac", "edu", "or", "ne", "go").contains(sld)) {
            return parts[parts.length - 3] + "." + sld + "." + tld;
        }
        return sld + "." + tld;
    }

    /** Kurzer Anzeigename fuer Logs / HUD. */
    public static String shortHost(String url) {
        String host = hostOf(url);
        if (host == null) {
            return "?";
        }
        if (host.startsWith("www.")) {
            host = host.substring(4);
        }
        return host;
    }

    /** Pfad + Query einer URL, wie robots.txt ihn erwartet. */
    public static String pathAndQuery(String url) {
        if (url == null) {
            return "/";
        }
        try {
            URI uri = new URI(url.trim());
            String path = uri.getRawPath();
            String query = uri.getRawQuery();
            if (path == null || path.isEmpty()) {
                path = "/";
            }
            if (query != null && !query.isEmpty()) {
                path = path + "?" + query;
            }
            return path;
        } catch (Exception ignored) {
            return "/";
        }
    }

    /** Normalisierte Form einer URL ohne Fragment (fuer den "besucht"-Cache). */
    public static String normalize(String url) {
        if (url == null) {
            return null;
        }
        String u = url.trim();
        int hash = u.indexOf('#');
        if (hash >= 0) {
            u = u.substring(0, hash);
        }
        return u;
    }

    /** Prueft, ob eine URL fuer die Spinne uninteressant ist. */
    public static boolean isSkippable(String url) {
        if (url == null) {
            return true;
        }
        String u = url.trim();
        if (u.isEmpty() || u.length() > 2000) {
            return true;
        }
        String lower = u.toLowerCase(Locale.ROOT);
        // Nur verschluesseltes HTTPS: kein Klartext-Traffic, keine Tracker-Weiterleitungen.
        if (!lower.startsWith("https://")) {
            return true;
        }
        String host = hostOf(u);
        if (host == null) {
            return true;
        }
        for (String blocked : BLOCKED_HOSTS) {
            if (host.equals(blocked) || host.endsWith("." + blocked)) {
                return true;
            }
        }
        int q = lower.indexOf('?');
        String pathOnly = q < 0 ? lower : lower.substring(0, q);
        for (String ext : BLOCKED_EXT) {
            if (pathOnly.endsWith(ext)) {
                return true;
            }
        }
        String afterScheme = lower.substring(lower.indexOf("://") + 3);
        int slash = afterScheme.indexOf('/');
        String pathQuery = slash < 0 ? "/" : afterScheme.substring(slash);
        for (String bit : BLOCKED_PATHS) {
            if (pathQuery.contains(bit)) {
                return true;
            }
        }
        return false;
    }

    /** Loest eine relative Referenz gegen die Basis-URL auf; null wenn unbrauchbar. */
    public static String resolve(String baseUrl, String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim();
        if (s.isEmpty() || s.startsWith("#")) {
            return null;
        }
        String lower = s.toLowerCase(Locale.ROOT);
        if (lower.startsWith("javascript:") || lower.startsWith("mailto:")
                || lower.startsWith("tel:") || lower.startsWith("data:")
                || lower.startsWith("blob:") || lower.startsWith("intent:")) {
            return null;
        }
        try {
            URI base = new URI(baseUrl);
            URI uri = base.resolve(s.replace(" ", "%20"));
            String scheme = uri.getScheme();
            if (scheme == null) {
                return null;
            }
            scheme = scheme.toLowerCase(Locale.ROOT);
            if (!scheme.equals("http") && !scheme.equals("https")) {
                return null;
            }
            return uri.toString();
        } catch (Exception ignored) {
            if (lower.startsWith("http://") || lower.startsWith("https://")) {
                return s;
            }
            return null;
        }
    }

    /**
     * Saeubert eine Liste roher Links: absolute URLs, keine Duplikate,
     * keine bereits besuchten Seiten, keine Off-Topic-Ziele.
     */
    public static List<String> cleanLinks(String baseUrl, List<String> raw, Set<String> visited, int max) {
        List<String> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) {
            return out;
        }
        Set<String> seen = new LinkedHashSet<>();
        for (String r : raw) {
            if (out.size() >= max) {
                break;
            }
            String abs = resolve(baseUrl, r);
            if (abs == null) {
                continue;
            }
            abs = normalize(abs);
            if (abs == null || abs.isEmpty()) {
                continue;
            }
            if (visited != null && visited.contains(abs)) {
                continue;
            }
            if (isSkippable(abs)) {
                continue;
            }
            if (!seen.add(abs)) {
                continue;
            }
            out.add(abs);
        }
        return out;
    }

    /**
     * Waehlt den naechsten Link. Bevorzugt (80 %) dieselbe Domain, damit die
     * Spinne wie ein echter Crawler ein Netz abarbeitet, streut aber auch
     * fremde Ziele ein. Gibt null zurueck, wenn nichts Brauchbares uebrig ist.
     */
    public static String pickNext(List<String> candidates, String currentDomain,
                                  Map<String, Integer> domainHits, int maxPerDomain,
                                  Random rnd) {
        if (candidates == null || candidates.isEmpty()) {
            return null;
        }
        List<String> same = new ArrayList<>();
        List<String> other = new ArrayList<>();
        for (String u : candidates) {
            String domain = registrableDomain(hostOf(u));
            int hits = 0;
            if (domainHits != null && domainHits.containsKey(domain)) {
                Integer value = domainHits.get(domain);
                hits = value == null ? 0 : value;
            }
            if (hits >= maxPerDomain) {
                continue;
            }
            if (domain.equals(currentDomain)) {
                same.add(u);
            } else {
                other.add(u);
            }
        }
        boolean preferSame = rnd.nextDouble() < 0.8 || other.isEmpty();
        List<String> pool = preferSame ? same : other;
        if (pool.isEmpty()) {
            pool = preferSame ? other : same;
        }
        if (pool.isEmpty()) {
            return null;
        }
        return pool.get(rnd.nextInt(pool.size()));
    }

    /** Zufaelliger Startpunkt fuer eine neue Jagd (vermeidet die aktuelle Domain). */
    public static String pickSeed(String avoidDomain, Random rnd) {
        String[] seeds = SEEDS;
        for (int i = 0; i < 40; i++) {
            String seed = seeds[rnd.nextInt(seeds.length)];
            if (!registrableDomain(hostOf(seed)).equals(avoidDomain)) {
                return seed;
            }
        }
        return seeds[rnd.nextInt(seeds.length)];
    }

    /**
     * Erkennt typische Cookie-/Einwilligungs-Waende, damit die Spinne nicht auf
     * jeder zweiten Seite im Zustimmungsdialog haengen bleibt. Eine echte Seite
     * ueber Cookies wird nicht uebersprungen, weil dort meist deutlich mehr
     * Text steht und der Handlungsaufruf fehlt.
     */
    public static boolean looksLikeConsentWall(String title, String text) {
        String body = text == null ? "" : text;
        int words = PayloadParser.countWords(body);
        if (words > 140) {
            return false;
        }
        String all = ((title == null ? "" : title) + " " + body).toLowerCase(Locale.ROOT);
        boolean cookieish = all.contains("cookie") || all.contains("privacy")
                || all.contains("datenschutz") || all.contains("consent")
                || all.contains("einwilligung");
        boolean callToAction = all.contains("accept") || all.contains("agree")
                || all.contains("zustimm") || all.contains("einwillig")
                || all.contains("akzeptier") || all.contains("einverstanden");
        if (cookieish && callToAction) {
            return true;
        }
        // Paywall / Abo-Seite: Inhalt waere ohne Login nicht lesbar.
        boolean paywallish = all.contains("abonnement") || all.contains(" paywall")
                || all.contains("kostenfrei") || all.contains("premium")
                || all.contains("abo abschliessen") || all.contains("abo abschliessen")
                || all.contains("jetzt abonnieren");
        return paywallish && callToAction && words < 700;
    }
}
