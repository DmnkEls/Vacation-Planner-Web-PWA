# Runbook: Messaging (Outbox, NATS, Consumer)

## Stream auf File-Storage umstellen (einmalig)
Der Storage-Typ eines JetStream-Streams ist unveränderlich. Existiert noch ein alter Stream `VACATION` mit Memory-Storage, loggt das Backend beim Start eine Warnung. Dann einmal löschen und neu starten:

```bash
nats stream rm VACATION   # Backend legt ihn beim Start neu an
```
Nicht publizierte Events bleiben in der Outbox und werden danach gesendet.

## Dead Letters (Outbox)
```sql
SELECT id, type, attempts, last_error FROM messaging.outbox_events WHERE dead;
-- nach Behebung der Ursache erneut versuchen:
UPDATE messaging.outbox_events SET dead = FALSE, attempts = 0, next_attempt_at = now() WHERE id = '<id>';
```

## Inbox
`messaging.processed_events` verhindert doppelte Verarbeitung pro Konsument. Alte Einträge (> 30 Tage) können gelöscht werden.
