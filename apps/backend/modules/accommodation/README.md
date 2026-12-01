# accommodation (Bounded Context)

Unterkunfts-Optionen sammeln, vergleichen und auswählen (#19) – mit Unterbringung, Reihenfolge und Stationen
(#20). Siehe Changelogs `docs/changelog/unterkunftsoptionen.md` und `docs/changelog/unterkuenfte-der-reise.md`.

- `domain`: `AccommodationOption` (Name, Ort, Link, `OptionPrice`, Stornierfrist, Verpflegung, Notizen,
  `StayDetails`, Position, Status „im Blick / Favorit / verworfen / gebucht“), `StayDetails` (Check-in/Check-out
  mit Uhrzeit, Adresse, Buchungsreferenz, Kontakt; Regeln für Zeitraum und Überschneidung) und
  der Port `AccommodationOptionRepository`.
- `application`: `AccommodationService`; `TripDeletedHandler` räumt bei `TripDeleted` auf.
- `infrastructure`: JPA-Entity im Schema `accommodation`, Migrationen `V7xx`.
- `interfaces`: REST unter `/api/v1/trips/{tripId}/accommodation-options`.

Regeln:

- Lesen dürfen alle Teilnehmer, schreiben OWNER und EDITOR (geprüft über `TripAccess`). Jeder Aufruf nennt die
  `tripId` – eine Option einer anderen Reise gilt als nicht vorhanden.
- Preise in Fremdwährung brauchen einen erfassten Kurs (kein Kursabruf, ADR-0015). Verglichen wird immer in der
  Reiserwährung; Währung und Zeitraum der Reise kommen über den Port `TripFacts` aus `common`.
- Gebuchte Optionen brauchen einen Zeitraum im Reisezeitraum, der keine andere gebuchte Option überschneidet –
  mit Uhrzeit gerechnet. Optionen in der Auswahl dürfen überlappen.
- Jede Änderung sperrt zuerst die Zeile der Reise bis zum Commit (Port `TripWriteLock` aus `common`,
  `SELECT … FOR UPDATE`): Zwei parallele Anlagen bekommen die Positionen 1 und 2, zwei gleichzeitige Buchungen
  laufen nacheinander.
- Die Reihenfolge ist gespeichert (`position`, je Reise eindeutig) und wird als ganze Liste gesetzt
  (`PUT …/accommodation-options/order`).
- Gebuchte Optionen zählen über `TripBookingItems` als Unterkunft der Reise und lassen sich erst nach einem
  Statuswechsel löschen.
- Höchstens 50 Optionen je Reise.
- Jede Änderung sperrt zuerst die Zeile der Reise (Port `TripWriteLock`, `SELECT … FOR UPDATE`) bis zum Commit:
  Parallele Anfragen laufen nacheinander, statt eine Position doppelt zu vergeben oder zwei sich
  überschneidende Aufenthalte durchzulassen. Verstößt ein Commit trotzdem gegen einen Constraint, folgt 409.
- An- und Restzahlung einer Unterkunft haben hier keine Felder: Zahlungen sind Kostenpositionen mit Bezug zur
  Unterkunft im Budget (`budget`, ADR-0018) – so steht eine Anzahlung nur einmal in der Fristenliste.
- **Fristen:** `AccommodationDeadlines` implementiert den Port `TripDeadlines` (common) und meldet an die
  Fristenliste (#22, ADR-0019) – **nur gebuchte Optionen**: das Ende der kostenlosen Stornierung
  (`ACCOMMODATION_CANCELLATION`, `freeCancellationUntil`, mit Gesamtpreis) und den Check-in-Tag
  (`ACCOMMODATION_CHECKIN`, ohne Betrag). `referenceId` ist die Options-Id; Optionen in der Auswahl haben
  keine Termine. An- und Restzahlung melden hier keine Fristen (Review zu PR #56): Zahlungen sind
  Kostenpositionen im Budget und kommen über `BudgetDeadlines` – so steht eine Anzahlung nur einmal drin.
