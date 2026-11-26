# notifications (Bounded Context)

Reagiert auf Domain-Events (Outbox, zugestellt vom Relay – ADR-0014) und erzeugt Benachrichtigungen.

- **Heute:** `NotificationsEventHandler` empfängt alle Events und protokolliert jedes.
- **Später:** Umwandlung in In-App-, E-Mail- (Mailpit/SMTP) und Web-Push-Notifications
  (VAPID). Siehe Hauptplan Sektion 6.
