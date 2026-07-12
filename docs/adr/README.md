# Architecture Decision Records (ADRs)

ADRs dokumentieren **warum** eine Architektur-Entscheidung getroffen wurde — nicht nur
*was*. Sie sind das wichtigste Handwerkszeug eines Architekten und leben direkt im Repo.

- Nummerierung fortlaufend (`NNNN-titel.md`).
- Status: `Vorgeschlagen` → `Angenommen` → ggf. `Veraltet` / `Ersetzt durch …`.
- Neu: [`0000-template.md`](0000-template.md) kopieren und ausfüllen.

## Index

| # | Titel | Status |
|---|---|---|
| [0001](0001-record-architecture-decisions.md) | ADRs als Praxis einführen | Angenommen |
| [0002](0002-modular-monolith.md) | Modularer Monolith statt Microservices | Angenommen |
| [0003](0003-event-bus-port.md) | Event-Bus als Port (NATS-Impl **umgesetzt in M3**) | Angenommen |
| 0004 | Collaboration: Teilen ohne Echtzeit (kein WebSocket/CRDT) | Vorgeschlagen (mit M4) |
| [0005](0005-spring-boot-4-java-25.md) | Spring Boot 4.1 / Java 25 | Angenommen |
| [0006](0006-keycloak-oidc-resource-server.md) | Auth: Keycloak (OIDC) als OAuth2 Resource Server | Angenommen |
