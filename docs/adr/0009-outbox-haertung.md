# 0009. Outbox härten

- **Status:** Vorgeschlagen
- **Datum:** 2026-11-26
- **Entscheider:** DmnkEls
- **Hinweis:** Der Transport läuft seit ADR-0014 prozessintern; Outbox (0009) und Inbox (0010)
  gelten unverändert.

## Kontext

Der Relay konnte bei Fehlern blockieren, bei mehreren Instanzen doppelt senden und unendlich wiederholen.

## Entscheidung

FOR UPDATE SKIP LOCKED, exponentieller Backoff, max-attempts (Default 20) mit dead-Flag, Event-ID als Nats-Msg-Id (Dedup im Stream).

## Konsequenzen

Zuverlässig bei mehreren Instanzen; tote Events brauchen manuelle Prüfung (Runbook messaging).
