# common (Shared Kernel)

Geteilte Bausteine über alle Bounded Contexts hinweg. Bewusst **klein** gehalten:
keine Business-Logik, nur Verträge & Basisklassen.

## Pakete

| Paket | Inhalt |
|---|---|
| `common.domain` | `AggregateRoot` (sammelt Domain-Events), `DomainEvent` (Vertrag für Event-Records) |
| `common.events` | **`EventBus` (Port)**, `EventHandler` (Konsumenten-Port), `EventEnvelope` |
| `common.outbox` | `OutboxEntry`, `OutboxRepository` (Port) |

## Wichtig

- Modulübergreifende Abhängigkeiten sind **nur über diese Ports** erlaubt (ArchUnit
  wird das in M13 erzwingen).
- Der `EventBus` ist absichtlich ein eigener Port, damit die Zustellung ohne Änderung der
  Aufrufer (`TripService` etc.) austauschbar bleibt → ADR-0003, ADR-0014.

## Abhängigkeiten

Nur `spring-boot-starter` (Spring-Kontext für `@Component`). Kein JPA, kein Web.
