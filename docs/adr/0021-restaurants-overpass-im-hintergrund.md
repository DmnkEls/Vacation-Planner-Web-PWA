# 0021. Restaurants in der Nähe: Overpass im Hintergrund laden, einen Tag im Zwischenspeicher halten

- **Status:** Vorgeschlagen
- **Datum:** 2026-11-29
- **Entscheider:** DmnkEls

## Kontext

Issue #24 will zu einer Unterkunft mit Koordinaten die Restaurants, Imbisse und Cafés im Umkreis (Standard 1 km,
einstellbar) – mit Name, Küche, Entfernung, Öffnungszeiten und Link zur Karte, filterbar nach Küche und „jetzt
geöffnet“. ADR-0015 legt die Quelle fest: OpenStreetMap über Overpass, Aufruf nur vom Backend mit eigenem
User-Agent, Zeitlimit und Zwischenspeicher, Ergebnisse müssen gespeichert werden, „Overpass ist nur für
gelegentliche Abrufe geeignet“. Die Abnahme verlangt: dieselbe Anfrage am selben Tag führt zu keiner zweiten
Dienst-Anfrage, und wenn der Dienst nicht erreichbar ist, gibt es einen Hinweis, die Reise bleibt nutzbar.

Die Messung an der öffentlichen Instanz (`overpass-api.de`, Lissabon, 1 km) ergab 32 bis 52 Sekunden pro Anfrage,
ein Spiegel (`maps.mail.ru/osm/tools/overpass`) 8 Sekunden mit identischem Ergebnis. Keine Zeit, um eine HTTP-Anfrage
des Frontends offen zu halten. Öffnungszeiten sind in OpenStreetMap frei eingetragen (nur ein Teil der Betriebe hat
sie, Formate wie `Mo-Fr 12:00-14:00,18:00-23:00; PH off`), und „jetzt geöffnet“ hängt von der Uhrzeit am Reiseziel ab,
nicht am Wohnort.

## Entscheidung

1. **Kein neues Modul.** Die Funktion ist ein Adapter auf eine externe Quelle und liegt im Modul `integrations`
   (Paket `…integrations.restaurants`, Controller in `…integrations.interfaces.rest`, Endpunkt
   `GET /api/v1/restaurants?lat&lon&radius[&cuisine][&open]`). Der Endpunkt gehört keiner Reise – die Liste hängt nur
   an den Koordinaten, die Frontend-Komponente sitzt im Detail-Blatt einer Unterkunftsoption mit Koordinaten.
2. **Asynchron laden, sofort antworten.** Die erste Anfrage für einen Ort startet den Abruf im Hintergrund (ein
   Executor, ein laufender Abruf je Ort) und antwortet mit `status: "loading"` und `retryAfterSeconds: 3`. Fragt das
   Frontend nach, bekommt es `status: "ready"` mit der Liste. Der Client sieht nie eine minutenlange Anfrage.
3. **Zwischenspeicher in Postgres, ein Tag frisch.** Tabelle `integrations.overpass_cache` (Migration V1301), Schlüssel
   aus Radius und auf vier Nachkommastellen gerundeten Koordinaten (rund 11 m), Inhalt die bereinigte Ortsliste als
   JSON, `fetched_at`. Ein Eintrag gilt 24 Stunden; innerhalb der Zeit wird der Dienst nicht gefragt – egal wie oft
   jemand das Blatt öffnet. Einträge bleiben 30 Tage und werden beim Speichern aufgeräumt. Küche und „offen“ sind
   Filter auf der gespeicherten Liste, nur der Radius ist Teil des Schlüssels.
4. **Ausfall ist ein Hinweis, kein Fehler der Reise.** Ist der Dienst nicht erreichbar und gibt es einen Eintrag,
   kommt der mit `stale: true` und einem Hinweis auf das Alter. Gibt es nichts, antwortet der Endpunkt 503 mit
   ProblemDetail und Nutzertext; die übrige Anwendung ist unberührt. Nach einem Fehler wird der Dienst für diesen Ort
   einige Minuten nicht erneut gefragt (Karenzzeit), damit ein Fehlerversuch nicht bei jedem Öffnen wiederholt wird.
5. **Öffnungszeiten konservativ auswerten.** Lässt sich der Eintrag nicht auswerten, ist `openNow` `null` und die
   Zeitangabe steht trotzdem als Text dabei; „jetzt geöffnet“ meint dann „unbekannt“, nicht „zu“. Feiertagsregeln
   (`PH`) werden ignoriert. Die Uhrzeit am Reiseziel liefert die Zeitzone von Open-Meteo (einmal je Ort geholt, im
   Prozess behalten).
6. **Herkunft ausweisen.** Jede Antwort trägt `source` (OpenStreetMap, „© OpenStreetMap-Mitwirkende“, ODbL, Link zur
   Lizenzseite); das Frontend zeigt Namensnennung, Lizenz und Abrufzeitpunkt unter der Liste (ODbL).
7. **Ein Server, optional ein zweiter.** Primär die öffentliche Instanz; ist `app.integrations.overpass.fallback-url`
   gesetzt, wird nach einem Fehler genau einmal der zweite Server probiert (ADR-0015: höchstens eine Ausweichoption).

## Alternativen (betrachtet)

- **Synchron abfragen und die Anfrage offen halten:** einfach, aber 30–60 Sekunden Wartezeit beim ersten Öffnen und
  Abbrüche durch Proxy-Zeitlimit; verworfen.
- **Zwischenspeicher nur im Prozess:** nach jedem Neustart erneut eine Minuten-Anfrage je Ort gegen eine Instanz, die
  ausdrücklich nur gelegentliche Abrufe verträgt; ADR-0015 verlangt gespeicherte Ergebnisse – verworfen.
- **Kommerzielle Ortsdaten (Google Places, Foursquare):** Schlüssel und Kosten je Abruf, für ein Privatprojekt ohne
  Schlüssel nicht passend; ADR-0015 hat sich für freie Quellen entschieden.
- **Eigener OpenStreetMap-Auszug (Eigenbau-Server mit regelmäßigem Datenabzug):** kein Abhängigkeitsproblem, aber
  Speicher, Pflege und Aktualität für eine handful Abrufe am Tag unverhältnismäßig – nicht jetzt.
- **Statt Overpass ein anderer freier POI-Dienst:** Nominatim/Photon suchen Orte, nicht Objekte im Umkreis; es gibt
  keinen zweiten freien Anbieter mit gleichem Datenbestand.

## Konsequenzen

- Beim ersten Öffnen einer Unterkunft mit Koordinaten erscheint die Liste erst nach einigen Sekunden bis einer Minute
  (Ladehinweis mit Erklärung); danach kommt sie aus dem Zwischenspeicher.
- Die öffentliche Overpass-Instanz wird nur beim ersten Abruf je Ort, Radius und Tag belastet – bei einer handvoll
  Unterkünften pro Reise ein paar Abrufe am Tag. Wer mehr braucht, setzt `fallback-url` oder einen eigenen Server.
- Einträge in `integrations.overpass_cache` enthalten öffentliche Ortsdaten, keine Nutzerdaten; sie werden nach 30
  Tagen gelöscht.
- Die Qualität der Öffnungszeiten hängt vom Eintrag in OpenStreetMap ab; die Anzeige ist bewusst vorsichtig, nicht
  garantiert. Betriebe ohne Namen oder ohne Koordinaten werden weggelassen.
- Die Liste ist eine Idee-Quelle: Sie wird nicht in die Reise übernommen oder gespeichert; ein Übernehmen in
  Aktivitäten (#23) wäre ein eigener Schritt über einen anderen Endpunkt.

## Referenzen

- Issue #24 (Restaurants in der Nähe der Unterkunft vorschlagen)
- [ADR-0015](0015-externe-datenquellen.md) – Externe Datenquellen für Vorschläge und Reisedetails
- Overpass-API-Nutzungsbedingungen: <https://operations.osmfoundation.org/policies/overpass/>
- OpenStreetMap-Lizenz (ODbL): <https://www.openstreetmap.org/copyright>
- Changelog: [Restaurants in der Nähe](../changelog/restaurants-in-der-naehe.md)
