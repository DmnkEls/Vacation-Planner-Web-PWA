# An- und Abreise sowie Wegstrecken erfassen (#21)

Eine Reise hat jetzt einen Bereich *Strecken*: alles, was von A nach B führt – **Auto, Zug, Flugzeug oder
Schiff** – mit Start, Ziel, Abfahrts- und Ankunftszeit, Nummer, Buchungsreferenz, Sitz, Gepäck, Kosten und Link
zur Buchung. Ein Flughafen wird am **IATA-Code erkannt** („ham“ wird zu Hamburg Helmut Schmidt Airport,
Hamburg), ein Code, den das Verzeichnis nicht kennt, bleibt frei erfassbar. Die Strecken stehen nach Tagen
sortiert in drei Ansichten: *Anreise*, *Unterwegs* und *Abreise*.

- **Anlegen, ändern, löschen:** `POST /api/v1/trips/{tripId}/routes`, `PUT …/routes/{routeId}`, `DELETE
  …/routes/{routeId}` (204). Lesen dürfen alle Mitreisenden, schreiben OWNER und EDITOR. Höchstens 100 Strecken
  je Reise (409). Die Strecke einer anderen Reise gilt als nicht vorhanden (404).
- **Flughafen-Verzeichnis:** Ist der Code im Verzeichnis, liefert die Antwort Name, Stadt und Koordinaten dazu
  (`resolved: true`). Unbekannte Codes bleiben mit frei eingetragenem Namen und Stadt erhalten
  (`resolved: false`). `GET /api/v1/airports/{code}` löst einen Code direkt auf (hinter Login). Nur Flüge
  brauchen Codes – und für Abflug und Ankunft verschiedene; alles andere braucht einen Namen (Adresse,
  Bahnhof, Hafen).
- **Zeiten als Ortszeit:** Abfahrt und Ankunft werden als Wanduhrzeit mit festem Zeitversatz gespeichert –
  „09:35 Uhr in Hamburg“ bleibt 09:35, egal wer liest. `departureDay` und `arrivalDay` sind die Kalendertage
  am jeweiligen Ort: Ein Flug, der am Ankunftsort nach Mitternacht landet, gehört dort zum nächsten Tag, und
  jede Strecke steht im Tagesplan an ihrem Abfahrts- und an ihrem Ankunftstag (`?on=`). Über die Datumsgrenze
  liegt der Ankunftstag vor dem Abfahrtstag – beide zählen. Ankunft vor Abfahrt wird abgelehnt (422, zusätzlich
  als Check in der Datenbank). Beim Einlesen bleibt die Zone der Angabe erhalten – sonst hätte Jackson jede
  Zeit nach UTC umgerechnet und die Ansicht hätte 07:30 statt 09:30 Uhr gezeigt. *Nachtrag nach dem Review von
  PR #44 (30.11.):* Zuvor zählte der Ankunftstag in der Zeitzone der Abfahrt, ein Flug Frankfurt → Tokio stand
  nur am Abfahrtstag.
- **Kosten:** Betrag in der erfassten Währung, mit Kurs zur Reiserwährung für Fremdwährung. Es wird kein Kurs
  abgerufen (ADR-0015); fehlt er, kommt 422 („Für Kosten in USD fehlt der Kurs: 1 USD = ? EUR.“). Für die
  Reiserwährung ist der Kurs immer 1.
- **Gebucht ist Teil der Reise:** Eine Strecke zählt wie eine gebuchte Unterkunft – mit ihr lässt sich die
  Reise auf *Gebucht* stellen (Port `TripBookingItems`). Mit der Reise werden auch ihre Strecken entfernt
  (Event `TripDeleted`).
- **Neues Modul `itinerary`** mit eigenem Schema und der Migrationsserie `V8xx`; Einzelheiten im
  [Modul-README](../../apps/backend/modules/itinerary/README.md) und in
  [ADR-0016](../adr/0016-reise-strecken-ortszeit-und-flughafenverzeichnis.md).
- **Flughafen-Verzeichnis als Datei:** `airports-iata.csv` im Modul – ein Auszug aus OurAirports (gemeinfrei,
  ADR-0015) mit den 8.800 Flughäfen mit IATA-Code. Nicht enthalten sind die 254 Hubschrauber- und
  Wasserflugplätze, die ebenfalls IATA-Codes tragen. ADR-0015 nennt 4.571 – das war der Stand für große und
  mittlere Flughäfen; kleine Flughäfen sind Reiseziele und bleiben drin.

**Frontend:** Der neue Tab *Strecken* listet die Strecken nach Tagen gegliedert, mit Verkehrsart, Strecke,
Dauer und Kosten in der Reiserwährung. Die Ansichten *Alle · Anreise · Unterwegs · Abreise* blenden auf
Anreise-, Zwischen- und Abreisetag ein. Aufgelöste Flughäfen stehen in der Liste kurz als „Stadt (CODE)“,
im Detail mit vollem Namen; lange Orte umbrechen statt abzuschneiden. Das Formular fragt je nach Art nach
Flughafencodes oder freien Orten, löst den Code beim Verlassen des Felds auf und zeigt bei unbekanntem Code
Felder für Name und Stadt. Abfahrt und Ankunft werden in Ortszeit eingegeben, der Zeitversatz des Ziels in
Schritten von einer halben Stunde zwischen −12 h und +14 h eingestellt. Das Löschen fragt in einem Sheet nach;
wer nur mitreist, sieht Strecken ohne *Bearbeiten* und *Löschen* und ohne *Strecke hinzufügen*.
**Reise-Navigation:** Mit sechs Bereichen lief der Tabstreifen auf Telefonen über („Personen“ wurde
abgeschnitten). Bis 420 px Breite steht er jetzt in zwei Zeilen zu dritt, alle Einträge sind mindestens 44 px
hoch. Das ändert Bestand: `style.css` (`.seg`), betroffen sind alle Reise-Ansichten.

**Mock-API:** spiegelt alle Regeln für Entwicklung und Tests (`src/mock/mockApi.ts`), samt Strecken auf der
Reise, auf der die angemeldete Person nur mitreist. Die Zeitrechnung im Frontend (`src/lib/routes.ts`)
arbeitet mit denselben Grenzen wie die Integrationstests.
