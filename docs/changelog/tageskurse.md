# Tageskurs als Vorschlag für Fremdwährungen (#110)

- Unter jedem Kursfeld (Unterkunft, Strecke, Aktivität, Kostenposition) steht jetzt der Tageskurs der EZB mit
  Datum, z. B. „1 JPY = 0,00625 EUR“. Ein Tipp auf „Übernehmen“ trägt ihn ein; was Anbieter oder Bank rechnen,
  kann weiter von Hand eingetragen werden und geht immer vor.
- Backend: `GET /api/v1/exchange-rates?from=&to=` rechnet über den Euro, hält die Kurse 6 h und nutzt bei einem
  Ausfall der EZB den letzten Stand.
- Ist kein Kurs zu bekommen, bleibt der bisherige Hinweis: Kurs von Hand eintragen.
