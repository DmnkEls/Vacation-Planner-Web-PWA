package com.dmnkels.vacationplanner.interfaces.rest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Einstellungen, die die App beim Start braucht, bevor jemand angemeldet ist (ADR-0027): Fehlerberichte an Sentry.
 * Ohne Anmeldung, weil Fehler beim Start sonst verloren gingen; der DSN ist für Browser ohnehin öffentlich gedacht.
 * Kommt aus dem Stack des Backends, damit die App ohne eigene Variable und ohne neues Image mitmeldet.
 */
@RestController
public class ClientConfigController {

    /** {@code sentryDsn} leer = keine Fehlerberichte. */
    public record ClientConfig(String sentryDsn, String environment, String release) {
    }

    private final ClientConfig config;

    public ClientConfigController(@Value("${app.frontend.sentry-dsn:${sentry.dsn:}}") String dsn,
                                  @Value("${sentry.environment:lokal}") String environment,
                                  @Value("${sentry.release:}") String release) {
        this.config = new ClientConfig(dsn == null || dsn.isBlank() ? null : dsn.trim(), environment,
                release == null || release.isBlank() ? null : release);
    }

    @GetMapping("/api/v1/client-config")
    public ClientConfig clientConfig() {
        return config;
    }
}
