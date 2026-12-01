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

## Wetter (Open-Meteo)

- `WeatherService` (RestClient, **kein API-Key**) + `WeatherController`, `GET /api/v1/weather?lat=&lon=`.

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

