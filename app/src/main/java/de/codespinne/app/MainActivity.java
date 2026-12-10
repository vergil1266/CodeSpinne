package de.codespinne.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Message;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebViewDatabase;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Hauptbildschirm: In-App-Browser (WebView) + darueber die CodeSpinnen.
 *
 * Privatsphaere: Tracker werden blockiert, Drittanbieter-Cookies sind aus,
 * nur HTTPS, und beim Verlassen der App werden Cookies, Web-Storage, Verlauf,
 * Formulardaten und Cache geloescht.
 */
public final class MainActivity extends Activity implements Crawler.Listener {

    private static final String TAG = "CodeSpinne";

    private static final String BEUTE_FILE = "beute.jsonl";
    private static final String BEUTE_OLD_FILE = "beute.old.jsonl";
    private static final long BEUTE_MAX_BYTES = 2_000_000L;

    private WebView web;
    private SpiderView spider;
    private TextView stateText;
    private TextView statText;
    private TextView logText;
    private Button btnToggle;
    private Button btnHunt;
    private Button btnBeute;
    private Button btnSpinnen;
    private Button btnTempo;
    private Button btnPrivat;

    private Crawler crawler;
    private File beuteFile;
    private ExecutorService io;

    private final List<String> logLines = new ArrayList<>();
    private final AtomicInteger blockedTrackers = new AtomicInteger();

    private boolean active;
    private boolean shuttingDown;
    private boolean spidersVisible = true;
    private boolean dragHintShown;
    private int scrapes;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_main);
        configureSystemBars();

        io = Executors.newSingleThreadExecutor();
        beuteFile = new File(getFilesDir(), BEUTE_FILE);

        web = findViewById(R.id.web);
        spider = findViewById(R.id.spider);
        stateText = findViewById(R.id.stateText);
        statText = findViewById(R.id.statText);
        logText = findViewById(R.id.logText);
        btnToggle = findViewById(R.id.btnToggle);
        btnHunt = findViewById(R.id.btnHunt);
        btnBeute = findViewById(R.id.btnBeute);
        btnSpinnen = findViewById(R.id.btnSpinnen);
        btnTempo = findViewById(R.id.btnTempo);
        btnPrivat = findViewById(R.id.btnPrivat);

        crawler = new Crawler(web, this);
        setupWebView();
        applyWindowInsets();
        spider.setListener(this::onSpiderGrabbed);

        final View panel = findViewById(R.id.panel);
        panel.addOnLayoutChangeListener((view, left, top, right, bottom,
                                         oldLeft, oldTop, oldRight, oldBottom) ->
                spider.setBottomExclusion(view.getHeight() + dp(8)));

        btnToggle.setOnClickListener(view -> setActive(!active));
        btnHunt.setOnClickListener(view -> {
            setActive(true);
            spider.celebrate();
            crawler.newHunt();
        });
        btnBeute.setOnClickListener(view -> showBeute());
        btnSpinnen.setOnClickListener(view -> toggleSpiders());
        btnTempo.setOnClickListener(view -> cycleTempo());
        btnPrivat.setOnClickListener(view -> showPrivacy());

        btnSpinnen.setText(spidersVisible ? R.string.btn_spiders_on : R.string.btn_spiders_off);
        btnTempo.setText(crawler.getTempo().label.toUpperCase(Locale.GERMAN));

        // Die Spinne startet direkt los, sobald die App offen ist.
        web.postDelayed(() -> setActive(true), 800);
    }

    private void onSpiderGrabbed() {
        if (!dragHintShown) {
            dragHintShown = true;
            Toast.makeText(this, getString(R.string.drag_hint), Toast.LENGTH_SHORT).show();
        }
    }

    // --------------------------------------------------------------- Fenster

    private void configureSystemBars() {
        Window window = getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
            try {
                WindowInsetsController controller = window.getInsetsController();
                if (controller != null) {
                    controller.setSystemBarsAppearance(0,
                            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
                }
            } catch (Throwable ignored) {
                // Ist nur Kosmetik - auf manchen Geraeten noch nicht verfuegbar.
            }
        } else {
            window.setStatusBarColor(Color.TRANSPARENT);
            window.setNavigationBarColor(Color.TRANSPARENT);
            window.getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }

    private void applyWindowInsets() {
        final View root = findViewById(R.id.root);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            int top;
            int bottom;
            if (Build.VERSION.SDK_INT >= 30) {
                Insets bars = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout());
                top = bars.top;
                bottom = bars.bottom;
            } else {
                top = insets.getSystemWindowInsetTop();
                bottom = insets.getSystemWindowInsetBottom();
            }
            view.setPadding(0, top, 0, bottom);
            return insets;
        });
        root.requestApplyInsets();
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    // ---------------------------------------------------------------- WebView

    private void setupWebView() {
        web.setBackgroundColor(0xFF070B09);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(false);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setMediaPlaybackRequiresUserGesture(true);
        settings.setBlockNetworkImage(false);
        // Kein Plattencache: jede Seite wird frisch geladen.
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        // Kein Mischen von HTTP in HTTPS-Seiten.
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);
        settings.setGeolocationEnabled(false);
        settings.setSaveFormData(false);
        settings.setSafeBrowsingEnabled(true);
        settings.setTextZoom(84);
        settings.setUserAgentString(settings.getUserAgentString() + " CodeSpinne/1.0");
        web.setVerticalScrollBarEnabled(false);
        web.setHorizontalScrollBarEnabled(false);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);

        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.setAcceptThirdPartyCookies(web, false);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request == null ? null : request.getUrl();
                String scheme = uri == null || uri.getScheme() == null
                        ? "" : uri.getScheme().toLowerCase(Locale.GERMAN);
                return !(scheme.equals("http") || scheme.equals("https"));
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri uri = request == null ? null : request.getUrl();
                String url = uri == null ? null : uri.toString();
                if (TrackerBlocklist.isBlocked(url)) {
                    blockedTrackers.incrementAndGet();
                    return new WebResourceResponse("text/plain", "utf-8",
                            new ByteArrayInputStream(new byte[0]));
                }
                return null;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                crawler.onPageFinished(url);
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request,
                                        WebResourceError error) {
                if (request != null && request.isForMainFrame()) {
                    CharSequence description = error == null ? null : error.getDescription();
                    crawler.onLoadError(description == null ? null : description.toString());
                }
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog,
                                          boolean isUserGesture, Message resultMsg) {
                return false;
            }
        });
    }

    // ------------------------------------------------------------ Steuerung

    private void setActive(boolean want) {
        active = want;
        btnToggle.setText(want ? R.string.btn_pause : R.string.btn_start);
        if (spider != null) {
            spider.setResting(!want);
        }
        if (want) {
            if (!crawler.isRunning()) {
                crawler.start();
            }
        } else {
            crawler.pause();
        }
    }

    private void toggleSpiders() {
        spidersVisible = !spidersVisible;
        spider.setSpidersVisible(spidersVisible);
        btnSpinnen.setText(spidersVisible ? R.string.btn_spiders_on : R.string.btn_spiders_off);
        onLog(spidersVisible
                ? "» spinnen krabbeln wieder über die seite"
                : "» spinnen versteckt · die jagd läuft weiter");
    }

    private void cycleTempo() {
        Crawler.Tempo next = crawler.getTempo().next();
        crawler.setTempo(next);
        btnTempo.setText(next.label.toUpperCase(Locale.GERMAN));
        Toast.makeText(this, "Tempo: " + next.label, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onBackPressed() {
        if (active) {
            setActive(false);
            Toast.makeText(this, "Spinne pausiert · nochmal zurück beendet die App",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (web != null) {
            web.onPause();
        }
        if (crawler != null) {
            crawler.pause();
        }
        if (spider != null) {
            spider.setResting(true);
        }
        wipeBrowserData();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) {
            web.onResume();
        }
        if (active && !shuttingDown && crawler != null) {
            crawler.start();
            spider.setResting(false);
        }
    }

    @Override
    protected void onDestroy() {
        shuttingDown = true;
        if (crawler != null) {
            crawler.shutdown();
        }
        if (io != null) {
            io.shutdownNow();
        }
        if (web != null) {
            web.destroy();
        }
        super.onDestroy();
    }

    // -------------------------------------------------------------- Privatheit

    /** Loescht Cookies, Web-Storage, Verlauf, Formulardaten und Cache. */
    private void wipeBrowserData() {
        try {
            CookieManager cookies = CookieManager.getInstance();
            cookies.removeAllCookies(null);
            cookies.flush();
        } catch (Throwable ignored) {
            // ignore
        }
        try {
            WebStorage.getInstance().deleteAllData();
        } catch (Throwable ignored) {
            // ignore
        }
        try {
            WebViewDatabase database = WebViewDatabase.getInstance(this);
            database.clearHttpAuthUsernamePassword();
            database.clearUsernamePassword();
            database.clearFormData();
        } catch (Throwable ignored) {
            // ignore
        }
        if (web != null) {
            try {
                web.clearHistory();
                web.clearFormData();
                web.clearCache(true);
                web.clearSslPreferences();
            } catch (Throwable ignored) {
                // ignore
            }
        }
        Log.d(TAG, "Privatsphaere: Cookies, Verlauf, Cache und Formulardaten geloescht");
    }

    private void showPrivacy() {
        String body = getString(R.string.privacy_body, blockedTrackers.get());
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.privacy_title))
                .setMessage(body)
                .setPositiveButton(getString(R.string.privacy_ok), null)
                .setNeutralButton(getString(R.string.privacy_wipe), (dialog, which) -> {
                    wipeBrowserData();
                    blockedTrackers.set(0);
                    Toast.makeText(this, getString(R.string.privacy_wiped),
                            Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    // ----------------------------------------------------- Crawler-Ereignisse

    @Override
    public void onState(String state) {
        if (stateText != null) {
            stateText.setText("SPINNE · " + state);
        }
    }

    @Override
    public void onLog(String line) {
        logLines.add(line);
        while (logLines.size() > 3) {
            logLines.remove(0);
        }
        if (logText != null) {
            logText.setText(TextUtils.join("\n", logLines));
        }
    }

    @Override
    public void onStats(int pages, int links, int words) {
        if (statText != null) {
            statText.setText(pages + " seiten · " + links + " links · " + words + " wörter");
        }
    }

    @Override
    public void onScrape(String domain, String title, String url, int words) {
        appendBeute(domain, title, url, words);
        scrapes++;
        if (scrapes % 4 == 0 && spider != null && spider.spawn()) {
            onLog("» die spinne spinnt ein junges · " + spider.getSpiderCount()
                    + " spinnen im netz");
        }
    }

    @Override
    public void onFeed() {
        if (spider != null) {
            spider.feed();
        }
    }

    @Override
    public void onBusy(boolean busy) {
        // Aktuell kein Spinner im UI noetig.
    }

    // ----------------------------------------------------------------- Beute

    private void appendBeute(final String domain, final String title,
                             final String url, final int words) {
        final String line;
        try {
            JSONObject object = new JSONObject();
            object.put("ts", System.currentTimeMillis());
            object.put("d", domain);
            object.put("t", title);
            object.put("u", url);
            object.put("w", words);
            line = object.toString();
        } catch (Exception e) {
            return;
        }
        io.execute(() -> {
            // Datei klein halten: ab 2 MB wird die alte Beute weggerollt.
            try {
                if (beuteFile.length() > BEUTE_MAX_BYTES) {
                    File old = new File(beuteFile.getParentFile(), BEUTE_OLD_FILE);
                    if (old.exists()) {
                        old.delete();
                    }
                    beuteFile.renameTo(old);
                }
            } catch (Exception ignored) {
                // ignore
            }
            try (FileOutputStream output = new FileOutputStream(beuteFile, true);
                 OutputStreamWriter writer = new OutputStreamWriter(output, StandardCharsets.UTF_8)) {
                writer.write(line);
                writer.write("\n");
            } catch (Exception ignored) {
                // Beute ist nicht kritisch - im Zweifel einfach verwerfen.
            }
        });
    }

    private List<String> readRecentBeute(int max) {
        ArrayDeque<String> lines = new ArrayDeque<>();
        if (beuteFile == null || !beuteFile.exists()) {
            return new ArrayList<>();
        }
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(beuteFile), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.trim().isEmpty()) {
                    continue;
                }
                lines.addLast(line);
                while (lines.size() > max) {
                    lines.removeFirst();
                }
            }
        } catch (Exception ignored) {
            // ignore
        }
        return new ArrayList<>(lines);
    }

    private void showBeute() {
        List<String> recent = readRecentBeute(120);
        final String text;
        if (recent.isEmpty()) {
            text = getString(R.string.beute_empty);
        } else {
            SimpleDateFormat format = new SimpleDateFormat("HH:mm", Locale.GERMANY);
            StringBuilder builder = new StringBuilder();
            for (String line : recent) {
                try {
                    JSONObject object = new JSONObject(line);
                    long timestamp = object.optLong("ts");
                    String domain = object.optString("d", "?");
                    String title = object.optString("t", "?");
                    int words = object.optInt("w", 0);
                    builder.append(format.format(new Date(timestamp)))
                            .append("  ").append(domain).append('\n')
                            .append("   ").append(title).append('\n')
                            .append("   ").append(words).append(" wörter\n\n");
                } catch (Exception ignored) {
                    // defekte Zeile ueberspringen
                }
            }
            text = builder.toString().trim();
        }
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.beute_title))
                .setMessage(text)
                .setPositiveButton(R.string.dialog_ok, null)
                .setNeutralButton(R.string.dialog_share,
                        (dialog, which) -> shareBeute(text))
                .show();
    }

    private void shareBeute(String text) {
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_SUBJECT, getString(R.string.share_subject));
        intent.putExtra(Intent.EXTRA_TEXT, text);
        startActivity(Intent.createChooser(intent, getString(R.string.share_subject)));
    }
}
