# 0016. Reise-Strecken: Ortszeit mit Zeitversatz und Flughafen-Verzeichnis als Datei im Image

- **Status:** Vorgeschlagen
- **Datum:** 2026-11-27
- **Entscheider:** DmnkEls

## Kontext

Issue #21 verlangt, An- und Abreise sowie Wegstrecken (Auto, Zug, Flugzeug, Schiff) je Reise zu erfassen: Start,
Ziel, Abfahrts- und Ankunftszeit, Nummer, Buchung, Sitz, Gepäck, Kosten, Link. Flughäfen sollen am IATA-Code
erkannt werden (Name, Stadt, Koordinaten), unbekannte Codes bleiben frei erfassbar; der Tagesplan zeigt die
Strecken des Tages. Drei Fragen sind nicht durch ADR-0015 beantwortet:

1. Wie liegen Zeiten in der Datenbank, wenn Abfahrt und Ankunft in verschiedenen Zeitzonen liegen, die
   Ankunft dort nach Mitternacht ist und der Betrachter wieder in einer dritten Zone sitzt?
2. Woher kommt das Flughafen-Verzeichnis zur Laufzeit – Abruf bei jedem Request oder Datei im Image?
3. Wo leben die Strecken im Modulraster, und was bedeutet „Strecke vorhanden“ für den Status der Reise?

## Entscheidung

1. **Zeiten als Wanduhrzeit mit festem Zeitversatz.** Abfahrt und Ankunft werden je als Ortszeit und Offset
   gespeichert (`departure_local` + `departure_offset`, `arrival_local` + `arrival_offset`). Es gibt keine
   Zonendatenbank im Backend und keine Umrechnung in UTC. `departureDay` ist der Kalendertag der Abfahrt am
   Abfahrtsort, `arrivalDay` der Kalendertag der Ankunft am Ankunftsort – je Ortszeit der Angabe. (Änderung
   nach dem Review von PR #44 am 30.11.2026: zuvor wurden beide in der Zeitzone der Abfahrt gezählt, sodass
   ein Flug Frankfurt → Tokio nur am Abfahrtstag stand, obwohl er dort am nächsten Tag landet.) Beim Einlesen
   bleibt die Zone der Angabe erhalten: `spring.jackson.datatype.datetime.adjust-dates-to-context-time-zone`
   ist `false`, sonst stellte Jackson jede Zeitangabe auf UTC um und die Wanduhrzeit am Ort ginge verloren.
2. **Flughafen-Verzeichnis als Datei im Modul.** `airports-iata.csv` ist ein Auszug aus OurAirports (Quelle
   laut ADR-0015, gemeinfrei) mit den 8.800 Flughäfen mit IATA-Code – groß, mittel, klein – und ohne die 254
   Hubschrauber- und Wasserflugplätze. Die Datei wird einmal beim Start gelesen und liegt dann im Speicher.
   Es gibt keinen Netzaufruf.
3. **Eigenes Modul `itinerary`** mit Schema `itinerary` und der Migrationsserie `V8xx`. Die Strecke ist die
   Entität `Route`. `ItineraryService` implementiert `TripBookingItems`: Eine Strecke zählt wie eine gebuchte
   Unterkunft für den Wechsel auf *Gebucht*. `TripDeletedHandler` räumt bei `TripDeleted` auf.

## Alternativen (betrachtet)

| Option | Pro | Contra |
|---|---|---|
| **Ortszeit + Zeitversatz, Tage je am Ort (gewählt)** | Die Buchung zeigt, was auf dem Ticket steht; der Tagesplan zählt die Tage dort, wo sie vergehen | Sommerzeitwechsel während einer Reise muss beim Erfassen mitgedacht werden |
| Zeitpunkte in UTC | ein Wert je Zeit, Dauer sofort | Anzeige hängt an der Zone des Betrachters; die Ortszeit der Buchung geht verloren; die Tagesgrenze hängt am Browser |
| IANA-Zonenkennung je Ort | korrekt über Sommerzeitwechsel hinweg | für Adressen, Bahnhöfe und Häfen nicht bekannt; Verzeichnis führt nur Koordinaten und IATA-Code |
| **Datei im Image (gewählt)** | offline, deterministisch, 544 KB | Stand von 2026-11; neue Codes erst mit neuem Auszug |
| Abruf von OurAirports zur Laufzeit | immer aktuell | Netzabhängigkeit für eine Eingabeprüfung; ADR-0015 lässt Abrufe nur für Vorschläge zu |
| Flughäfen als Tabelle in der Datenbank | wie Datei | Migration mit 8.800 Zeilen ohne Mehrwert |
| Strecken im Modul `trips` | kein neues Modul | `trips` wächst um Fremdwährung und Verzeichnis; Modulraster sieht `itinerary` für den Reiseablauf vor |

## Konsequenzen

- **Positiv:** Das Verzeichnis ist ohne Netz und Schlüssel da; die Zeiten auf dem Bildschirm sind die vom
  Ticket. Das Modul hängt nur an `common` (ArchUnit-Regel bleibt erfüllt).
- **Negativ / Risiken:** Der Auszug altert. Ein Flug über den Sommerzeitwechsel hinweg trägt an Ankunftsort
  und -zeit den dann geltenden Versatz – der Nutzer trägt beide Ortszeiten und den Zeitversatz ein. Die Datei
  liegt zweimal im Repo (Auszug hier, 86.397 Zeilen im Spike zu #16) – nur die kleine Datei ist im Einsatz.
  ADR-0015 nennt für denselben Quell-Datensatz 4.571 Flughäfen; der Unterschied ist der Filter (dort groß und
  mittel, hier zusätzlich klein).
- **Folgen:** Das Frontend prüft mit denselben Grenzen vor dem Server (Zeitversatz in halben Stunden von
  −12 h bis +14 h, Ankunft nicht vor Abfahrt). `TripsFlowIT` deckt Anlegen, Auflösen, Ändern, Löschen und die
  fremde Reise ab; `CsvAirportDirectoryTest` zählt die Datei nach und muss bei einem Update mitziehen.

## Referenzen

- Issue #21 (Strecken), Epic #14
- ADR-0015 (Quelle Flughäfen: OurAirports, keine Kursabfragen)
- Modul-README `apps/backend/modules/itinerary/README.md`, Changelog `docs/changelog/an-abreise.md`
