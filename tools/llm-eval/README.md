# LLM-Evaluation Buchungs-Import (Issue #60)

Werkzeug zum Vergleichen von Modellen und Architekturen **außerhalb der App**. Es ändert nichts am Produktivcode und wird nicht vom CI-Lauf der App benutzt.

## Varianten

| Flag | Bedeutung |
|---|---|
| `--arch A2` | Modell extrahiert alles per JSON-Schema (`schema/buchung.schema.json`) |
| `--arch A3` | wie A2, zusätzlich ein wörtlicher Beleg je Buchung (`belege`) |
| `--tools T0` | ohne Werkzeuge, ein Aufruf |
| `--tools T1` | mit nur lesenden Werkzeugen `suche_reise`, `finde_reise` und `flughafen`, Antworten aus `kontext.json` |
| `--input E1` | Text aus `eingabe.txt` (Standard) |
| `--input E2` | Tesseract-Text aus `ocr.txt` |
| `--input E3` | nur Seitenbilder `seite1.png`, `seite2.jpg` … (Vision-Modell nötig) |
| `--input E4` | Seitenbilder und Tesseract-Text zusammen |
| `--ctx N` | Kontextfenster in Token (Standard 4096, wie die App) |

A1 (heutige Regeln aus `BookingFacts`) ist nicht enthalten. Diese Variante muss über die Java-Regeln laufen, damit dieselbe Logik gemessen wird. Das ist ein Folgeschritt.

## Fälle

Ein Ordner unter `cases/` je Dokument:

- `eingabe.txt` – der Text, wie er an die App geht (Mail-Text oder aus PDF/OCR)
- `erwartet.json` – die Referenzlösung, manuell erstellt
- `ocr.txt`, `seite*.png` – optional, für die Eingabewege E2 bis E4. Fälle ohne die nötigen Dateien werden übersprungen und im Ergebnis genannt
- `kontext.json` – optional, Antworten der lesenden Werkzeuge: `buchungen` (Nummer → bestehende Buchung), `reisen` (Liste mit `id`, `von`, `bis`), `flughafen` (Code → Name)

Optional in `erwartet.json`, nur dann bewertet: `zeitzone` an `abflug` und `ankunft` (z. B. `"+09:00"`), dazu `duplikat` (`true`/`false`) und `reise` (Kennung oder `null`) je Buchung. Die beiden letzten zählen nur mit T1. `auch_richtig` nennt je Feld weitere richtige Schreibweisen, z. B. `{"abflug.ort": ["Frankfurt"]}`; Leerzeichen und Großschreibung sind immer egal.

Echte Dokumente liegen **lokal oder auf dem NAS**, nie im Repo. `cases/beispiel-flug` ist ein synthetischer Platzhalterfall zum Testen des Werkzeugs.

## Aufruf

```
python3 runner.py --cases cases --model qwen3.5:4b --arch A2 --tools T0 --ctx 4096
```

Ergebnisse landen als JSON in `results/` (gitignoriert). Eine Zeile je Fall: Feldtreffer, vollständig korrekt, Halluzinationen, Dauer, Rohantwort.

## Bewertung

- `vollstaendig_korrekt`: Buchungen, bei denen alle erwarteten Felder stimmen (Hauptkennzahl).
- `feldtreffer`: Anteil der richtigen Felder. Ein zu Recht leeres Feld zählt als richtig.
- `fehlende_buchungen`, `ueberzaehlige_buchungen`: nicht gefunden bzw. erfunden oder doppelt.
- `halluzinationen`: falsche Werte, die auch nicht im Eingabetext stehen (Daten auch in üblichen Schreibweisen gesucht). Bei E3 leer, weil es keinen Text zum Vergleichen gibt.
- `zeitzone`, `duplikat`, `reise`: richtig/bewertet.
- `sekunden`: Summe aller Aufrufe eines Falls. `kontext_voll`: Die Eingabe füllt das Fenster, vermutlich hat Ollama Text abgeschnitten.

Ergebnisse von vor dieser Fassung sind nicht vergleichbar: Leere Felder zählten als falsch, und T1 antwortete ohne Schema.

T1 geht nur mit Modellen, die in Ollama Werkzeuge unterstützen; `gemma3:4b` gehört nicht dazu.

Tests ohne Modell: `python3 -m unittest test_runner` in diesem Ordner.
