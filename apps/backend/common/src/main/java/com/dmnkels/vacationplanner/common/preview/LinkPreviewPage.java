package com.dmnkels.vacationplanner.common.preview;

import java.util.regex.Pattern;

/**
 * Kleine HTML-Seite mit Open-Graph-Angaben für Chat-Apps (WhatsApp u. a.), wenn jemand einen Link teilt. Die App selbst
 * ist eine Seite ohne Server-Rendering; deshalb leitet Nginx Vorschau-Bots auf Endpunkte, die diese Seite liefern.
 * Ohne Servlet-Abhängigkeit, damit Module sie gemeinsam nutzen können.
 */
public final class LinkPreviewPage {

    public static final String SITE = "Vacation Planner";
    public static final String FALLBACK_TITLE = SITE;
    public static final String FALLBACK_DESCRIPTION = "Reise planen mit Vacation Planner";
    /** Host mit optionalem Port – alles andere aus dem Header wird verworfen. */
    private static final Pattern HOST = Pattern.compile("[A-Za-z0-9.-]{1,253}(:\\d{1,5})?");

    private LinkPreviewPage() {
    }

    /**
     * Volle Adresse der App, z. B. {@code https://mein-name.duckdns.org:8443} – WhatsApp lädt Vorschaubilder
     * nur über eine vollständige Adresse. Leer, wenn der Host nicht passt; dann bleibt der Pfad relativ.
     */
    public static String origin(String proto, String host) {
        String scheme = "http".equals(proto) ? "http" : "https";
        return host != null && HOST.matcher(host).matches() ? scheme + "://" + host : "";
    }

    /** Wie {@link #origin(String, String)}, aus Scheme, Servername und Port der Anfrage (Standardports entfallen). */
    public static String originOf(String scheme, String serverName, int port) {
        boolean standard = port <= 0 || ("https".equals(scheme) && port == 443) || ("http".equals(scheme) && port == 80);
        return origin(scheme, serverName + (standard ? "" : ":" + port));
    }

    public static String page(String title, String description, String origin) {
        String t = escape(title);
        String d = escape(description);
        return """
                <!DOCTYPE html>
                <html lang="de">
                <head>
                <meta charset="UTF-8" />
                <title>%1$s</title>
                <meta property="og:type" content="website" />
                <meta property="og:site_name" content="%4$s" />
                <meta property="og:title" content="%1$s" />
                <meta property="og:description" content="%2$s" />
                <meta property="og:image" content="%3$s/og-image.png" />
                <meta property="og:image:width" content="1200" />
                <meta property="og:image:height" content="630" />
                <meta name="twitter:card" content="summary_large_image" />
                </head>
                <body></body>
                </html>
                """.formatted(t, d, origin, SITE);
    }

    static String escape(String text) {
        StringBuilder out = new StringBuilder(text.length() + 16);
        for (char c : text.toCharArray()) {
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&#39;");
                default -> out.append(c);
            }
        }
        return out.toString();
    }
}
