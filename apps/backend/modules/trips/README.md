# trips (Bounded Context)

Verwaltet einen **Urlaub** (Trip): Zeitraum, Ziel, Status, Währung, Organisator und
**Zahlungsbedingungen** (Anzahlung/Restzahlung) als Wertobjekt.

## Aggregat `Trip`

- Status: `DRAFT` → (publish) → `PUBLISHED`.
- Invarianten: `endDate` ≥ `startDate`; veröffentlichte Trips sind nicht mehr
  editierbar; erneutes Publish nicht erlaubt.
- Sammelt Events `TripCreated`, `TripPublished` (via `AggregateRoot`).

## Schichten (Ports & Adapters)

| Schicht | Typisches Element |
|---|---|
| `domain` | `Trip`, `TripStatus`, `PaymentTerms`, `TripRepository` (Port), `event/*` |
| `application` | `TripService` (Use-Cases), `CreateTripCommand`, `UpdateTripCommand`, `TripNotFoundException` |
| `infrastructure.persistence` | `TripEntity` (`@Table schema=trips`), `PaymentTermsEmbeddable`, `TripJpaRepository`, `TripRepositoryImpl` (Adapter) |
| `interfaces.rest` | `TripController` (`/api/v1/trips`), DTO-Records, `TripDtoMapper` (MapStruct) |

## REST (M1, ungeschützt — Auth kommt M2)

| Methode | Pfad | Zweck |
|---|---|---|
| POST | `/api/v1/trips` | Trip anlegen (201 + Location) |
| GET | `/api/v1/trips` | alle auflisten |
| GET | `/api/v1/trips/{id}` | einzelner (404 bei fremder ID) |
| PUT | `/api/v1/trips/{id}` | aktualisieren (+ PaymentTerms) |
| POST | `/api/v1/trips/{id}/publish` | veröffentlichen |
| DELETE | `/api/v1/trips/{id}` | löschen (204) |

## Persistenz

- Eigenes Schema `trips` (schema-per-module).
- Flyway-Migration: `db/migration/trips/V1__init_trips.sql`.
- Hibernate `ddl-auto=validate` (Schema gehört Flyway, nicht Hibernate).

## Events

`TripCreated` / `TripPublished` werden vom `TripService` nach dem Speichern gepullt und
über den `EventBus` veröffentlicht (Outbox, Zustellung prozessintern – ADR-0014).
