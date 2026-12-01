# 0022. Wetter je Reisetag: Open-Meteo nur vom Backend, 15 Minuten frisch, Klima bei fernen Reisen

- **Status:** Vorgeschlagen
- **Datum:** 2026-11-29
- **Entscheider:** DmnkEls

## Kontext

Issue #25 will auf der Übersicht einer Reise für **jeden Reisetag** das Wetter (Temperatur min/max, Niederschlag,
Regenwahrscheinlichkeit, Wind, Wettercode) – und zwar dort, wo man an diesem Tag ist: an der gebuchten oder
favorisierten Unterkunft (#20), sonst am Reiseziel. Dazu gehört der **Stand der Daten** (abgerufen um, Alter) und
**„Aktualisieren“**, das den Zwischenspeicher umgeht. Die Abnahme verlangt: beim Öffnen sind die Daten höchstens
15 Minuten alt, „Aktualisieren“ holt neue, für Tage weiter als 16 Tage im Voraus gibt es
keine Vorhersage (Open-Meteo liefert höchstens 16 Tage), und ist der Dienst nicht erreichbar, bleiben die letzten
Werte mit Altershinweis stehen.

Bisher holte das Frontend Open-Meteo direkt aus dem Browser (Geocoding, Vorhersage, Klima), zeigte eine
Vorhersagekarte pro Reiseziel ohne Bezug zu Unterkünften und ohne Stand. ADR-0015 verlangt, dass Aufrufe externer
Dienste vom Backend mit User-Agent, Zeitlimit, Wiederholung und Zwischenspeicher laufen. Die Ortszeit für
Öffnungszeiten kam bereits über Open-Meteo aus dem Backend (ADR-0021).

## Entscheidung

1. **Ein Weg zu Open-Meteo.** `OpenMeteoClient` (Modul `integrations`, Paket `…integrations.weather`) ist der einzige
   HTTP-Zugriff: Vorhersage über `api.open-meteo.com`, Archiv über `archive-api.open-meteo.com`, jeweils mit
   User-Agent, Zeitlimit und Wiederholung je Server. Die Dienste parsen die Rohantwort mit Jackson 3. Konfiguration
   `app.integrations.open-meteo.base-url` / `archive-base-url` (Env `APP_OPEN_METEO_BASE_URL`,
   `APP_OPEN_METEO_ARCHIVE_BASE_URL`) – so lässt sich der Dienst in Tests durch einen Stub ersetzen.
2. **Tagesvorhersage je Ort, 16-Tage-Fenster, 15 Minuten frisch.** `DailyForecastService` lädt für einen Ort
   (Koordinaten auf zwei Nachkommastellen gerundet, rund ein Kilometer) immer das volle Fenster von heute bis in 16
   Tagen und schneidet daraus den gewünschten Zeitraum heraus. Der Eintrag gilt 15 Minuten; `refresh=true` lädt
   trotzdem neu. Fällt der Dienst aus und gibt es einen Eintrag, kommen die letzten Werte mit `stale: true` und
   einem Hinweis; ohne jeden Stand antwortet der Endpunkt 503 (ProblemDetail). Tage ohne Vorhersage fehlen in der
   Antwort einfach – das Frontend zeigt „noch keine Vorhersage“.
3. **Klima bei fernen Reisen.** `ClimateService` holt für denselben Zeitraum (Kalendertage) die Archive der letzten
   drei Jahre (ein Jahr darf fehlen), ein Tag frisch im Speicher; das Fenster wird auf 21 Tage begrenzt. Das Frontend
   zeigt die Mittelwerte nur, wenn kein Tag der Reise im Vorhersagefenster liegt, und weist sie als „Typisches Wetter“
   aus – nicht als Vorhersage.
4. **Endpunkte** `GET /api/v1/weather` (aktuell, wie bisher), `GET /api/v1/weather/daily?lat&lon&start&end[&refresh]`
   und `GET /api/v1/weather/climate?lat&lon&start&end` (authentifiziert). Ungültige Koordinaten oder Zeiträume
   antworten 422, Ausfall 503. Die Antworten tragen `latitude`/`longitude`, `fetchedAt`, `stale`, `hint` (Tageswerte)
   bzw. `years`, `totalDays` (Klima), damit das Frontend den Stand anzeigen kann.
5. **Zuordnung im Frontend.** Die Übersicht lädt die Unterkunftsoptionen der Reise und teilt die Reisetage in
   Abschnitte ein: Tage im Aufenthalt einer Unterkunft (gebucht vor Favoritin vor sonstigen, verworfene zählen nicht,
   bei Gleichheit die mit dem späteren Check-in) gehören zum Ort der Unterkunft, alle übrigen zum Reiseziel. Pro
   Abschnitt ein Aufruf; die Karte zeigt die Tage als Streifen mit Icon, Höchst-/Tiefstwert und Regenwahrscheinlichkeit
   sowie den Stand („heute 14:05 Uhr“, „vor 5 Min.“) und **Aktualisieren**. Läuft die Reise schon, beginnt die Liste
   mit heute; lange Reisen werden nach 31 Tagen abgeschnitten. Die Geocoding-Suche (Ortsvorschläge beim Anlegen
   einer Reise) bleibt ein direkter Browser-Aufruf – sie ist ein Eingabehelfer ohne Bezug zur Reise und nicht Teil
   der Abnahme.
6. **Offline.** Der zuletzt geladene Stand der Karte liegt im lokalen Speicher (`vp:w:<reise>`), damit die
   Übersicht ohne Netz nicht leer ist; er verschwindet mit den übrigen `vp:`-Daten beim Abmelden.

## Alternativen

- **Weiter direkt aus dem Browser abfragen** (bisher): kein User-Agent, kein Zwischenspeicher über Geräte hinweg,
  kein Stand, und eine Anfrage pro Karte statt pro Ort. Verworfen wegen ADR-0015.
- **Vorhersage je Tag einzeln anfragen:** Open-Meteo liefert das Fenster in einem Ruf; je Tag zu fragen würde die
  Anfragen vervielfachen, ohne etwas zu gewinnen.
- **Wetter in der Datenbank speichern** wie bei Overpass: die Daten gelten 15 Minuten und interessieren nur, solange
  jemand auf die Übersicht schaut; ein Speicher im Prozess genügt und vermeidet eine Tabelle mit kurzlebigen Zeilen.
- **Unwetterwarnungen (Dependenz #16)** in diesem Schritt: nicht Teil der Abnahme; der Client ist darauf vorbereitet,
   ein eigener Endpunkt folgt mit #16.

## Konsequenzen

- Der Backend-Cache ist je Prozess; mehrere Instanzen fragen Open-Meteo je einmal pro 15 Minuten – vertretbar für
  die freie Nutzung (10 000 Anfragen pro Tag, wir brauchen wenige je Ort und Fenster).
- Bei Tagestouren weit weg von der Unterkunft zeigt die Karte das Wetter der Unterkunft – feinere Orte gibt es erst
  mit Aktivitäten (#23).
- Die alte Vorhersagekarte pro Ziel (drei Tage, ohne Stand) entfällt; `GET /api/v1/weather` bleibt für die aktuelle
  Temperatur bestehen.

## Referenzen

- [ADR-0015](0015-externe-datenquellen.md), [ADR-0021](0021-restaurants-overpass-im-hintergrund.md)
- Issue #25, Epic #14; Changelog „Wetter je Reisetag“
- Open-Meteo: https://open-meteo.com/ (Vorhersage), https://archive-api.open-meteo.com/ (Archiv, CC BY 4.0)
