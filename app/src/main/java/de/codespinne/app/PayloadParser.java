package de.codespinne.app;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.util.ArrayList;
import java.util.List;

/**
 * Wandelt das Ergebnis von WebView.evaluateJavascript in ein Page-Objekt um.
 * WebView liefert einen JSON-kodierten String, d. h. die eigentliche Nutzlast
 * ist doppelt kodiert und wird hier entpackt.
 */
public final class PayloadParser {

    private PayloadParser() {
    }

    public static final class Page {
        public String url = "";
        public String title = "";
        public String text = "";
        public String contentType = "";
        public int wordCount;
        public final List<String> links = new ArrayList<>();
    }

    public static Page parse(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || trimmed.equals("null")) {
            return null;
        }
        String inner;
        try {
            Object value = new JSONTokener(trimmed).nextValue();
            inner = value == null ? null : String.valueOf(value);
        } catch (Exception e) {
            inner = trimmed;
        }
        if (inner == null || inner.isEmpty() || inner.equals("null")) {
            return null;
        }
        try {
            JSONObject object = new JSONObject(inner);
            Page page = new Page();
            page.url = object.optString("url", "");
            page.title = object.optString("title", "");
            page.text = object.optString("text", "");
            page.contentType = object.optString("ct", "");
            page.wordCount = countWords(page.text);
            JSONArray links = object.optJSONArray("links");
            if (links != null) {
                for (int i = 0; i < links.length(); i++) {
                    String link = links.optString(i, null);
                    if (link != null && !link.trim().isEmpty()) {
                        page.links.add(link);
                    }
                }
            }
            return page;
        } catch (Exception e) {
            return null;
        }
    }

    public static int countWords(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        int count = 0;
        boolean inWord = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            boolean space = Character.isWhitespace(c);
            if (!space && !inWord) {
                count++;
                inWord = true;
            } else if (space) {
                inWord = false;
            }
        }
        return count;
    }
}
