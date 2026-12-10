package de.codespinne.app;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Selbsttest fuer die reine Java-Logik der Spinne. Laeuft auf der JVM,
 * ohne Emulator und ohne Android-Abhaengigkeit.
 */
public final class SelfTest {

    private static int passed;
    private static int failed;

    public static void main(String[] args) {
        System.out.println("CodeSpinne Selbsttest");
        System.out.println("---------------------");

        testPayloadParser();
        testWordCount();
        testHostAndDomain();
        testSkippable();
        testCleanLinks();
        testPickNext();
        testPickSeed();
        testRobots();
        testNormalize();
        testConsentWall();
        testTracker();

        System.out.println("---------------------");
        System.out.println("OK: " + passed + "   FEHLER: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void check(String name, boolean condition) {
        if (condition) {
            passed++;
            System.out.println("  ok    " + name);
        } else {
            failed++;
            System.out.println("  FAIL  " + name);
        }
    }

    private static void checkEquals(String name, Object expected, Object actual) {
        boolean same = expected == null ? actual == null : expected.equals(actual);
        if (!same) {
            System.out.println("        erwartet: " + expected + "  bekommen: " + actual);
        }
        check(name, same);
    }

    private static String encodePayload(String jsonPayload) {
        // WebView liefert das Ergebnis von JSON.stringify doppelt kodiert.
        return JSONObject.quote(jsonPayload);
    }

    private static void testPayloadParser() {
        String inner = "{\"url\":\"https://de.wikipedia.org/wiki/Berlin\","
                + "\"title\":\"Berlin – Wikipedia\","
                + "\"text\":\"Berlin ist die Hauptstadt von Deutschland.\","
                + "\"ct\":\"text/html\","
                + "\"links\":[\"https://de.wikipedia.org/wiki/Deutschland\",\"relative/ziel\"]}";
        PayloadParser.Page page = PayloadParser.parse(encodePayload(inner));
        check("Payload: Seite erkannt", page != null);
        if (page == null) {
            return;
        }
        checkEquals("Payload: URL", "https://de.wikipedia.org/wiki/Berlin", page.url);
        checkEquals("Payload: Titel", "Berlin – Wikipedia", page.title);
        check("Payload: 2 Links", page.links.size() == 2);
        checkEquals("Payload: Content-Type", "text/html", page.contentType);
        check("Payload: Woerter > 0", page.wordCount >= 6);

        check("Payload: null-Ergebnis wird ignoriert", PayloadParser.parse("null") == null);
        check("Payload: leer wird ignoriert", PayloadParser.parse("") == null);
        check("Payload: kaputtes JSON wird ignoriert", PayloadParser.parse("kein json") == null);
    }

    private static void testWordCount() {
        checkEquals("Woerter: leer", 0, PayloadParser.countWords(""));
        checkEquals("Woerter: einfach", 3, PayloadParser.countWords("die spinne webt"));
        checkEquals("Woerter: Leerraum", 2, PayloadParser.countWords("  foo \n\n bar  "));
    }

    private static void testHostAndDomain() {
        checkEquals("Host: wiki", "de.wikipedia.org",
                CrawlUtil.hostOf("https://de.wikipedia.org/wiki/Berlin"));
        checkEquals("Host: kaputt", null, CrawlUtil.hostOf("nicht-mal-eine-url"));
        checkEquals("Domain: wiki", "wikipedia.org",
                CrawlUtil.registrableDomain("de.wikipedia.org"));
        checkEquals("Domain: www entfernt", "heise.de",
                CrawlUtil.registrableDomain("www.heise.de"));
        checkEquals("Domain: co.uk", "bbc.co.uk",
                CrawlUtil.registrableDomain("news.bbc.co.uk"));
        checkEquals("Host: kurz", "spiegel.de",
                CrawlUtil.shortHost("https://www.spiegel.de/politik/"));
    }

    private static void testSkippable() {
        check("Skip: facebook", CrawlUtil.isSkippable("https://www.facebook.com/x"));
        check("Skip: PDF", CrawlUtil.isSkippable("https://example.org/bericht.pdf"));
        check("Skip: Login", CrawlUtil.isSkippable("https://example.org/login?next=x"));
        check("Skip: javascript", CrawlUtil.isSkippable("javascript:void(0)"));
        check("Skip: fremdes Schema", CrawlUtil.isSkippable("mailto:info@example.org"));
        check("Keep: normale Seite", !CrawlUtil.isSkippable("https://example.org/artikel"));
        check("Skip: HTTP (nur HTTPS erlaubt)", CrawlUtil.isSkippable("http://example.org/artikel"));
        check("Keep: HTTPS", !CrawlUtil.isSkippable("https://example.org/artikel"));
    }

    private static void testCleanLinks() {
        List<String> raw = new ArrayList<>(Arrays.asList(
                "/wiki/Deutschland",
                "https://de.wikipedia.org/wiki/Berlin",
                "https://de.wikipedia.org/wiki/Berlin#Geschichte",
                "javascript:alert(1)",
                "https://www.facebook.com/seite",
                "https://example.org/bild.jpg",
                "../relativ",
                ""
        ));
        HashSet<String> visited = new HashSet<>(Arrays.asList("https://de.wikipedia.org/wiki/Berlin"));
        List<String> cleaned = CrawlUtil.cleanLinks(
                "https://de.wikipedia.org/wiki/Berlin", raw, visited, 50);
        check("Links: Duplikat/Besucht entfernt", !cleaned.contains("https://de.wikipedia.org/wiki/Berlin"));
        check("Links: relativ aufgeloest",
                cleaned.contains("https://de.wikipedia.org/wiki/Deutschland"));
        check("Links: javascript gefiltert",
                !cleaned.stream().anyMatch(link -> link.startsWith("javascript")));
        check("Links: facebook gefiltert",
                !cleaned.stream().anyMatch(link -> link.contains("facebook")));
        check("Links: jpg gefiltert",
                !cleaned.stream().anyMatch(link -> link.endsWith(".jpg")));
        check("Links: kein Duplikat",
                cleaned.size() == new HashSet<>(cleaned).size());
        check("Links: nicht leer", !cleaned.isEmpty());
    }

    private static void testPickNext() {
        List<String> candidates = new ArrayList<>(Arrays.asList(
                "https://de.wikipedia.org/wiki/A",
                "https://de.wikipedia.org/wiki/B",
                "https://de.wikipedia.org/wiki/C",
                "https://example.org/x",
                "https://blocked.example.org/y"
        ));
        Map<String, Integer> hits = new java.util.HashMap<>();
        hits.put("example.org", 99);
        Random rnd = new Random(42);
        int sameDomain = 0;
        int picks = 200;
        for (int i = 0; i < picks; i++) {
            String next = CrawlUtil.pickNext(candidates, "wikipedia.org", hits, 10, rnd);
            if (next == null) {
                check("PickNext: liefert Link", false);
                return;
            }
            if (next.contains("blocked")) {
                check("PickNext: Domain-Limit beachtet", false);
                return;
            }
            if (next.contains("wikipedia.org")) {
                sameDomain++;
            }
        }
        check("PickNext: bevorzugt eigene Domain (>50%)", sameDomain > picks / 2);
        check("PickNext: leer -> null",
                CrawlUtil.pickNext(new ArrayList<>(), "x", hits, 10, rnd) == null);
    }

    private static void testPickSeed() {
        Random rnd = new Random(7);
        boolean avoided = true;
        for (int i = 0; i < 100; i++) {
            String seed = CrawlUtil.pickSeed("wikipedia.org", rnd);
            if (CrawlUtil.registrableDomain(CrawlUtil.hostOf(seed)).equals("wikipedia.org")) {
                avoided = false;
                break;
            }
        }
        check("Seed: meidet aktuelle Domain", avoided);
    }

    private static void testRobots() {
        String robots = "User-agent: *\nDisallow: /private\nAllow: /private/ok\n\n"
                + "User-agent: Googlebot\nDisallow: /\n";
        RobotsRules rules = RobotsRules.parse(robots, "codespinne");
        check("Robots: /private blockiert", !rules.isAllowed("/private/seite"));
        check("Robots: /private/ok erlaubt", rules.isAllowed("/private/ok/seite"));
        check("Robots: /public erlaubt", rules.isAllowed("/public/seite"));

        RobotsRules wildcard = RobotsRules.parse(
                "User-agent: *\nDisallow: /*.pdf$\nAllow: /*.pdf?\n", "codespinne");
        check("Robots: Wildcard pdf blockiert", !wildcard.isAllowed("/download/x.pdf"));
        check("Robots: Wildcard Query erlaubt", wildcard.isAllowed("/download/x.pdf?view=1"));

        RobotsRules empty = RobotsRules.parse("", "codespinne");
        check("Robots: leere Datei erlaubt alles", empty.isAllowed("/egal"));

        RobotsRules agent = RobotsRules.parse(
                "User-agent: Googlebot\nDisallow: /\n\nUser-agent: *\nDisallow: /nur-hier\n",
                "codespinne");
        check("Robots: fremder Bot wird ignoriert", agent.isAllowed("/frei"));
        check("Robots: eigener Block greift", !agent.isAllowed("/nur-hier/x"));
    }

    private static void testNormalize() {
        checkEquals("Normalize: Fragment weg", "https://example.org/a",
                CrawlUtil.normalize("https://example.org/a#foo"));
        checkEquals("Normalize: unveraendert", "https://example.org/a",
                CrawlUtil.normalize("https://example.org/a"));
        checkEquals("Path: Standard", "/",
                CrawlUtil.pathAndQuery("https://example.org"));
    }

    private static void testTracker() {
        check("Tracker: doubleclick", TrackerBlocklist.isBlocked(
                "https://ad.doubleclick.net/ddm/adi/x"));
        check("Tracker: google-analytics", TrackerBlocklist.isBlocked(
                "https://www.google-analytics.com/g/collect?v=2"));
        check("Tracker: facebook-pixel", TrackerBlocklist.isBlocked(
                "https://connect.facebook.net/en_US/fbevents.js"));
        check("Tracker: pixel-Subdomain (Heuristik)", TrackerBlocklist.isBlocked(
                "https://pixel.example.org/x"));
        check("Tracker: normales Bild nicht", !TrackerBlocklist.isBlocked(
                "https://de.wikipedia.org/static/logo.png"));
        check("Tracker: normale Seite nicht", !TrackerBlocklist.isBlocked(
                "https://www.heise.de/artikel"));
        check("Tracker: data-URL nicht", !TrackerBlocklist.isBlocked(
                "data:image/png;base64,AAA"));
        check("Tracker: Liste gefuellt", TrackerBlocklist.knownHostCount() > 40);
    }

    private static void testConsentWall() {
        check("Consent: Banner erkannt", CrawlUtil.looksLikeConsentWall("Privacy",
                "We care about your privacy. We and our partners use cookies. I ACCEPT"));
        check("Consent: normale Seite nicht", !CrawlUtil.looksLikeConsentWall("Berlin",
                "Berlin ist die Hauptstadt von Deutschland. Der Bundestag hat heute entschieden."));
        StringBuilder longText = new StringBuilder();
        for (int i = 0; i < 200; i++) {
            longText.append("artikel ");
        }
        longText.append("cookies akzeptieren");
        check("Consent: langer Artikel nicht uebersprungen",
                !CrawlUtil.looksLikeConsentWall("Cookies erklaert", longText.toString()));
        check("Consent: Paywall erkannt", CrawlUtil.looksLikeConsentWall("FAZ.NET",
                "Wie moechten Sie FAZ.NET nutzen? Mit Werbung und Cookies nutzen."
                        + " Einverstanden. FAZ+ Premium Abonnement."));
        check("Skip: Werbe-Domain", CrawlUtil.isSkippable("https://www.veepee-ad.com/x"));
    }
}
