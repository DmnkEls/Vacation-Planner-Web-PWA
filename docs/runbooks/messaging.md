# Runbook: Messaging (Outbox, Zustellung, Inbox)

Events werden transaktional in die Outbox geschrieben und vom `OutboxRelay` prozessintern an die
Handler zugestellt (ADR-0014). Einen Broker gibt es nicht.

## Ablauf

1. Der Service speichert Änderung und Event in einer Transaktion (`messaging.outbox_events`).
2. Der `OutboxRelay` (Standard alle 2 s, `app.outbox.poll-interval-ms`) sperrt fällige Einträge
   (`FOR UPDATE SKIP LOCKED`), ruft je Handler diesen in einer eigenen Transaktion auf und markiert
   den Eintrag erst dann als `published`.
3. `messaging.processed_events` (Inbox) sorgt dafür, dass ein Event pro Konsument nur einmal wirkt.

Schlägt ein Handler fehl, bleibt der Eintrag offen und wird mit Backoff (bis 5 Minuten) erneut
zugestellt; nach `app.outbox.max-attempts` (Standard 20) ist er `dead`. Handler, die schon
erfolgreich waren, überspringen ihn über die Inbox.

## Dead Letters (Outbox)

```sql
SELECT id, type, attempts, last_error FROM messaging.outbox_events WHERE dead;
-- nach Behebung der Ursache erneut versuchen:
UPDATE messaging.outbox_events SET dead = FALSE, attempts = 0, next_attempt_at = now() WHERE id = '<id>';
```

Den fehlgeschlagenen Konsumenten nennt das Log:
`[EVENTS] <Konsument>: Verarbeitung von <Event-ID> (<Typ>) fehlgeschlagen`.

## Inbox

Alte Einträge (> 30 Tage) können gelöscht werden:

```sql
DELETE FROM messaging.processed_events WHERE processed_at < now() - interval '30 days';
```

## Umstieg von NATS

Bereits zugestellte Events stehen mit `published = TRUE` in der Outbox, offene werden prozessintern
zugestellt. Der Container `nats` und das Volume `nats-data` können entfernt werden.
