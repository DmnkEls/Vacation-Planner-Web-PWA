# Transfer mit Direktfahrten (#17)

Die Details einer Strecke zeigen Fahrten ohne Umstieg zwischen Flughafen (oder Bahnhof) und Unterkunft: nach der
Ankunft ab „Fertig am Ausgang“ (45 min nach der Landung), auf dem Rückweg rückwärts ab „Am Flughafen sein bis“ (2 h vor
dem Abflug). Beide Uhrzeiten lassen sich ändern. Dazu kommen Taxi und ein Google-Maps-Link für Wege mit Umstieg.

- **Quelle:** Transitland REST API, kostenloser Tarif (10.000 Abfragen im Monat). Der Schlüssel steht nur in der Umgebung
  (`TRANSITLAND_API_KEY` als Portainer-Variable → `APP_TRANSIT_KEY`). Ohne Schlüssel bleibt es bei den Schätzungen (#212).
- **Nur Direktfahrten:** Die Verbindungssuche von Transitland gilt nur für die USA. Die App sucht Linien, die am
  Ankunftsort und im Umkreis von 900 m um die Unterkunft halten, und liest dieselbe Fahrt an beiden Haltestellen ab.
  Am Flughafen zählen Haltestellen mit „Flughafen“ im Namen (viele Sprachen) bis 4 km, andere bis 800 m; am Bahnhof 700 m.
- **Endhalte:** Die Abfahrtsliste von Transitland lässt den letzten Halt jeder Fahrt weg. Endet eine Linie am Ziel, liest
  die App die Ankunft aus dem Fahrplan der Fahrt.
- **Ohne Fernbusse:** FlixBus, BlaBlaCar und Fahrdienste brauchen eine Buchung vorab und bleiben außen vor.
- **Zeitraum:** 4 Stunden. Fehlt der Fahrplan für den Reisetag, zeigt die App einen Vergleichstag und sagt das dazu.
- **Obergrenze:** `app.transit.monthly-limit` (Standard 8000) je Kalendermonat, gezählt in `integrations.transit_quota`.
  Eine Suche braucht meist 5 bis 20 Abfragen; Ergebnisse bleiben 24 h im Speicher. Vergangene Tage fragt die App nicht ab.
- **Datenschutz:** Koordinaten gehen auf drei Nachkommastellen gerundet (rund 100 m) an den Dienst und nie ins Log.
- **Unterkunft:** Für den Transfer zählt jetzt die Unterkunft, deren Zeitraum den Tag enthält, nicht mehr nur die nächste.
- **Preise:** keine. Von zehn geprüften Wikivoyage-Artikeln nannten nur zwei einen Preis für den Flughafenweg.
- **API:** `GET /api/v1/transfers/direct?fromLat&fromLon&toLat&toLon&at&arriveBy&airport`, `at` als Ortszeit ohne Zone.
- **Geprüft:** am 23.12.2026 mit echten Fahrplänen für Palma, Lissabon, Barcelona, Paris CDG, Frankfurt, Faro und Oslo,
  jeweils hin und zurück.
