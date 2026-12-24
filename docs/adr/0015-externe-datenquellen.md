# 0015. Externe Datenquellen für Vorschläge und Reisedetails

- **Status:** Vorgeschlagen
- **Datum:** 2026-11-27
- **Entscheider:** DmnkEls

## Kontext

Restaurants, Flüge, Züge, Wetter und Feiertage sollen nach Möglichkeit automatisch in der Reise
stehen (#16, Epic #14). Dazu braucht es Quellen, die für ein privates, nicht-kommerzielles Projekt
auf dem NAS frei, erlaubt und dauerhaft erreichbar sind. Die Kandidatenliste im Issue war ausdrücklich
ungeprüft. Der Spike vom 26. und 27.11.2026 (31 Live-Anfragen an 24 Dienste, Nutzungsbedingungen der
Anbieter gelesen) zeigt, dass ein gutes Drittel davon nicht mehr stimmt:

- `api.deutschebahn.com`, `v6.db.transport.rest`, `dwd.api.proxy.bund.dev`, `feiertage-api.info` und
  `api.openrouteservice.org` existieren nicht mehr (kein DNS-Eintrag bzw. HTTP 410).
- Amadeus Self-Service und die Hotellook-API sind abgeschaltet, die MeteoAlarm-Zonen-API liefert 404.
- Die öffentliche Overpass-Instanz brauchte 32 bis 42 Sekunden pro Anfrage und meldete daneben 502.
- Nager.Date v3 endet am 31.01.2027.

Randbedingungen: Aufrufe laufen nur vom Backend, mit eigenem User-Agent, Zeitlimit und Cache (Muster
aus `WeatherService`). Vorschläge sind Komfort: Fällt eine Quelle aus, bleibt die Reise voll nutzbar.

## Entscheidung

Je Bereich genau eine Primärquelle und höchstens eine Ausweichoption. Was keine freie Quelle hat,
wird manuell erfasst. Alle Dienste am 26. und 27.11.2026 live geprüft.

| Bereich | Entscheidung | Quelle | Entscheidende Fakten |
|---|---|---|---|
| Wetter je Tag | **einsetzen** | Open-Meteo (bereits im Einsatz) | ohne Schlüssel, CC BY 4.0, frei nur für nicht-kommerzielle Nutzung; unter 10.000 Aufrufe/Tag, 5.000/Stunde, 600/Minute, 300.000/Monat; höchstens 16 Tage im Voraus |
| Unwetterwarnungen | **einsetzen** | DWD Open Data (CAP), im Ausland MeteoAlarm-Feed | ohne Schlüssel, CC BY 4.0 mit Quellenvermerk; beim DWD alle 10 Minuten ein neuer Stand, keine zugesicherte Verfügbarkeit |
| Orte, Restaurants, Sehenswürdigkeiten | **einsetzen** | OpenStreetMap: Nominatim für die Ortssuche, Overpass für Objekte im Umkreis; Ausweich Photon | ODbL mit Namensnennung „© OpenStreetMap-Mitwirkende“; Nominatim höchstens 1 Anfrage/s, keine Suchvorschläge bei jedem Tastendruck, Ergebnisse müssen gespeichert werden; Overpass nur für gelegentliche Abrufe geeignet |
| Flughäfen | **einsetzen** | OurAirports (`airports.csv`) | gemeinfrei, ohne Schlüssel; 86.397 Zeilen, davon 4.571 mit IATA-Code |
| Bahnhöfe | **einsetzen, sobald Schlüssel da** | DB OpenStation | CC0, 7.500 Aufrufe/Tag; kostenlose Registrierung nötig, mit Schlüssel noch nicht getestet |
| Flüge: Status, Live-Position | **einsetzen** | OpenSky Network ohne Konto; Ausweich adsb.lol | OpenSky anonym nur aktuelle Daten und Flüge der letzten 24 Stunden, 400 Credits/Tag; adsb.lol 500 Anfragen/Tag, ODbL |
| Züge: Fahrplan, Verspätung | **einsetzen, sobald Schlüssel da** | DB OpenBoards („Free“) | 10 Anfragen/s; kostenlose Registrierung nötig, mit Schlüssel noch nicht getestet. Verbindungssuche kostet Geld und entfällt |
| Auto: Route | **einsetzen** | OSRM-Demo; Ausweich Valhalla (FOSSGIS) | ohne Schlüssel, nur nicht-kommerzielle Nutzung, höchstens 1 Anfrage/s, keine Garantie; auch für die Taxizeit beim Transfer, dort Koordinaten auf rund 100 m gerundet |
| Spritpreise | **einsetzen** | Tankerkönig | CC BY 4.0 mit Namensnennung; Schlüssel nötig, 1 Anfrage/Minute, nur auf Wunsch des Nutzers |
| Speisekarten | **einsetzen** | Websites der Restaurants (aus OSM), nachts | nur öffentliche Adressen (kein Abruf ins eigene Netz), http/https auf 80/443, robots.txt, 1 Anfrage je 2 s und Host, max. 2 MB, nur Text/PDF ohne OCR; Ergebnis 30 Tage (#116) |
| Kurzinfo zu Orten | **einsetzen** | Wikidata-API + Wikipedia-REST (`page/summary`) | ohne Schlüssel, eigener User-Agent; Text CC BY-SA 4.0 mit Link zum Artikel; nur auf Tipp, 30 Tage im Speicher (#117) |
| Reise-Briefing | **einsetzen** | Land per Overpass `is_in`, feste Ländertabelle im Code, Wikivoyage (TextExtracts) | Wikivoyage-Text CC BY-SA 4.0 mit Link; harte Fakten (Strom, Notruf, Trinkgeld) nie aus einem Sprachmodell (#118, #46) |
| Wechselkurse | **einsetzen** | EZB-Referenzkurse (`eurofxref-daily.xml`) | ohne Schlüssel, frei nutzbar; rund 30 Währungen, einmal je Werktag gegen 16 Uhr; nur als Vorschlag, ein eingetragener Kurs geht vor (#110) |
| Feiertage | **einsetzen** | Jollyday als Bibliothek im Backend | Apache 2.0, über 230 Länder, Bundesländer enthalten; kein Dienst, kein Limit, offline |
| Fähren | **nicht** | – | keine freie Schnittstelle gefunden |
| Hotels: Preis, Verfügbarkeit | **nicht** | – | nur Partnerprogramme mit Vertrag (Booking.com, Expedia) oder abgeschaltet (Amadeus, Hotellook) |

Nicht gewählt: Google Places und Foursquare (Zahlungsmittel bzw. Speicherverbot), GraphHopper und ORS
(Schlüssel nötig, für diesen Zweck kein Mehrwert), AeroAPI (100 $/Monat), AviationStack (100
Anfragen/Monat), api-feiertage.de und Nager.Date (nur zum Abgleich geeignet, Nager.Date v3 endet),
`dwd.api.proxy.bund.dev` (existiert nicht), MeteoAlarm-JSON-API (Token nötig), Transitland-Verbindungssuche
(nur USA).

Nachtrag 23.12.2026: Haltestellen und Abfahrten von Transitland (Schlüssel, 10.000 Abfragen/Monat) dienen für
Direktfahrten zwischen Ankunftsort und Unterkunft (#17), siehe `docs/changelog/transfer-direktfahrten.md`.

## Alternativen (betrachtet)

| Option | Pro | Contra |
|---|---|---|
| **Freie Quellen mit Cache (gewählt)** | keine Kosten, keine Verträge, Lizenzen klar | Community-Server ohne Garantie; Hotels, Fähren und Zugverbindungen bleiben Handarbeit |
| Bezahlte Schnittstellen (AeroAPI, RIS::Journeys, GraphHopper Basic) | zugesicherte Verfügbarkeit, bessere Daten | 69 €/Monat bis 4.200 €/Jahr für ein Privatprojekt, Verträge nötig |
| Google Places, Foursquare für Restaurants | Bewertungen, Fotos, bequeme Suche | Zahlungsmittel Pflicht bzw. Speichern der Ergebnisse verboten |
| Preise von Buchungsseiten auslesen | aktuelle Preise verfügbar | verstößt gegen die Nutzungsbedingungen der Seiten, bricht bei jedem Relaunch |

## Konsequenzen

- **Positiv:** Keine laufenden Kosten. Nur zwei Konten nötig (DB, Tankerkönig), beide kostenlos.
  Feiertage funktionieren ohne Netz.
- **Negativ / Risiken:** OSRM, Valhalla, Overpass, Nominatim und OpenSky sind Community-Dienste ohne
  Verfügbarkeitszusage: Zeitlimit, Cache und Ausweichoption sind Pflicht. Nutzungsbedingungen ändern
  sich; dieser Stand gilt für den 27.11.2026. Die Nutzungsbedingungen von OpenSky waren nicht lesbar
  (Bot-Schutz). Hotels, Fähren und Zugverbindungen werden manuell erfasst: Preis, Datum des Sichtens,
  Quelle, Link.
- **Folgen:** Basis-URLs aller Dienste sind konfigurierbar. Aufrufe nur vom Backend mit
  `User-Agent: vacation-planner/<Version>`. Die Namensnennung steht direkt bei den Daten (Karte, Wetter,
  Listen, Texte, Routen). Eine eigene Seite „Quellen und Lizenzen“ gibt es nicht (entschieden am 24.12.2026):
  Für Karte und Wetter ersetzt sie den Vermerk an Ort und Stelle nicht. Tests laufen gegen
  aufgezeichnete Antworten, nicht gegen die Dienste. Schlüssel liegen als Secrets im NAS-Stack, nie im
  Repo. Fällt eine Quelle dauerhaft aus oder ändern sich ihre Bedingungen, dieses ADR anpassen.

## Referenzen

- Issue #16 (Kandidaten, Messwerte und Belege je Dienst), Epic #14
- Vorlage für Aufrufe: `WeatherService` im Modul `integrations`
- Open-Meteo: <https://open-meteo.com/en/terms>, <https://open-meteo.com/en/licence>
- DWD: <https://dwd.de/copyright>, <https://opendata.dwd.de/weather/alerts/cap/>
- OpenStreetMap: <https://operations.osmfoundation.org/policies/nominatim/>,
  <https://operations.osmfoundation.org/policies/overpass/>,
  <https://www.fossgis.de/arbeitsgruppen/osm-server/nutzungsbedingungen>
- Flüge: <https://openskynetwork.github.io/opensky-api/rest.html>, <https://adsb.lol/docs/api/>
- Routen: <https://github.com/Project-OSRM/osrm-backend/wiki/Demo-server>
- Feiertage: <https://github.com/focus-shift/jollyday>
- Hotels: <https://developers.booking.com/demand/docs/getting-started/prerequisites>,
  <https://developers.expediagroup.com/rapid/setup>
