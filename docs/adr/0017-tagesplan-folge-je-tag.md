# 0017. Tagesplan: Folge je Tag als ganze Liste speichern

- **Status:** Vorgeschlagen
- **Datum:** 2026-11-28
- **Entscheider:** DmnkEls

## Kontext

Aktivitäten (#23) stehen je Reisetag in einer Reihenfolge, die die Nutzer bestimmen – später auch Strecken und
Unterkunft (#20, #21). Zwei Mitreisende können denselben Tag gleichzeitig umsortieren, offline (ADR-0013) oder in
einer leicht veralteten Liste. Einzelne Aufrufe wie „eine Aktivität um eine Stelle verschieben“ wirken auf
Nachbarn, die der Aufrufer vielleicht gar nicht mehr sieht: Legt jemand neu an Platz 2 an, während ein anderer
dorthin verschiebt, stehen zwei Einträge auf einem Platz oder einer springt zurück.

## Entscheidung

- Die Folge ist eine Eigenschaft des **Tages**, nicht des einzelnen Eintrags: `PUT /api/v1/trips/{tripId}/activities/order`
  erhält `{ date, ids }` und muss **genau** die Aktivitäten dieses Tages enthalten – keine fehlt, keine fremde,
  keine doppelt.
- Einträge **mit Uhrzeit** stehen nach Uhrzeit vorab; die gespeicherte Folge ordnet die **Ideen** (ohne Uhrzeit)
  darunter.
- Passt die Liste nicht (veraltet oder lückenhaft), kommt **422** („Die Reihenfolge passt nicht zu den Aktivitäten
  dieses Tages – bitte neu laden.“) statt einer geratenen Korrektur.
- Speicherbild: `position` je Eintrag, fortlaufend in Reihenfolge der `ids`; neue Einträge kommen ans Ende ihres
  Tages.

## Alternativen (betrachtet)

| Option | Pro | Contra |
|---|---|---|
| A (gewählt): ganze Tagesfolge in einem Aufruf | ein Schritt, nie halb umsortiert; der Client braucht keine Nachbarn zu kennen; Konflikte werden sichtbar | Body wächst mit der Tageslänge; bei parallelen Änderungen verliert der Zweite und lädt neu |
| B: Einzelschritt (eine Aktivität um eine Stelle) | kleiner Aufruf | wirkt auf Nachbarn, die der Aufrufer evtl. nicht kennt → doppelte oder übersprungene Plätze |
| C: `newPosition` für einen Eintrag | flexibel | Lücken und Doppelbelegung bei parallelen Änderungen; Korrektur nur durch Neu-Nummerieren aller |
| D: Ordnungszahl als Bruch („a/b zwischen Nachbarn“) | keine Kollisionen | Brüche werden bei jedem Umsortieren länger; irgendwann ist Neu-Nummerieren nötig, in der DB unleserlich |

## Konsequenzen

- **Positiv:** Die Reihenfolge bleibt nachvollziehbar; Konflikte werden gemeldet statt geraten; offline kann die
  Liste eines Tages als eine Operation nachgereicht werden.
- **Negativ / Risiken:** Lange Tage erzeugen größere Anfragen (höchstens 200 Aktivitäten je Reise); wer parallel
  zu jemand anderem umsortiert, muss einmal neu laden.
- **Folgen:** Die Oberfläche sendet nach jedem Verschieben die komplette Tagesliste (mit Uhrzeit zuerst, Ideen in
  der gewählten Folge). Mock-API und Integrationstest bilden die Regel ab (Umsortieren, unvollständige Liste → 422,
  Wechsel des Reisetags).

## Referenzen

- Issue #23 (Aktivitäten je Reisetag), Epic #14
- ADR-0013 (Offline-first), ADR-0015 (externe Datenquellen: Kurse werden erfasst, nicht geladen)
