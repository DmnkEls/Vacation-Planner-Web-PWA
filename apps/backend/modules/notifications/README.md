# notifications (Bounded Context)

Reagiert auf Domain-Events (via NATS) und erzeugt Benachrichtigungen.

- **M3:** `NotificationsNatsSubscriber` abonniert `vacation.>` (Core-Dispatcher) und
  protokolliert jedes Event.
- **Später:** Umwandlung in In-App-, E-Mail- (Mailpit/SMTP) und Web-Push-Notifications
  (VAPID). Siehe Hauptplan Sektion 6.
