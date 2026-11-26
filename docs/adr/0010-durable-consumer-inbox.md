# 0010. Durable Consumer und Inbox

- **Status:** Vorgeschlagen
- **Datum:** 2026-11-26
- **Entscheider:** DmnkEls

## Kontext

Core-NATS-Subscriber verlieren Events bei Ausfall; Zustellung ist at-least-once.

## Entscheidung

Pro EventHandler ein Durable JetStream Consumer mit explizitem Ack und maxDeliver; Idempotenz über Tabelle messaging.processed_events in der Handler-Transaktion. Stream auf File-Storage.

## Konsequenzen

Verpasste Events werden nachgeliefert; Stream-Storage-Wechsel erfordert einmaliges Löschen des Streams.
