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
| 0002 | Modularer Monolith statt Microservices | Vorgeschlagen |
| 0003 | NATS/JetStream als Event-Bus (statt Spring-Events) | Vorgeschlagen |
| 0004 | Collaboration: Teilen ohne Echtzeit (kein WebSocket/CRDT) | Vorgeschlagen |
| 0005 | Spring Boot 4 / Java 25 | Vorgeschlagen |

> ADRs 0002–0005 sind als Nächstes anzulegen (mit M1/M2).
