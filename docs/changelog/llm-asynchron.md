# Sprachmodell: nichts wartet mehr darauf

Auf dem NAS (2 Kerne, kein AVX2) schafft `gemma3:4b` etwa 0,3 Token/s; eine Antwort dauert Minuten bis Stunden.
Deshalb läuft alles mit dem Modell im Hintergrund, und die Zeit spielt keine Rolle mehr:

- **Packliste, Sehenswürdigkeiten-Profil, Länderregeln**: wie bisher Warteschlange und Nachtlauf (ein Arbeiter).
- **Buchungsimport**: wie bisher Auftrag im Hintergrund. Neu: Zeitlimit 240 Minuten statt 30, kein zweiter Versuch.
  Antwortet das Modell gar nicht, steht im Auftrag „Das Sprachmodell hat nicht rechtzeitig geantwortet …“ statt
  des irreführenden „Keine Buchung erkannt“. Ein erkannter einfacher Flug wird weiterhin ohne Modell übernommen.
- **Ortsnamen übersetzen** (`/api/v1/place-names/translation`): wartet höchstens 10 s. Dauert es länger, rechnet das
  Modell weiter, die Anfrage liefert zunächst nichts (Original bleibt), und dieselbe Anfrage danach liefert das Ergebnis aus
  dem Zwischenspeicher.
- Einstellbar über `APP_LLM_TIMEOUT_MINUTES` (Standard 240).
