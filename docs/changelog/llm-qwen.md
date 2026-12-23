# Sprachmodell: qwen3.5:4b für alle Aufgaben

- **Ein Modell für alles:** Standard ist jetzt `qwen3.5:4b` statt `gemma3:4b` (Vergleich in #60). Es ist gleich groß
  (3,3 GB). Auf dem NAS schreiben beide rund 0,9 Token/s; für Speisekarten braucht `qwen3.5:4b` wegen längerer
  Antworten etwa 40 % mehr Zeit (5 Zeilen: 454 statt 320 s, je ein Durchgang).
- **Kein lautes Denken:** Die App schaltet es bei jeder Anfrage ab. Sonst verbraucht das Modell damit die erlaubte
  Antwortlänge und die Antwort bleibt leer. **Deshalb erst diese Version einspielen, dann `LLM_MODEL` umstellen.**
- **Buchungsimport:** Flüge, Fahrten und Tickets dürfen im Antwort-Schema nicht mehr ohne Tag, Zeit und Ort stehen.
  Gemessen mit 28 Buchungen: nicht erkannt 6 statt 17, ganz richtig 11 statt 9; `gemma3:4b` kommt auf 6 und 8.
- **Speisekarten:** Die Rubriken stimmen gleich oft. Portugiesische, italienische und kroatische Namen lässt das Modell
  meist unübersetzt, einzelne Übersetzungen sind falsch. Eine strengere Anweisung führte zu erfundenen Gerichten und wurde deshalb nicht übernommen.
