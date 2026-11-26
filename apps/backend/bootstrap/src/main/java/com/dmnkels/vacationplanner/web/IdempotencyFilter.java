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
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Set;

/**
 * Macht Änderungen mit {@code Idempotency-Key} wiederholbar (ADR-0013): Clients, die offline erfasste
 * Änderungen später senden, wiederholen sie nach Netzfehlern ggf. – der Server führt jede Änderung
 * dann höchstens einmal aus.
 *
 * <ul>
 *   <li>Neuer Key: Request läuft normal. Scheitert er (HTTP ≥ 400 oder Exception), wird der Key wieder
 *       freigegeben, damit eine spätere Wiederholung möglich ist.
 *   <li>Bekannter Key: Antwort 409 mit Header {@code Idempotent-Replay: true}; der Client gilt die
 *       Änderung als bereits übernommen.
 * </ul>
 * Läuft nach der Security-Filterkette, d. h. nur für authentifizierte Anfragen.
 */
@Component
public class IdempotencyFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyFilter.class);
    static final String HEADER = "Idempotency-Key";
    private static final Set<String> METHODS = Set.of("POST", "PUT", "DELETE", "PATCH");

    private final JdbcClient jdbc;

    public IdempotencyFilter(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String key = request.getHeader(HEADER);
        return key == null || key.isBlank() || key.length() > 100 || !METHODS.contains(request.getMethod());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String key = request.getHeader(HEADER).trim();
        int inserted = jdbc.sql("INSERT INTO messaging.idempotency_keys (key) VALUES (:k) ON CONFLICT DO NOTHING")
                .param("k", key)
                .update();
        if (inserted == 0) {
            response.setHeader("Idempotent-Replay", "true");
            response.setStatus(HttpStatus.CONFLICT.value());
            response.setContentType("application/problem+json");
            response.getWriter().write("{\"title\":\"Bereits übernommen\",\"status\":409,"
                    + "\"detail\":\"Diese Änderung wurde schon verarbeitet.\"}");
            return;
        }
        boolean success = false;
        try {
            chain.doFilter(request, response);
            success = response.getStatus() < 400;
        } finally {
            if (!success) {
                jdbc.sql("DELETE FROM messaging.idempotency_keys WHERE key = :k").param("k", key).update();
            }
        }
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
