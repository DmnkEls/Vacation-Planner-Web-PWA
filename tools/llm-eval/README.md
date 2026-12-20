# LLM-Evaluation Buchungs-Import (Issue #60)

Werkzeug zum Vergleichen von Modellen und Architekturen **außerhalb der App**. Es ändert nichts am Produktivcode und wird nicht vom CI-Lauf der App benutzt.

## Varianten

| Flag | Bedeutung |
|---|---|
| `--arch A2` | Modell extrahiert alles per JSON-Schema (`schema/buchung.schema.json`) |
| `--arch A3` | wie A2, zusätzlich ein wörtlicher Beleg je Buchung (`belege`) |
| `--tools T0` | ohne Werkzeuge, ein Aufruf |
| `--tools T1` | mit nur lesenden Werkzeugen `suche_reise` und `flughafen`, Antworten aus `kontext.json` |
| `--ctx N` | Kontextfenster in Token (Standard 4096, wie die App) |

A1 (heutige Regeln aus `BookingFacts`) ist nicht enthalten. Diese Variante muss über die Java-Regeln laufen, damit dieselbe Logik gemessen wird. Das ist ein Folgeschritt.

## Fälle

Ein Ordner unter `cases/` je Dokument:

- `eingabe.txt` – der Text, wie er an die App geht (Mail-Text oder aus PDF/OCR)
- `erwartet.json` – die Referenzlösung, manuell erstellt
- `kontext.json` – optional, Antworten der lesenden Werkzeuge

Echte Dokumente liegen **lokal oder auf dem NAS**, nie im Repo. `cases/beispiel-flug` ist ein synthetischer Platzhalterfall zum Testen des Werkzeugs.

## Aufruf

```
python3 runner.py --cases cases --model qwen3.5:4b --arch A2 --tools T0 --ctx 4096
```

Ergebnisse landen als JSON in `results/` (gitignoriert). Eine Zeile je Fall: Feldtreffer, vollständig korrekt, Halluzinationen, Dauer, Rohantwort.

## Bewertung

- `feldtreffer`: Anteil der erwarteten Felder mit exakt gleichem Wert.
- `vollstaendig_korrekt`: Buchungen, bei denen alle erwarteten Felder stimmen (Hauptkennzahl).
- `halluzinationen`: gesetzte Werte, die nicht im Eingabetext vorkommen, plus Buchungen mit unbekannter Nummer.

Die Bewertung ist bewusst einfach. Datums- und Zeitzonenfälle, Duplikate und Reisezuordnung prüft sie noch nicht. Das folgt, sobald die Fälle da sind.
