# Unterkünfte der Reise: Zeitraum, Reihenfolge und Stationen (#20)

Bisher war eine Unterkunfts-Option (#19) ein Angebot mit Preis. Jetzt bekommt sie eine **Unterbringung**:
Check-in und Check-out mit Uhrzeit, Adresse, Buchungsreferenz und Kontakt. Eine Reise
kann aus mehreren Unterkünften bestehen – ein Hotel für alles oder täglich ein anderes – und die Folge bleibt
gespeichert. Neu ist die Übersicht **Stationen**: welche gebuchte Unterkunft je Nacht gilt und wo noch eine fehlt.

- **Unterbringung je Option:** `stay` in `POST`/`PUT /api/v1/trips/{tripId}/accommodation-options` mit den optionalen
  Feldern `checkInDate`, `checkInTime`, `checkOutDate`, `checkOutTime`, `address`, `bookingReference`,
  `contactName`, `contactPhone`, `contactEmail`. Uhrzeiten im Format `HH:mm` (sonst 400: „Die Check-in-Uhrzeit im Format HH:mm angeben,
  z. B. 15:00.“). Check-in und Check-out gehören zusammen (422: „Check-in und Check-out gehören zusammen – trag
  beide Daten ein.“), der Check-out liegt nach dem Check-in (422: „Der Check-out muss nach dem Check-in liegen.“).
- **Keine Zahlungsfelder an der Unterkunft:** An- und Restzahlung werden nur im Budget gepflegt – als
  Kostenposition mit Bezug zur Unterkunft und Zahlungen darauf (#26). Erfasste man sie zusätzlich hier, stünde
  dieselbe Anzahlung in der Fristenliste (#22) zweimal.
- **Kein Wettlauf bei parallelen Änderungen:** Jede Änderung sperrt zuerst die Zeile der Reise bis zum Commit
  (Port `TripWriteLock`, `SELECT … FOR UPDATE`). Zwei parallele Anlagen bekommen damit die Positionen 1 und 2
  statt beide 1; zwei gleichzeitige Buchungen mit überschneidendem Zeitraum laufen nacheinander und die zweite
  bekommt die 422-Meldung. Läuft trotzdem etwas schief, antwortet der Server mit 409 statt 500.
- **Plausibilität erst bei „gebucht“:** Optionen in der Auswahl dürfen sich zeitlich überschneiden – man weiß ja
  noch nicht, welche es wird. Eine gebuchte Unterkunft braucht einen Zeitraum (422: „Gebuchte Unterkünfte brauchen
  Check-in und Check-out – sonst ist nicht klar, welche Unterkunft wann gilt.“), der im Reisezeitraum liegt, sobald
  die Reise einen hat (422 mit dem Reisezeitraum in der Meldung), und darf sich mit keiner anderen gebuchten
  überschneiden (422: „Der Zeitraum überschneidet sich mit der gebuchten Unterkunft „…“ – eine Nacht wohnt man nur an
  einem Ort.“). Gezählt wird mit Uhrzeit: Check-out 11 Uhr und Check-in 15 Uhr am selben Tag ist kein Konflikt, ohne
  Uhrzeit gilt Tagesbeginn. Dieselben Regeln gelten beim Ändern einer gebuchten Option.
- **Reihenfolge:** Jede Option hat eine `position`; neue kommen ans Ende, `GET` liefert die gespeicherte Folge.
  Umsortieren mit `PUT /api/v1/trips/{tripId}/accommodation-options/order` und `{ "optionIds": ["…", "…"] }` (204) –
  die Liste muss genau die Unterkünfte der Reise enthalten (422: „Die Reihenfolge muss genau die Unterkünfte der
  Reise enthalten – die Ansicht ist veraltet, bitte neu laden.“). Schreiben dürfen OWNER und EDITOR.
- **Stationen im Frontend:** Steht unter der Optionskarte, sobald eine gebuchte Option einen Zeitraum hat: pro
  zusammenhängendem Abschnitt Name, Zeitraum und Nächte; Lücken heißen „Ohne Unterkunft – unterwegs oder noch
  offen“, mit der Rückreise als Enddatum. Das sortierbare „Reihenfolge“ zeigt die gespeicherte Folge mit
  *Höher*/*Tiefer* je Option; die Schaltflächen gibt es nur in dieser Sortierung, weil sie sonst nicht
  nachvollziebar wäre, was verschoben wird. Formular und Detail haben den Abschnitt *Unterbringung* (Zeitraum,
  Adresse, Buchungsreferenz, Kontakt); die Vergleichstabelle zeigt den Zeitraum je Option.
- **Port `TripFacts` statt `TripCurrencies`:** Andere Module fragen über `common` jetzt Währung *und* Zeitraum
  einer Reise ab (`TripFact`), implementiert durch `trips` (`TripFactProvider`). Ohne Reise gilt EUR ohne Zeitraum.
- **Datenbank:** `V702` ergänzt die Unterbringungs-Felder und `position`; die Position ist je Reise eindeutig
  (aufgeschoben geprüft, damit Umsortieren in einer Transaktion möglich ist). Check-Constraints für den
  Zeitraum und die eindeutige Position sind die zweite Verteidigungslinie hinter dem Service.

Nicht in diesem Schritt: Stornofristen als **Fristen im Kalender** (#22), An- und Restzahlung im Budget
(#26) sowie der Einstieg „Wetter hier“ / „Restaurants hier“ (#24, #25).

**Frontend-Regeln:** `src/lib/accommodation.ts` kennt Zeitraum-Überschneidung, Tagesabdeckung, Stationen und die
Prüfung `checkedStay` mit denselben Meldungen wie das Backend; das Formular prüft vor dem Request, der Server nach.
Die Mock-API spiegelt Reihenfolge, `/order` und die Regeln für gebuchte Unterkünfte.

**Getestet:** `StayDetailsTest`, `AccommodationOptionTest`, `AccommodationServiceTest`; `TripsFlowIT` legt eine
Reise mit gebuchter Unterkunft an, prüft die 422-Fälle (ohne Daten, außerhalb des Reisezeitraums, Überschneidung),
das Umsortieren und die gespeicherte Folge; zwei Transaktionen auf derselben Reise warten nacheinander auf die
Schreibsperre. Frontend: vitest für Regeln und Mock; Playwright-Prüfung gegen die
Mock-API (Stationen, Reihenfolge, Formular, Buchen); axe ohne Verstöße gegen WCAG 2.1 AA.
