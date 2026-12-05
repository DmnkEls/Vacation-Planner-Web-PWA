# integrations (Bounded Context)

Adapter auf externe Datenquellen. Siehe Changelog M5 (`docs/changelog/M5.md`) für den Anfang und Quellcode
unter `src/main/java/.../integrations/`.

## Feiertage (#17)

- `HolidayService` liest die gesetzlichen Feiertage aus Jollyday (`de.focus-shift:jollyday-jaxb`, Apache 2.0):
  keine Netzwerkanfrage, kein API-Key; die Ergebnisse werden pro Jahr und Bundesland im Prozess gecacht.
- `GET /api/v1/holidays?from=YYYY-MM-DD&to=YYYY-MM-DD&subdivision=nw` (authentifiziert) →
  `[{ "date": "2027-01-01", "name": "Neujahr" }]`. `subdivision` ist der Jollyday-Code des Bundeslandes
  (`bw`, `by`, `be`, `bb`, `hb`, `hh`, `he`, `mv`, `ni`, `nw`, `rp`, `sl`, `sn`, `st`, `sh`, `th`); fehlt er
  oder ist er `de`, gibt es nur die bundesweiten Feiertage. Der Zeitraum darf höchstens 400 Tage umfassen,
  ungültige Parameter antworten mit 422 (ProblemDetail). Herkunft und Lizenz sind in [ADR 0015](../../../docs/adr/0015-externe-datenquellen.md) festgehalten.
- Test: `HolidayServiceTest` (bundesweit, nach Bundesland, Parameter-Validierung).

## Wetter (Open-Meteo, ADR-0022)

- `OpenMeteoClient` ist der einzige HTTP-Weg zu Open-Meteo (Vorhersage `api.open-meteo.com`, Archiv
  `archive-api.open-meteo.com`; User-Agent `app.integrations.user-agent`, Zeitlimit, Wiederholung; konfigurierbar
  über `APP_OPEN_METEO_BASE_URL` / `APP_OPEN_METEO_ARCHIVE_BASE_URL`, kein API-Key) – nie aus dem Browser (ADR-0015).
- `WeatherService` + `WeatherController`: `GET /api/v1/weather?lat=&lon=` (aktuelles Wetter, 15 Minuten
  zwischengespeichert).
- `DailyForecastService`: `GET /api/v1/weather/daily?lat&lon&start&end[&refresh=true]` – Tageswerte (Wettercode,
  min/max, Niederschlag, Regenwahrscheinlichkeit, Wind) für einen Ort; lädt je Ort das 16-Tage-Fenster, hält es
  15 Minuten, `refresh` umgeht den Speicher. Fällt der Dienst aus, kommen die letzten Werte mit `stale: true` und
  `hint`; ohne jeden Stand 503 (ProblemDetail). Tage hinter dem Fenster fehlen in `days`, `horizonEnd` nennt die
  Grenze. Koordinaten werden auf zwei Nachkommastellen gerundet (`Coordinates`).
- `ClimateService`: `GET /api/v1/weather/climate?lat&lon&start&end` – Mittelwerte derselben Kalendertage aus den
  Archiven der letzten drei Jahre (ein Jahr darf fehlen), ein Tag zwischengespeichert, Zeitraum höchstens 21 Tage.
- Tests: `OpenMeteoClientTest`, `DailyForecastServiceTest`, `ClimateServiceTest`, `WeatherServiceTest`
  (Stub-Client, stellbare Uhr); Ablauf `WeatherFlowIT` (Stub-Server, Stand, Aktualisieren, Ausfall, 503).

## Restaurants in der Nähe (#24, ADR-0021)

- `RestaurantService` holt Restaurants, Imbisse und Cafés im Umkreis über `HttpOverpassClient` (POST an die
  Overpass-Instanz, eigener User-Agent, Zeitlimit, optional ein zweiter Server) – nie aus dem Browser (ADR-0015).
  Weil die öffentliche Instanz oft 30–60 s braucht, läuft das Holen in einem Hintergrund-Thread: Die erste Anfrage
  antwortet mit `status: "loading"` und `retryAfterSeconds`, danach mit `status: "ready"`.
- Zwischenspeicher `integrations.overpass_cache` (Migration V1301, Payload = Trefferliste als JSON): ein Eintrag ist
  24 h frisch, danach bleibt er als „Letzter Stand“ sichtbar, bis ein neuer Laden gelungen ist; Einträge älter als
  30 Tage werden gelöscht. Nach einem Fehlschlag bleibt der Dienst für diesen Umkreis 5 Minuten gesperrt.
- `OpeningHours` wertet die Öffnungszeiten aus OpenStreetMap konservativ aus: nicht auswertbar → `openNow = null`,
  `PH`-Regeln werden ignoriert. Die Ortszeit liefert `OpenMeteoTimeZoneLookup` (einmal je Ort, im Prozess behalten).
- `GET /api/v1/restaurants?lat=&lon=&radius=[&cuisine=][&open=]` (authentifiziert) → `RestaurantResponse` mit
  `status`, `stale`, `refreshing`, `fetchedAt`, `zone`, `localTime`, `items[]`, `source` („© OpenStreetMap-Mitwirkende“,
  ODbL) und `hint`. 422 bei ungültigen Koordinaten/Umkreis (100–5000 m), 503 wenn der Dienst ohne jeden Stand ausfällt.
- Konfiguration: `app.integrations.overpass.base-url`, `app.integrations.overpass.fallback-url` (leer = kein Ausweich),
  `app.integrations.user-agent`.
- Tests: `OpeningHoursTest`, `OverpassParserTest`, `HttpOverpassClientTest`, `OpenMeteoTimeZoneLookupTest`,
  `RestaurantServiceTest` (ohne Netz und Datenbank), `RestaurantFlowIT` (Stub-Server, Endpunkt, Cache, Ausfall).
- Das Übernehmen eines Lokals in den Tagesplan (#24) läuft im Frontend über den Endpunkt von `activities`
  (ADR-0023); `integrations` speichert dafür nichts und `activities` kennt die Herkunft nicht.

## Unternehmungen in der Nähe (#109)

- Gleicher Ablauf wie die Restaurants (Hintergrund-Thread, `loading`, Zwischenspeicher 24 h, letzter Stand bei
  Ausfall) im selben `RestaurantService`, eigener Cache-Schlüssel (`s…` statt `r…`).
- `Sights` legt fest, welche OSM-Objekte zählen (Museen, Galerien, Aquarien, Theater, Sehenswürdigkeiten, Gotteshäuser
  mit Wikidata, historische Orte, Aussichtspunkte, Parks, Naturgebiete, Strände, Zoos, Freizeitparks), wie sie heißen
  und ob sie drinnen oder draußen liegen. Nur benannte Objekte; was keiner Kategorie zugeordnet werden kann, fällt weg.
- `Place` führt dafür zusätzlich `category`, `wikidata`, `website` (nur http/https), `wheelchair`, `free` (aus `fee`)
  und `diets` – die beiden letzten auch für die Restaurants und spätere Speisekarten (#116).
- `GET /api/v1/sights?lat=&lon=&radius=[&category=…][&setting=indoor|outdoor][&open=true][&free=true][&wheelchair=true][&sort=distance|known]`
  → `SightResponse` mit `categories` (Anzahl je Kategorie, ungefiltert) und `items`. „known“ stellt Orte mit
  Wikidata-Eintrag nach vorn – ein einfacher, nachvollziehbarer Ersatz für Bewertungen, die OSM nicht hat.
- Bekanntheit: `WikidataSightPopularity` zählt beim Abruf im Hintergrund die Wikipedia-Sprachen je Ort (Wikidata,
  Pakete zu 50, höchstens 300 Kennungen); `sort=known` ordnet danach. Fällt Wikidata aus, bleibt es bei
  „hat Eintrag“. Die App zeigt „Wikipedia in N Sprachen“ und stellt bei Regen (Vorhersage ≥ 60 % oder ≥ 2 mm)
  Orte drinnen nach oben. Im Tagesplan gibt es dieselben Listen rund um das Reiseziel, auch ohne Unterkunft.
- Tests: `RestaurantServiceTest` (Orte: Ablauf, Filter, Sortierung, Eingabefehler), `HttpOverpassClientTest`,
  `WikidataSightPopularityTest`.

## Speisekarten (#116, Stufe 1 ohne LLM)

- Vormerken: `POST /api/v1/menus` (einzeln, auf Wunsch) und `POST /api/v1/menus/nearest` (die nächsten 15 Lokale
  einer Liste, automatisch); Stand: `GET /api/v1/menus?id=node/1&id=…`. Tabelle `integrations.menu_cache` (V1302).
- Nachtlauf `MenuService.nightly` (Standard 2:15 Uhr Europe/Berlin, `app.menus.cron`, höchstens `app.menus.per-night`,
  Schluss um `app.menus.last-hour`): gewünschte zuerst, dann die automatischen; jedes Ergebnis gilt 30 Tage.
- `SafeWeb` ruft ab: nur http/https auf 80/443, **keine Adressen im eigenen Netz** (Loopback, privat, Link-Local,
  Carrier-NAT, ULA – Schutz vor Abrufen ins Heimnetz über manipulierte OSM-Einträge), Weiterleitungen einzeln
  geprüft, robots.txt, 2 s Abstand je Host, max. 2 MB.
- `MenuReader` nimmt die Startseite oder bis zu drei Links, die nach Karte klingen (PDFs zuerst), und liest HTML
  (jsoup) oder PDF-Text (PDFBox, max. 10 Seiten). Bilder/Scans bleiben außen vor.
- `MenuPrices` erkennt Preise nur mit Währungszeichen (€, $, £, ¥/円, CHF, ₩, ฿ …), `PriceLevel` nimmt das obere
  Viertel als typisches Hauptgericht und rechnet über den Tageskurs in Euro: bis 12 € → €, bis 25 € → €€,
  bis 45 € → €€€, darüber €€€€. Preise bleiben in Ortswährung gespeichert; die Zeilen (`price_lines`) sind die
  Eingabe für Stufe 2 (#111).
- Tests: `MenuPricesTest` (Schreibweisen, Netzsperre, robots.txt, Kartensuche), `MenuServiceTest`.

## Kurzinfo zu Orten aus Wikipedia (#117, Stufe 1 ohne LLM)

- `WikiClient` fragt Wikidata (`wbgetentities`, Sitelinks) und die Wikipedia-REST-API (`page/summary`) mit eigenem
  User-Agent; `WikiService` nimmt den deutschen, sonst den englischen Artikel, kürzt auf 600 Zeichen am Satzende und
  zählt die Sprach-Wikipedias (Bekanntheit). Ergebnisse – auch „kein Artikel“ – bleiben 30 Tage im Speicher (max. 2000).
- `GET /api/v1/wiki-summary?wikidata=Q123` → 200 `WikiSummary`, 204 ohne Artikel, 422 ungültige Kennung, 503 bei Ausfall.
- Die App lädt die Kurzinfo nur auf Tipp und nennt Quelle und Lizenz (CC BY-SA 4.0). Stufe 2 (#112) nutzt den
  Auszug später nachts als Eingabe für Beschreibung und weiche Merkmale.
- Tests: `WikiServiceTest`.

## Reise-Briefing (#118, Stufe 1 ohne LLM)

- `BriefingService`: Land des Orts per Overpass (`is_in`, `admin_level=2`, `ISO3166-1`, auf 0,01° gerundet im Speicher),
  feste Daten aus `CountryFacts` (Steckdosen, Spannung, Notruf, Trinkgeld für über 50 Länder), Währung aus dem JDK,
  dazu die reiserelevanten Abschnitte (Sicherheit, Gesundheit, Respekt, Geld …) des deutschen, sonst englischen
  Wikivoyage-Artikels – 30 Tage im Speicher, bei Ausfall bleiben die festen Daten mit Hinweis.
- `GET /api/v1/briefing?lat=&lon=` → `Briefing`; 204 auf hoher See, 503 wenn das Land nicht bestimmbar ist.
- Harte Fakten kommen bewusst aus der Tabelle: In der Messung (#46) lagen alle Sprachmodelle beim Trinkgeld falsch.
- Tests: `BriefingServiceTest` (Tabelle plausibel, Abschnittswahl, Ablauf, Teil-Ausfall, hohe See).

## Tageskurse (#110, ADR-0015)

- `EcbClient` holt die Referenzkurse der EZB (`eurofxref-daily.xml`, ohne Schlüssel) mit eigenem User-Agent,
  Zeitlimit und einer Wiederholung; `EcbRatesParser` liest sie mit abgeschalteten DTDs.
- `ExchangeRateService` rechnet zwischen zwei beliebigen Währungen der Liste über den Euro (10 gültige Stellen).
  Kurse bleiben 6 h im Speicher; ist die EZB dann aus, gilt der letzte Stand weiter (neuer Versuch nach 1 h).
- `GET /api/v1/exchange-rates?from=JPY&to=EUR` (authentifiziert) → `{from, to, rate, date, source: "EZB"}`;
  422 bei ungültiger oder unbekannter Währung, 503 ohne jeden Stand.
- Das Frontend zeigt den Kurs unter jedem Kursfeld als Vorschlag („Übernehmen“); ein eingetragener Kurs geht vor.
- Konfiguration: `app.integrations.ecb.url`. Tests: `ExchangeRateServiceTest` (Parser, Client, Umrechnung, Ausfall).
