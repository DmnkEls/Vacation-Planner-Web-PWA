package com.dmnkels.vacationplanner.integrations.menus;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Webseiten von Restaurants abrufen (#116) – vorsichtig, weil die Adressen aus OpenStreetMap kommen und damit von
 * Fremden: nur http/https auf den Standard-Ports, keine Adressen im eigenen Netz (sonst könnte ein Eintrag das NAS
 * dazu bringen, interne Dienste abzufragen), Weiterleitungen einzeln geprüft, höchstens 2 MB, robots.txt beachtet,
 * je Host höchstens eine Anfrage alle 2 Sekunden.
 */
@Component
public class SafeWeb {

    /** Eine geladene Seite oder Datei. */
    public record Page(URI uri, String contentType, byte[] body) {
    }

    /** Abruf verweigert (fremdes Netz, robots.txt, falsches Schema) – kein Fehler des Dienstes. */
    public static class BlockedException extends IOException {
        public BlockedException(String message) {
            super(message);
        }
    }

    static final int MAX_BYTES = 2 * 1024 * 1024;
    static final Duration PER_HOST = Duration.ofSeconds(2);
    private static final int MAX_REDIRECTS = 3;

    private final HttpClient http;
    private final String userAgent;
    private final Map<String, Instant> lastRequest = new ConcurrentHashMap<>();
    private final Map<String, Robots> robots = new ConcurrentHashMap<>();

    public SafeWeb(@Value("${app.integrations.user-agent:vacation-planner/0.1 (https://github.com/DmnkEls/vacation-planner)}") String userAgent) {
        this.userAgent = userAgent;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    public Page get(URI start) throws IOException, InterruptedException {
        URI uri = start;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            check(uri);
            if (!robotsFor(uri).allows(pathOf(uri))) {
                throw new BlockedException("robots.txt erlaubt den Abruf nicht: " + uri);
            }
            HttpResponse<InputStream> response = send(uri);
            int status = response.statusCode();
            if (status >= 300 && status < 400) {
                String location = response.headers().firstValue("location").orElse(null);
                response.body().close();
                if (location == null) {
                    throw new IOException("Weiterleitung ohne Ziel: " + uri);
                }
                uri = uri.resolve(location);
                continue;
            }
            byte[] body;
            try (InputStream in = response.body()) {
                body = in.readNBytes(MAX_BYTES);
            }
            if (status >= 400) {
                throw new IOException("HTTP " + status + " für " + uri);
            }
            return new Page(uri, response.headers().firstValue("content-type").orElse("").toLowerCase(Locale.ROOT), body);
        }
        throw new IOException("Zu viele Weiterleitungen: " + start);
    }

    private HttpResponse<InputStream> send(URI uri) throws IOException, InterruptedException {
        throttle(uri.getHost());
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(15))
                .header("User-Agent", userAgent)
                .header("Accept", "text/html,application/xhtml+xml,application/pdf;q=0.9,*/*;q=0.5")
                .GET().build();
        return http.send(request, HttpResponse.BodyHandlers.ofInputStream());
    }

    private void throttle(String host) throws InterruptedException {
        Instant last = lastRequest.get(host);
        if (last != null) {
            long wait = Duration.between(Instant.now(), last.plus(PER_HOST)).toMillis();
            if (wait > 0) {
                Thread.sleep(wait);
            }
        }
        lastRequest.put(host, Instant.now());
    }

    /** Nur http/https auf 80/443 und nur öffentliche Adressen. */
    static void check(URI uri) throws IOException {
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) {
            throw new BlockedException("Nur http und https: " + uri);
        }
        int port = uri.getPort();
        if (port != -1 && port != 80 && port != 443) {
            throw new BlockedException("Nur Standard-Ports: " + uri);
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new BlockedException("Ohne Host: " + uri);
        }
        for (InetAddress address : InetAddress.getAllByName(host)) {
            if (!isPublic(address)) {
                throw new BlockedException("Adresse im eigenen Netz: " + host);
            }
        }
    }

    static boolean isPublic(InetAddress a) {
        if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isSiteLocalAddress()
                || a.isMulticastAddress()) {
            return false;
        }
        byte[] b = a.getAddress();
        if (a instanceof Inet6Address) {
            return (b[0] & 0xfe) != 0xfc; // fc00::/7 (Unique Local)
        }
        int first = b[0] & 0xff;
        int second = b[1] & 0xff;
        return !(first == 100 && second >= 64 && second <= 127) // 100.64.0.0/10 (Carrier-NAT)
                && first != 0 && !(first == 198 && (second == 18 || second == 19)) && first < 224;
    }

    private static String pathOf(URI uri) {
        String path = uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
        return uri.getRawQuery() == null ? path : path + "?" + uri.getRawQuery();
    }

    // ---------------------------------------------------------------- robots.txt

    /** Regeln für „*“ bzw. unseren User-Agent: Disallow-Präfixe, längste passende Regel gewinnt (Allow vor Disallow). */
    record Robots(List<String> allow, List<String> disallow, Instant at) {
        boolean allows(String path) {
            String bestDisallow = disallow.stream().filter(path::startsWith).reduce("", (x, y) -> y.length() > x.length() ? y : x);
            String bestAllow = allow.stream().filter(path::startsWith).reduce("", (x, y) -> y.length() > x.length() ? y : x);
            return bestDisallow.isEmpty() || bestAllow.length() >= bestDisallow.length();
        }
    }

    private Robots robotsFor(URI uri) {
        String key = uri.getScheme() + "://" + uri.getHost();
        Robots cached = robots.get(key);
        if (cached != null && cached.at().plus(Duration.ofDays(1)).isAfter(Instant.now())) {
            return cached;
        }
        Robots parsed;
        try {
            URI robotsUri = URI.create(key + "/robots.txt");
            check(robotsUri);
            HttpResponse<InputStream> response = send(robotsUri);
            try (InputStream in = response.body()) {
                byte[] body = in.readNBytes(256 * 1024);
                parsed = response.statusCode() == 200 ? parse(new String(body, java.nio.charset.StandardCharsets.UTF_8)) : open();
            }
        } catch (Exception e) {
            parsed = open(); // keine robots.txt erreichbar: wie üblich als „erlaubt“ behandeln
        }
        robots.put(key, parsed);
        return parsed;
    }

    private static Robots open() {
        return new Robots(List.of(), List.of(), Instant.now());
    }

    static Robots parse(String text) {
        List<String> allow = new ArrayList<>();
        List<String> disallow = new ArrayList<>();
        boolean relevant = false;
        boolean inAgents = false;
        for (String raw : text.split("\\R")) {
            String line = raw.replaceAll("#.*", "").trim();
            int colon = line.indexOf(':');
            if (colon < 0) {
                continue;
            }
            String field = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String value = line.substring(colon + 1).trim();
            if (field.equals("user-agent")) {
                if (!inAgents) {
                    relevant = false;
                }
                inAgents = true;
                String agent = value.toLowerCase(Locale.ROOT);
                relevant |= agent.equals("*") || agent.startsWith("vacation-planner");
            } else {
                inAgents = false;
                if (relevant && field.equals("disallow") && !value.isEmpty()) {
                    disallow.add(value);
                } else if (relevant && field.equals("allow") && !value.isEmpty()) {
                    allow.add(value);
                }
            }
        }
        return new Robots(List.copyOf(allow), List.copyOf(disallow), Instant.now());
    }
}
