package de.codespinne.app;

import android.os.Handler;
import android.os.Looper;
import android.webkit.ValueCallback;
import android.webkit.WebView;


import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Der eigentliche Crawler: besucht Zufalls-Seiten (Seeds), extrahiert per
 * JavaScript Titel/Text/Links, waehlt daraus zufaellig den naechsten Link und
 * respektiert robots.txt. Laeuft komplett auf dem UI-Thread, nur der
 * robots.txt-Abruf passiert in einem Hintergrund-Thread.
 */
public final class Crawler {

    public interface Listener {
        void onState(String state);

        void onLog(String line);

        void onStats(int pages, int links, int words);

        void onScrape(String domain, String title, String url, int words);

        void onFeed();

        void onBusy(boolean busy);
    }

    public enum Tempo {
        RUHIG("ruhig", 5500, 9000),
        NORMAL("normal", 3200, 5600),
        FLINK("flink", 1500, 2800);

        public final String label;
        private final int minMs;
        private final int maxMs;

        Tempo(String label, int minMs, int maxMs) {
            this.label = label;
            this.minMs = minMs;
            this.maxMs = maxMs;
        }

        public int randomMs(Random rnd) {
            return minMs + rnd.nextInt(maxMs - minMs + 1);
        }

        public Tempo next() {
            Tempo[] all = values();
            return all[(ordinal() + 1) % all.length];
        }
    }

    private static final int MAX_VISITED = 2500;
    private static final int MAX_PER_DOMAIN = 10;
    private static final int MAX_DEPTH = 8;
    private static final int LOAD_TIMEOUT_MS = 22000;
    private static final int SCRAPE_DELAY_MS = 900;
    private static final int MAX_ROBOTS_CACHE = 400;
    private static final String ROBOTS_UA = "CodeSpinne/1.0 (Android; polite crawler)";

    /** Datensparsamkeit: Do Not Track und Global Privacy Control mitsenden. */
    private static final Map<String, String> PRIVACY_HEADERS;

    static {
        Map<String, String> headers = new HashMap<>();
        headers.put("DNT", "1");
        headers.put("Sec-GPC", "1");
        PRIVACY_HEADERS = Collections.unmodifiableMap(headers);
    }

    /** Wird im WebView ausgefuehrt und liefert Titel, Text und Links der Seite. */
    private static final String SCRAPE_JS =
            "(function(){try{"
                    + "var txt=(document.body&&document.body.innerText||'').replace(/\\s+/g,' ').trim();"
                    + "var a=document.querySelectorAll('a[href]'),links=[];"
                    + "for(var i=0;i<a.length&&links.length<280;i++){var h=a[i].href;"
                    + "if(h&&(h.indexOf('http://')===0||h.indexOf('https://')===0))links.push(h);}"
                    + "return JSON.stringify({url:location.href,title:document.title||'',"
                    + "text:txt.slice(0,3500),ct:(document.contentType||''),links:links});"
                    + "}catch(e){return JSON.stringify({url:location.href,title:'',text:'',links:[]});}})()";

    private final WebView web;
    private final Listener out;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService net = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "codespinne-netz");
        thread.setDaemon(true);
        return thread;
    });

    private final Random rnd = new Random();
    private final LinkedHashSet<String> visited = new LinkedHashSet<>();
    private final ArrayDeque<String> visitedOrder = new ArrayDeque<>();
    private final Map<String, Integer> domainHits = new HashMap<>();
    private final Map<String, RobotsRules> robotsCache = new HashMap<>();
    private final String[] seeds = CrawlUtil.seeds();

    private List<String> lastLinks = new ArrayList<>();
    private String currentUrl = "";
    private String currentDomain = "";
    private String pendingUrl;

    private int depth;
    private int pages;
    private int linksTotal;
    private int wordsTotal;
    private int navToken;

    private boolean running;
    private boolean loading;
    private boolean destroyed;

    private Tempo tempo = Tempo.NORMAL;

    private final Runnable nextRunnable;
    private final Runnable scrapeRunnable;
    private final Runnable watchdog;

    public Crawler(WebView web, Listener listener) {
        this.web = web;
        this.out = listener;
        this.nextRunnable = () -> nextStep();
        this.scrapeRunnable = () -> scrapeNow();
        this.watchdog = () -> {
            if (!loading || destroyed) {
                return;
            }
            loading = false;
            pendingUrl = null;
            web.stopLoading();
            out.onLog("» netz hängt · spinne sucht neuen faden");
            scheduleNext(1200);
        };
    }

    public void start() {
        if (destroyed || running) {
            return;
        }
        running = true;
        out.onBusy(true);
        out.onLog("» fäden gespannt · die spinne erwacht");
        nextStep();
    }

    public void pause() {
        if (destroyed) {
            return;
        }
        running = false;
        loading = false;
        pendingUrl = null;
        navToken++;
        ui.removeCallbacks(nextRunnable);
        ui.removeCallbacks(scrapeRunnable);
        ui.removeCallbacks(watchdog);
        out.onState("pausiert");
        out.onLog("» spinne sitzt still im netz");
        out.onBusy(false);
    }

    public void newHunt() {
        if (destroyed) {
            return;
        }
        depth = 0;
        lastLinks.clear();
        domainHits.clear();
        out.onLog("» neue jagd: spinne sucht frische beute");
        if (!running) {
            running = true;
            out.onBusy(true);
        }
        String seed = CrawlUtil.pickSeed(currentDomain, rnd);
        out.onLog("» start: " + CrawlUtil.shortHost(seed));
        open(seed);
    }

    public void setTempo(Tempo newTempo) {
        if (newTempo == null) {
            return;
        }
        tempo = newTempo;
        out.onLog("» tempo: " + tempo.label);
    }

    public Tempo getTempo() {
        return tempo;
    }

    public void shutdown() {
        destroyed = true;
        running = false;
        ui.removeCallbacksAndMessages(null);
        net.shutdownNow();
    }

    public boolean isRunning() {
        return running;
    }

    // ---------------------------------------------------------------- Ablauf

    private void nextStep() {
        if (destroyed || !running || loading) {
            return;
        }
        String next = pickNextCandidate();
        if (next == null) {
            next = CrawlUtil.pickSeed(currentDomain, rnd);
            depth = 0;
            out.onLog("» neuer faden: " + CrawlUtil.shortHost(next));
        }
        open(next);
    }

    private String pickNextCandidate() {
        if (depth >= MAX_DEPTH) {
            return null;
        }
        List<String> fresh = new ArrayList<>();
        for (String candidate : lastLinks) {
            String key = CrawlUtil.normalize(candidate);
            if (key != null && !visited.contains(key)) {
                fresh.add(candidate);
            }
        }
        return CrawlUtil.pickNext(fresh, currentDomain, domainHits, MAX_PER_DOMAIN, rnd);
    }

    private void open(final String url) {
        if (destroyed || !running) {
            return;
        }
        loading = true;
        pendingUrl = url;
        out.onState("spinne klettert · " + CrawlUtil.shortHost(url));
        final int token = ++navToken;
        net.submit(() -> {
            boolean allowed = true;
            try {
                allowed = robotsFor(url).isAllowed(CrawlUtil.pathAndQuery(url));
            } catch (Throwable ignored) {
                allowed = true;
            }
            final boolean green = allowed;
            ui.post(() -> {
                if (destroyed || !running || token != navToken) {
                    loading = false;
                    return;
                }
                if (!green) {
                    loading = false;
                    markVisited(url);
                    out.onLog("» robots.txt: hier nicht · spinne weicht aus");
                    scheduleNext(400);
                    return;
                }
                loadNow(url);
            });
        });
    }

    private void loadNow(String url) {
        loading = true;
        pendingUrl = url;
        ui.removeCallbacks(watchdog);
        ui.postDelayed(watchdog, LOAD_TIMEOUT_MS);
        web.loadUrl(url, PRIVACY_HEADERS);
    }

    /** Wird vom WebViewClient aufgerufen, sobald die Seite geladen ist. */
    public void onPageFinished(String url) {
        if (destroyed || !running || !loading) {
            return;
        }
        loading = false;
        pendingUrl = url;
        ui.removeCallbacks(watchdog);
        out.onState("spinne liest · " + CrawlUtil.shortHost(url));
        ui.removeCallbacks(scrapeRunnable);
        ui.postDelayed(scrapeRunnable, SCRAPE_DELAY_MS);
    }

    /** Wird vom WebViewClient aufgerufen, wenn das Laden fehlschlaegt. */
    public void onLoadError(String description) {
        if (destroyed || !running) {
            return;
        }
        loading = false;
        pendingUrl = null;
        ui.removeCallbacks(watchdog);
        String desc = description == null ? "netz gerissen" : description;
        if (desc.length() > 60) {
            desc = desc.substring(0, 58) + "…";
        }
        out.onLog("» netz gerissen (" + desc + ") · spinne webt neu");
        scheduleNext(1300);
    }

    private void scrapeNow() {
        if (destroyed || !running) {
            return;
        }
        web.evaluateJavascript(SCRAPE_JS, new ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                onPayload(value);
            }
        });
    }

    private void onPayload(String raw) {
        if (destroyed || !running) {
            return;
        }
        PayloadParser.Page page = PayloadParser.parse(raw);
        if (page == null) {
            out.onLog("» seite ohne lesbaren text · spinne zieht weiter");
            loading = false;
            scheduleNext(tempo.randomMs(rnd));
            return;
        }
        String url = page.url.isEmpty() ? (pendingUrl == null ? "" : pendingUrl) : page.url;
        String domain = CrawlUtil.registrableDomain(CrawlUtil.hostOf(url));

        // Cookie-Banner und Einwilligungswaende ueberspringen statt darin zu haengen.
        if (CrawlUtil.looksLikeConsentWall(page.title, page.text)) {
            markVisited(url);
            loading = false;
            out.onLog("» cookie-wand / paywall · spinne weicht aus");
            scheduleNext(600);
            return;
        }

        // RSS-/XML-/JSON-Antworten sind keine lesbaren Seiten, sondern Rohquelltext.
        if (!page.contentType.isEmpty()
                && !page.contentType.toLowerCase(Locale.ROOT).contains("html")) {
            markVisited(url);
            loading = false;
            out.onLog("» kein html (" + page.contentType + ") · spinne zieht weiter");
            scheduleNext(400);
            return;
        }

        // Seiten, auf denen JavaScript nichts Lesbares hinterlaesst, schnell abhaken.
        if (page.wordCount < 15) {
            markVisited(url);
            loading = false;
            out.onLog("» seite ohne lesbaren text · spinne zieht weiter");
            scheduleNext(500);
            return;
        }

        currentUrl = url;
        currentDomain = domain;

        pages++;
        wordsTotal += page.wordCount;
        int hits = domainHits.containsKey(domain) ? domainHits.get(domain) : 0;
        domainHits.put(domain, hits + 1);

        List<String> links = CrawlUtil.cleanLinks(url, page.links, visited, 250);
        linksTotal += links.size();
        lastLinks = links;
        depth++;
        markVisited(url);

        String title = page.title == null ? "" : page.title.trim();
        if (title.isEmpty()) {
            title = "(ohne titel)";
        }
        String shortTitle = title.length() > 46 ? title.substring(0, 44) + "…" : title;

        out.onStats(pages, linksTotal, wordsTotal);
        out.onLog("» " + domain + " · " + shortTitle + " · " + page.wordCount
                + " wörter · " + links.size() + " links");
        out.onScrape(domain, title, url, page.wordCount);
        out.onFeed();
        out.onState("spinne frisst · " + domain + " · tiefe " + depth);
        scheduleNext(tempo.randomMs(rnd));
    }

    private void markVisited(String url) {
        String key = CrawlUtil.normalize(url);
        if (key == null) {
            return;
        }
        if (visited.add(key)) {
            visitedOrder.addLast(key);
            while (visitedOrder.size() > MAX_VISITED) {
                String old = visitedOrder.removeFirst();
                visited.remove(old);
            }
        }
    }

    private void scheduleNext(int delayMs) {
        ui.removeCallbacks(nextRunnable);
        if (!destroyed && running) {
            ui.postDelayed(nextRunnable, Math.max(200, delayMs));
        }
    }

    // -------------------------------------------------------------- robots.txt

    private RobotsRules robotsFor(String url) {
        String host = CrawlUtil.hostOf(url);
        if (host == null) {
            return RobotsRules.ALLOW_ALL;
        }
        RobotsRules cached = robotsCache.get(host);
        if (cached != null) {
            return cached;
        }
        RobotsRules rules = RobotsRules.ALLOW_ALL;
        try {
            String body = fetchText("https://" + host + "/robots.txt", 3500);
            if (body != null) {
                rules = RobotsRules.parse(body, "codespinne");
            }
        } catch (Throwable ignored) {
            rules = RobotsRules.ALLOW_ALL;
        }
        if (robotsCache.size() > MAX_ROBOTS_CACHE) {
            robotsCache.clear();
        }
        robotsCache.put(host, rules);
        return rules;
    }

    private String fetchText(String urlString, int timeoutMs) throws Exception {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(urlString).openConnection();
            connection.setConnectTimeout(timeoutMs);
            connection.setReadTimeout(timeoutMs);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("User-Agent", ROBOTS_UA);
            int code = connection.getResponseCode();
            if (code != 200) {
                return null;
            }
            StringBuilder builder = new StringBuilder();
            try (InputStream in = connection.getInputStream();
                 BufferedReader reader = new BufferedReader(
                         new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    builder.append(line).append('\n');
                    if (builder.length() > 262144) {
                        break;
                    }
                }
            }
            return builder.toString();
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

}
