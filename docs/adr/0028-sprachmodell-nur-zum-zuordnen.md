# 0028. Lokales Sprachmodell nur zum Zuordnen, nie für harte Fakten

- **Status:** Angenommen. Wie Belege gelesen und Ergebnisse geprüft werden, regelt [ADR-0029](0029-modell-liest-regeln-belegen.md); Betrieb und Port gelten weiter.
- **Datum:** 2026-12-06
- **Entscheider:** DmnkEls

## Kontext

Einige Aufgaben lassen sich mit Regeln allein nicht gut lösen: Speisekarten in fremden Sprachen nach Rubrik ordnen,
Reiseführer-Abschnitte zusammenfassen, in einer Buchungsbestätigung erkennen, welches Datum der Check-in ist. Ein
Cloud-Modell kommt nicht in Frage (Kosten, Daten verlassen das Heimnetz). Auf dem NAS läuft nur ein kleines Modell auf
der CPU – langsam und nicht fehlerfrei. Daten, Uhrzeiten, Preise, Codes und Nummern sind genau die Werte, bei denen
ein erfundener Wert Schaden anrichtet (falsche Abflugzeit, falscher Betrag).

## Entscheidung

- **Ollama mit qwen3.5:4b** als eigener Portainer-Stack (`infra/docker/nas/ollama-stack.yml`), angebunden über
  **Spring AI 2.0** hinter dem Port `TextUnderstanding`. Modell per `LLM_MODEL` tauschbar, standardmäßig aus.
- **Nur asynchron:** nachts (Speisekarten, Steckbriefe, Verhaltensregeln, Packvorschläge) oder als Hintergrundauftrag
  mit Push (Buchung importieren). Nie im Request-Pfad.
- **Nur wo Regeln nicht reichen.** Was deterministisch geht (Schulden, Fristen, Klima, Länderdaten), bleibt Code.
- **Harte Fakten nie aus dem Modell:** Regeln finden Daten, Uhrzeiten, Beträge, Codes und Nummern und geben ihnen
  Kennungen; das Modell darf per JSON-Schema mit `enum` nur auf diese Kennungen zeigen. Freie Texte (Namen, Adressen)
  übernimmt der Code nur, wenn sie wörtlich in der Quelle stehen; Zusammenfassungen mit Ziffern werden verworfen.
- **Immer prüfbar:** Ergebnisse sind als maschinell gekennzeichnet; gelesene Buchungen stehen
  erst nach der Prüfung durch den Nutzer in der Reise.

## Alternativen (betrachtet)

- **Cloud-Modell:** besser, aber Kosten und Daten außer Haus.
- **Größeres lokales Modell:** auf dem NAS zu langsam (Messung in #46).
- **Modell liest Zahlen selbst (auch per Vision):** einfacher, aber erfundene Ziffern wären nicht erkennbar.
- **Eigener HTTP-Adapter statt Spring AI:** schlanker, aber langfristig weniger austauschbar.

## Konsequenzen

- Ohne Sprachmodell funktioniert alles; es fehlen nur die Zusätze (bzw. beim Import mehr Handarbeit).
- Prüfregeln liegen im Code und sind ohne Modell testbar; das Modell selbst wird in der CI nicht aufgerufen.
- Ein besseres Modell lässt sich ohne Codeänderung einsetzen; die Prüfregeln bleiben.
