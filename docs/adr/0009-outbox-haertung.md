# 0009. Outbox härten

- **Status:** Vorgeschlagen
- **Datum:** 2026-11-26
- **Entscheider:** DmnkEls

## Kontext

Der Relay konnte bei Fehlern blockieren, bei mehreren Instanzen doppelt senden und unendlich wiederholen.

## Entscheidung

FOR UPDATE SKIP LOCKED, exponentieller Backoff, max-attempts (Default 20) mit dead-Flag, Event-ID als Nats-Msg-Id (Dedup im Stream).

## Konsequenzen

Zuverlässig bei mehreren Instanzen; tote Events brauchen manuelle Prüfung (Runbook messaging).
