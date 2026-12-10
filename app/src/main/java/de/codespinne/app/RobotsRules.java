package de.codespinne.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Minimaler, aber regelkonformer robots.txt-Parser (RFC 9309):
 * laengster passender Pfad gewinnt, bei Gleichstand gewinnt "Allow",
 * Wildcards "*" und "$" werden unterstuetzt.
 */
public final class RobotsRules {

    public static final RobotsRules ALLOW_ALL = new RobotsRules();

    private static final class Rule {
        final boolean allow;
        final String path;
        final Pattern pattern;

        Rule(boolean allow, String path) {
            this.allow = allow;
            this.path = path;
            this.pattern = toPattern(path);
        }
    }

    private final List<Rule> rules = new ArrayList<>();

    private RobotsRules() {
    }

    private RobotsRules(List<Rule> parsed) {
        rules.addAll(parsed);
    }

    private static Pattern toPattern(String path) {
        String p = path;
        boolean anchor = p.endsWith("$");
        if (anchor) {
            p = p.substring(0, p.length() - 1);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < p.length(); i++) {
            char c = p.charAt(i);
            if (c == '*') {
                sb.append(".*");
            } else {
                sb.append(Pattern.quote(String.valueOf(c)));
            }
        }
        if (anchor) {
            sb.append('$');
        }
        return Pattern.compile(sb.toString());
    }

    /**
     * @param text    Inhalt der robots.txt (darf null sein)
     * @param token   eigener Produkt-Token, z. B. "codespinne"
     */
    public static RobotsRules parse(String text, String token) {
        if (text == null || text.trim().isEmpty()) {
            return ALLOW_ALL;
        }
        String me = token == null ? "" : token.toLowerCase(Locale.ROOT);
        List<Rule> parsed = new ArrayList<>();
        List<String> agents = new ArrayList<>();
        boolean inGroup = false;
        String[] lines = text.split("\r?\n");
        for (String line : lines) {
            String l = line;
            int hash = l.indexOf('#');
            if (hash >= 0) {
                l = l.substring(0, hash);
            }
            l = l.trim();
            if (l.isEmpty()) {
                agents.clear();
                inGroup = false;
                continue;
            }
            int colon = l.indexOf(':');
            if (colon <= 0) {
                continue;
            }
            String key = l.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String value = l.substring(colon + 1).trim();
            if (key.equals("user-agent")) {
                if (!inGroup) {
                    agents.clear();
                    inGroup = true;
                }
                agents.add(value.toLowerCase(Locale.ROOT));
            } else if (inGroup && (key.equals("allow") || key.equals("disallow"))) {
                if (value.isEmpty()) {
                    continue; // "Disallow:" ohne Pfad heisst: alles erlaubt
                }
                boolean matched = false;
                for (String agent : agents) {
                    if (agent.equals("*") || (!agent.isEmpty() && !me.isEmpty()
                            && (me.contains(agent) || agent.contains(me)))) {
                        matched = true;
                        break;
                    }
                }
                if (matched) {
                    parsed.add(new Rule(key.equals("allow"), value));
                }
            }
        }
        if (parsed.isEmpty()) {
            return ALLOW_ALL;
        }
        return new RobotsRules(parsed);
    }

    /** Prueft Pfad + Query auf Erlaubnis. */
    public boolean isAllowed(String pathAndQuery) {
        String path = pathAndQuery == null || pathAndQuery.isEmpty() ? "/" : pathAndQuery;
        Rule best = null;
        for (Rule rule : rules) {
            // robots.txt-Regeln matchen Praefixe, nicht die komplette URL.
            if (!rule.pattern.matcher(path).lookingAt()) {
                continue;
            }
            if (best == null || rule.path.length() > best.path.length()
                    || (rule.path.length() == best.path.length() && rule.allow && !best.allow)) {
                best = rule;
            }
        }
        return best == null || best.allow;
    }

    public int ruleCount() {
        return rules.size();
    }
}
