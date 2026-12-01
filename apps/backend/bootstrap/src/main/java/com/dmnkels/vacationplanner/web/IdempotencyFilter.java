package com.dmnkels.vacationplanner.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.IOException;
import java.security.Principal;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Macht Änderungen mit {@code Idempotency-Key} wiederholbar (ADR-0013, #74): Clients, die offline erfasste
 * Änderungen später senden, wiederholen sie nach Netzfehlern ggf. – der Server führt jede Änderung dann
 * höchstens einmal aus und liefert bei der Wiederholung <b>die ursprüngliche Antwort</b>.
 *
 * <ul>
 *   <li>Neuer Key: wird als {@code IN_PROGRESS} belegt, die Anfrage läuft normal. Gelingt sie (HTTP &lt; 400), werden
 *       Status und Body gespeichert ({@code DONE}). Scheitert sie (HTTP ≥ 400 oder Exception), wird der Key wieder
 *       freigegeben, damit eine spätere Wiederholung möglich ist.
 *   <li>Key mit {@code DONE}: gespeicherte Antwort mit Header {@code Idempotent-Replay: true}. So erfährt der Client
 *       z. B. die vom Server vergebene ID, auch wenn die erste Antwort unterwegs verloren ging.
 *   <li>Key mit {@code IN_PROGRESS}: die erste Anfrage läuft noch. Antwort 409 mit {@code Retry-After} und
 *       <i>ohne</i> Replay-Header – der Client versucht es später erneut, statt die Änderung als erledigt zu werten.
 *       Hängt ein Key länger als {@link #STALE_SECONDS} (z. B. Absturz mitten in der Anfrage), übernimmt ihn die
 *       nächste Wiederholung.
 *   <li>Derselbe Key für eine andere Anfrage (anderer Nutzer, andere Methode oder anderer Pfad): 422.
 * </ul>
 * Läuft nach der Security-Filterkette, d. h. nur für authentifizierte Anfragen.
 */
@Component
public class IdempotencyFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyFilter.class);
    static final String HEADER = "Idempotency-Key";
    static final String REPLAY_HEADER = "Idempotent-Replay";
    private static final Set<String> METHODS = Set.of("POST", "PUT", "DELETE", "PATCH");
    /** Größere Antworten speichern wir nicht (Wiederholung liefert dann nur den Status). */
    static final int MAX_STORED_BODY = 256 * 1024;
    /** Nach dieser Zeit gilt ein {@code IN_PROGRESS}-Key als verwaist. */
    static final int STALE_SECONDS = 120;
    static final int RETRY_AFTER_SECONDS = 2;

    private final JdbcClient jdbc;

    public IdempotencyFilter(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String key = request.getHeader(HEADER);
        return key == null || key.isBlank() || key.length() > 100 || !METHODS.contains(request.getMethod());
    }

    private record Stored(String owner, String method, String path, String state, Integer status,
                          String contentType, byte[] body) {
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String key = request.getHeader(HEADER).trim();
        String owner = Optional.ofNullable(SecurityContextHolder.getContext().getAuthentication())
                .map(Authentication::getName)
                .or(() -> Optional.ofNullable(request.getUserPrincipal()).map(Principal::getName))
                .orElse("");
        String method = request.getMethod();
        String path = truncate(request.getRequestURI(), 500);

        if (!claim(key, owner, method, path)) {
            Optional<Stored> stored = load(key);
            if (stored.isEmpty()) {
                // In der Zwischenzeit freigegeben (erste Anfrage gescheitert): neu versuchen
                if (!claim(key, owner, method, path)) {
                    inProgress(response);
                    return;
                }
            } else {
                Stored s = stored.get();
                if (s.owner() != null && !(s.owner().equals(owner) && s.method().equals(method) && s.path().equals(path))) {
                    problem(response, 422, "Idempotency-Key bereits vergeben",
                            "Dieser Idempotency-Key gehört zu einer anderen Anfrage.");
                    return;
                }
                if ("IN_PROGRESS".equals(s.state())) {
                    if (!takeOverStale(key)) {
                        inProgress(response);
                        return;
                    }
                } else {
                    replay(response, s);
                    return;
                }
            }
        }

        ContentCachingResponseWrapper wrapper = new ContentCachingResponseWrapper(response);
        boolean success = false;
        try {
            chain.doFilter(request, wrapper);
            success = wrapper.getStatus() < 400;
            if (success) {
                byte[] body = wrapper.getContentAsByteArray();
                jdbc.sql("""
                                UPDATE messaging.idempotency_keys
                                   SET state = 'DONE', status = :status, content_type = :ct, response_body = :body
                                 WHERE key = :k
                                """)
                        .param("status", wrapper.getStatus())
                        .param("ct", Objects.requireNonNullElse(wrapper.getContentType(), ""))
                        .param("body", body.length <= MAX_STORED_BODY ? body : new byte[0])
                        .param("k", key)
                        .update();
            }
        } finally {
            if (!success) {
                jdbc.sql("DELETE FROM messaging.idempotency_keys WHERE key = :k").param("k", key).update();
            }
            wrapper.copyBodyToResponse();
        }
    }

    /** Belegt den Key für diese Anfrage; false, wenn er schon existiert. */
    private boolean claim(String key, String owner, String method, String path) {
        return jdbc.sql("""
                        INSERT INTO messaging.idempotency_keys (key, owner, method, path, state)
                        VALUES (:k, :o, :m, :p, 'IN_PROGRESS') ON CONFLICT DO NOTHING
                        """)
                .param("k", key).param("o", owner).param("m", method).param("p", path)
                .update() == 1;
    }

    /** Übernimmt einen verwaisten IN_PROGRESS-Key (atomar: nur eine Wiederholung gewinnt). */
    private boolean takeOverStale(String key) {
        int n = jdbc.sql("""
                        UPDATE messaging.idempotency_keys SET created_at = now()
                         WHERE key = :k AND state = 'IN_PROGRESS'
                           AND created_at < now() - make_interval(secs => :stale)
                        """)
                .param("k", key).param("stale", STALE_SECONDS)
                .update();
        if (n == 1) {
            log.warn("[IDEMPOTENCY] verwaister Key übernommen: {}", key);
        }
        return n == 1;
    }

    private Optional<Stored> load(String key) {
        return jdbc.sql("""
                        SELECT owner, method, path, state, status, content_type, response_body
                          FROM messaging.idempotency_keys WHERE key = :k
                        """)
                .param("k", key)
                .query((rs, i) -> new Stored(rs.getString("owner"), rs.getString("method"), rs.getString("path"),
                        rs.getString("state"), (Integer) rs.getObject("status"), rs.getString("content_type"),
                        rs.getBytes("response_body")))
                .optional();
    }

    private static void replay(HttpServletResponse response, Stored s) throws IOException {
        response.setHeader(REPLAY_HEADER, "true");
        if (s.status() == null) {
            // Key aus der Zeit vor V204: keine Antwort gespeichert – Verhalten wie bisher
            problem(response, HttpStatus.CONFLICT.value(), "Bereits übernommen", "Diese Änderung wurde schon verarbeitet.");
            return;
        }
        response.setStatus(s.status());
        if (s.body() != null && s.body().length > 0) {
            response.setContentType(s.contentType() == null || s.contentType().isBlank() ? "application/json" : s.contentType());
            response.setContentLength(s.body().length);
            response.getOutputStream().write(s.body());
        }
    }

    private static void inProgress(HttpServletResponse response) throws IOException {
        response.setHeader("Retry-After", String.valueOf(RETRY_AFTER_SECONDS));
        problem(response, HttpStatus.CONFLICT.value(), "Wird gerade verarbeitet",
                "Diese Änderung wird gerade verarbeitet. Bitte gleich erneut senden.");
    }

    private static void problem(HttpServletResponse response, int status, String title, String detail) throws IOException {
        response.setStatus(status);
        response.setContentType("application/problem+json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write("{\"title\":\"" + title + "\",\"status\":" + status + ",\"detail\":\"" + detail + "\"}");
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }

    /** Alte Keys räumen wir nach 7 Tagen auf (Clients wiederholen nicht über Wochen). */
    @Scheduled(cron = "0 17 3 * * *")
    void purge() {
        int n = jdbc.sql("DELETE FROM messaging.idempotency_keys WHERE created_at < now() - interval '7 days'").update();
        if (n > 0) {
            log.info("[IDEMPOTENCY] {} alte Keys entfernt", n);
        }
    }
}
