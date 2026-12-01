# itinerary

An- und Abreise sowie Wegstrecken einer Reise (#21): Auto, Zug, Flugzeug oder Schiff. Warum das Modul
so aufgebaut ist, steht in [ADR-0016](../../../../docs/adr/0016-reise-strecken-ortszeit-und-flughafenverzeichnis.md);
was die Nutzer sehen, im [Changelog](../../../../docs/changelog/an-abreise.md).

## Aufbau

- `domain`: `Route` (Verkehrsart, Start und Ziel als `RoutePlace`, Abfahrt und Ankunft als `OffsetDateTime`,
  `RouteCost` in der erfassten Währung mit Kurs zur Reiserwährung), der Datensatz `Airport` und die Ports
  `RouteRepository` und `AirportDirectory`.
- `application`: `ItineraryService` (Anlegen, Ändern, Löschen, Lesen; implementiert `TripBookingItems` aus
  `common`) und `TripDeletedHandler` für das Event `TripDeleted`.
- `infrastructure`: JPA-Entity im Schema `itinerary`, Migrationen `V8xx`; `CsvAirportDirectory` liest
  `airports/airports-iata.csv` einmal beim Start.
- `interfaces.rest`: `RouteController` unter `/api/v1/trips/{tripId}/routes` und `AirportController` unter
  `/api/v1/airports/{code}` (beides hinter Login).

## Regeln

- **Zugriff:** Mitreisende einer Reise lesen, OWNER und EDITOR ändern (geprüft über `TripAccess`). Jeder
  Aufruf nennt die `tripId` – die Strecke einer anderen Reise gilt als nicht vorhanden (404).
- **Zeiten:** Wanduhrzeit mit festem Offset – `departure_local` + `departure_offset`, `arrival_local` +
  `arrival_offset`. „09:35 Uhr in Hamburg“ bleibt 09:35, egal wer liest. `departureDay` und `arrivalDay` sind
  die Kalendertage am jeweiligen Ort: Ein Flug, der am Ankunftsort nach Mitternacht landet, gehört dort zum
  nächsten Tag, und jede Strecke steht im Tagesplan an ihrem Abfahrts- und an ihrem Ankunftstag. Ankunft nie
  vor Abfahrt (422, zusätzlich als Check in der Datenbank). Die Zone der Angabe bleibt beim Einlesen erhalten
  (`spring.jackson.datatype.datetime.adjust-dates-to-context-time-zone: false` in `application.yml`) – ohne
  die Einstellung rechnete Jackson jede Zeit nach UTC um, und auf dem Bildschirm stünde die UTC-Zeit.
- **Orte:** Nur Flüge brauchen IATA-Codes (3 Buchstaben), für Abflug und Ankunft verschiedene. Alles andere
  braucht einen Namen (Adresse, Bahnhof, Hafen). Kennt das Verzeichnis einen Code, übernimmt die Anwendung
  Name, Stadt und Koordinaten (`resolved: true`); sonst bleibt der Code mit frei eingetragenem Namen und
  Stadt erhalten (`resolved: false`) – ohne Namen steht der Code als Name.
- **Kosten:** Betrag in der erfassten Währung, größer als 0. In der Reiserwährung ist der Kurs 1, in einer
  anderen Währung muss der Kurs mitgeschickt werden – es wird kein Kurs abgerufen (ADR-0015).
- **Buchungsstatus:** Eine Strecke zählt wie eine gebuchte Unterkunft – mit ihr lässt sich die Reise auf
  *Gebucht* stellen.
- **Grenze:** Höchstens 100 Strecken je Reise (409).
- **Fristen:** `ItineraryDeadlines` implementiert den Port `TripDeadlines` (common): Jede Strecke, die mit
  Flughafencodes bucht (`TravelMode.usesAirportCodes()`), meldet ihren Abflugstag als `ROUTE_BOARDING`
  (`referenceId` = Strecken-Id, ohne Betrag) an die Fristenliste (#22, ADR-0019). Zug, Auto und Schiff haben
  keinen Termin.

Ungültige Eingaben werfen `IllegalArgumentException` (422 „Ungültige Eingabe“), die Meldung ist für Nutzer
formuliert – zum Beispiel „Die Ankunft liegt vor der Abfahrt – bitte die Zeiten prüfen.“

## Flughafen-Verzeichnis

`airports/airports-iata.csv` ist ein Auszug aus [OurAirports](https://davidmegginson.github.io/ourairports-data/)
(`airports.csv`, gemeinfrei) mit den Spalten `iata,name,city,country,latitude,longitude`. Enthalten sind die
**8.800 Flughäfen mit IATA-Code** (groß, mittel und klein, Stand 27.11.2026). Nicht enthalten sind die 254
Hubschrauber- und Wasserflugplätze, die ebenfalls IATA-Codes tragen. ADR-0015 nennt 4.571 – das war der Stand
für große und mittlere Flughäfen.

Der Stand altert: Ein neuer Flughafen wird erst mit einem neuen Auszug erkannt, bleibt aber frei erfassbar.
Der Test `CsvAirportDirectoryTest` prüft Zeilenanzahl, Sortierung und Aufbau der Datei und muss bei einem
Update mitgezogen werden.

## Tests

- `RouteTest`, `RoutePlaceTest`, `RouteCostTest`: Regeln der Fachlichkeit.
- `ItineraryServiceTest`, `TripDeletedHandlerTest`: Abläufe mit-gespielten Ports.
- `CsvAirportDirectoryTest`: Aufbau und Inhalt der Datei.
- `TripsFlowIT` (in `bootstrap`): Strecken über die REST-Schnittstelle – anlegen, auflösen, ändern, löschen,
  fremde Reise.

## Ablauf eines Aufrufs

1. `RouteController` nimmt den Auftrag entgegen und holt die `tripId` aus dem Pfad.
2. `ItineraryService` prüft den Zugriff, löst Flughafencodes über `AirportDirectory` auf, rechnet die Kosten
   über `TripFacts` (Reiserwährung aus `common`) und baut die `Route`.
3. `RouteRepositoryImpl` speichert über JPA im Schema `itinerary`.
