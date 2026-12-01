# notifications (Bounded Context)

Reagiert auf Domain-Events (Outbox, zugestellt vom Relay – ADR-0014) und erzeugt Benachrichtigungen.

- `NotificationsEventHandler` empfängt alle Events und protokolliert jedes (Durable Inbox, ADR-0010).
- `DeadlineReminderHandler` (seit #22) reagiert auf `DeadlineReminderDue` aus dem Modul `deadlines` (das Modul
  selbst ist hier nicht importiert – gelesen wird der JSON-Payload der Outbox) und legt über `NotificationService`
  **einen Eintrag je ausgelöster Erinnerung** an (Schema `notifications`, `V1201__init_notifications.sql`,
  `eventId` eindeutig): Art `DEADLINE_REMINDER`, fertiger Titel („Morgen fällig: …“ / „In n Tagen: …“), Text
  mit Datum und Betrag, Fristdatum. Die Zustellung (In-App-Anzeige, Web-Push) folgt mit #28.
- `GET /api/v1/trips/{tripId}/notifications` – Einträge der Reise, für alle Teilnehmer mit Blickrecht.
- **Später:** Umwandlung in In-App-, E-Mail- (Mailpit/SMTP) und Web-Push-Notifications (VAPID). Siehe
  Hauptplan Sektion 6.
