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
