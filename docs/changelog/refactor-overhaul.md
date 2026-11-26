# Refactor „overhaul"

- Zugriffsschutz pro Trip (TripAccess, ADR-0007), Owner synchron (ADR-0008)
- Outbox gehärtet, Durable Consumer + Inbox (ADR-0009/0010)
- ProblemDetail-Fehler (ADR-0011), centgenaue Kosten (ADR-0012)
- Migrationen V102, V202, V302, V502
- Security: CORS per Property, optionale Issuer-Prüfung, Health-Details aus, Prometheus
**Hinweis:** Dieser Stand wurde ohne Build/Tests erstellt (kein Netz in der Umgebung) und muss lokal mit `mvn verify` geprüft werden.
