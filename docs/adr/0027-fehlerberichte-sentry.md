# 0027. Fehlerberichte mit Sentry

- **Status:** Vorgeschlagen
- **Datum:** 2026-11-27
- **Entscheider:** DmnkEls

## Kontext

Metriken, Logs und Traces laufen über Prometheus, Loki und Tempo. Damit sieht man, *dass* etwas
schiefgeht, aber ein einzelner Fehler muss in den Logs gesucht werden: ohne Gruppierung gleicher
Fehler, ohne Zählung, ohne Hinweis, wenn ein behobener Fehler mit einer neuen Version wiederkommt.
Auf dem NAS schaut niemand laufend in Grafana. Fehler sollen sich deshalb selbst melden.

## Entscheidung

Das Backend meldet unbehandelte Fehler (HTTP 500) und Log-Einträge ab ERROR an **Sentry**
(`sentry-spring-boot-4-starter`, EU-Region).

- Aktiv nur mit `SENTRY_DSN` (NAS- und LAN-Stack); lokal, in Tests und in der CI ist Sentry aus.
- `SENTRY_ENVIRONMENT` trennt `nas`, `lan` und `lokal`.
- `SENTRY_RELEASE` trägt die laufende Version: `publish-images.yml` gibt den Commit-SHA als
  Build-Argument an das Backend-Image, das Dockerfile setzt es als Umgebungsvariable – nur so
  erkennt Sentry, dass ein gemeldeter Fehler mit einer neuen Version wiederkommt.
- Keine Nutzerdaten: `send-default-pii: false`, kein Request-Body. Erwartete Fehler, die der
  `GlobalExceptionHandler` als ProblemDetail beantwortet (ADR-0011), werden nicht gemeldet.
- Tracing bleibt bei OpenTelemetry/Tempo; Sentry ist nur für Fehler da.
- Das Frontend meldet mit `@sentry/vue` (gleiche Regeln). Den Schlüssel holt die App beim Start ohne Anmeldung
  von `/api/v1/client-config` – aus `FRONTEND_SENTRY_DSN`, sonst `SENTRY_DSN` des Backends –, also ohne Build-Argument
  und ohne neues Image. Das SDK wird nur mit Schlüssel nachgeladen; gemeldet werden Abstürze in der App und Antworten
  des Servers ab 500 (IDs in Pfaden ersetzt, keine Eingaben, keine Nutzerdaten).

## Alternativen (betrachtet)

| Option | Pro | Contra |
|---|---|---|
| **Sentry SaaS (gewählt)** | Gruppierung, Zählung, Regressionen, Benachrichtigung; kostenlos für eine Person (5.000 Fehler/Monat); EU-Region | externer Dienst |
| GlitchTip auf dem NAS | Daten bleiben im Haus, Sentry-SDK-kompatibel | noch ein Container mit Datenbank, eigener Betrieb |
| Nur Loki mit Alerts | keine neue Abhängigkeit | keine Gruppierung und kein Regressions-Hinweis, Alert-Regeln von Hand |

Wegen der SDK-Kompatibilität ist ein späterer Wechsel zu GlitchTip oder Better Stack nur eine
andere `SENTRY_DSN`.

## Konsequenzen

- **Positiv:** Fehler auf dem NAS fallen auf, ohne dass jemand Logs liest; ein Fehler ist mit
  Stacktrace, Häufigkeit und Version an einer Stelle.
- **Negativ:** eine Abhängigkeit mehr im Backend; Fehlerdaten verlassen das NAS (nur technische
  Daten, EU-Region).
- **Neutral:** Ohne `SENTRY_DSN` verhält sich das Backend wie bisher.
