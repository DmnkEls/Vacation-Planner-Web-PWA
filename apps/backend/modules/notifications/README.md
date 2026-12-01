# notifications (Bounded Context)

Reagiert auf Domain-Events (Outbox, zugestellt vom Relay – ADR-0014) und erzeugt Benachrichtigungen.

- `NotificationsEventHandler` empfängt alle Events und protokolliert jedes (Durable Inbox, ADR-0010).
- `DeadlineReminderHandler` (seit #22) reagiert auf `DeadlineReminderDue` aus dem Modul `deadlines` (das Modul
  selbst ist hier nicht importiert – gelesen wird der JSON-Payload der Outbox) und legt über `NotificationService`
  **einen Eintrag je ausgelöster Erinnerung** an (Schema `notifications`, `V1201__init_notifications.sql`,
  `eventId` eindeutig): Art `DEADLINE_REMINDER`, fertiger Titel („Morgen fällig: …“ / „In n Tagen: …“), Text
  mit Datum und Betrag, Fristdatum. Der Eintrag geht danach an `PushDispatcher`.
- `GET /api/v1/trips/{tripId}/notifications` – Einträge der Reise, für alle Teilnehmer mit Blickrecht.
- **Web Push (seit #28, ADR-0024):** `PushDispatcher` stellt einen Eintrag nach dem Commit außerhalb des
  Event-Relays auf einer virtuellen Thread-Aufgabe zu; `PushService` liest die Teilnehmer der Reise (Port
  `TripAccess`), lässt die mit ausgeschaltetem Schalter aus und sendet an jedes Gerät – genau einmal je Eintrag und
  Endpunkt (`push_deliveries`). `WebPushGateway` verschlüsselt nach RFC 8291 (`WebPushEncryptor`) und signiert nach
  RFC 8292 (`VapidSigner`, Schlüssel aus `push_keys`, beim ersten Zugriff erzeugt). Fehler eines Geräts bleiben bei
  diesem Gerät; 404/410 meldet die Anmeldung ab.
  - `GET /api/v1/push/key`, `PUT|GET|DELETE /api/v1/push/subscriptions`, `POST /api/v1/push/test` – alles je
    angemeldetem Nutzer (`PushController`).
  - `GET|PUT /api/v1/trips/{tripId}/notifications/settings` – Schalter je Reise und Teilnehmer, alle mit Blickrecht
    (`NotificationSettingsController`).
  - Schema `notifications`, `V1202__init_push.sql`: `push_subscriptions`, `push_deliveries`, `push_settings`,
    `push_keys`. Konfiguration `app.notifications.push.*` (subject, ttl-seconds, allow-insecure-endpoints).
- **Später:** In-App-Anzeige der Einträge und E-Mail (Mailpit/SMTP) auf demselben Eintrag. Siehe Hauptplan Sektion 6.
