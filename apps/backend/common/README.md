# common (Shared Kernel)

Geteilte Bausteine über alle Bounded Contexts hinweg. Bewusst **klein** gehalten:
keine Business-Logik, nur Verträge & Basisklassen.

## Pakete

| Paket | Inhalt |
|---|---|
| `common.domain` | `AggregateRoot` (sammelt Domain-Events), `DomainEvent` (Vertrag für Event-Records) |
| `common.events` | **`EventBus` (Port)** + `InMemoryEventBus` (Platzhalter, M1; NATS-Impl in M3) |
| `common.outbox` | `OutboxEntry`, `OutboxRepository` (Port, Skeleton für M3) |

## Wichtig

- Modulübergreifende Abhängigkeiten sind **nur über diese Ports** erlaubt (ArchUnit
  wird das in M13 erzwingen).
- Der `EventBus` ist absichtlich ein eigener Port, damit die NATS-Integration (M3)
  ohne Änderung der Aufrufer (`TripService` etc.) erfolgt → ADR-0003.

## Abhängigkeiten

Nur `spring-boot-starter` (Spring-Kontext für `@Component`). Kein JPA, kein Web.
