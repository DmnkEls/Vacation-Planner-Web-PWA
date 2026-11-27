# accommodation (Bounded Context)

Unterkunfts-Optionen sammeln, vergleichen und auswählen (#19). Siehe Changelog
`docs/changelog/unterkunftsoptionen.md`.

- `domain`: `AccommodationOption` (Name, Ort, Link, `OptionPrice`, Stornierfrist, Verpflegung, Notizen, Status
  „im Blick / Favorit / verworfen / gebucht“) und der Port `AccommodationOptionRepository`.
- `application`: `AccommodationService`; `TripDeletedHandler` räumt bei `TripDeleted` auf.
- `infrastructure`: JPA-Entity im Schema `accommodation`, Migrationen `V7xx`.
- `interfaces`: REST unter `/api/v1/trips/{tripId}/accommodation-options`.

Regeln:

- Lesen dürfen alle Teilnehmer, schreiben OWNER und EDITOR (geprüft über `TripAccess`). Jeder Aufruf nennt die
  `tripId` – eine Option einer anderen Reise gilt als nicht vorhanden.
- Preise in Fremdwährung brauchen einen erfassten Kurs (kein Kursabruf, ADR-0015). Verglichen wird immer in der
  Reiserwährung (`TripCurrencies`, Port in `common`).
- Gebuchte Optionen zählen über `TripBookingItems` als Unterkunft der Reise und lassen sich erst nach einem
  Statuswechsel löschen.
- Höchstens 50 Optionen je Reise.
