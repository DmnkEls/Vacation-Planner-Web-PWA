# Sprachmodell-Warteschlange: ein Lauf bis alles fertig ist

Befund vom Rollout `18306e3` (NAS-Messung): Ein älterer Auftrag (51 min) hat den 10-Minuten-Lauf aufgebraucht, der neue
Packlisten-Auftrag blieb bis zum nächsten Anstoß liegen.

- Ein Lauf, den ein neuer Auftrag anstößt, arbeitet jetzt **alles Offene ab** und liest die Warteschlange nach jedem
  Durchgang neu (Aufträge, die währenddessen dazukommen, werden mitgenommen). Das Fenster `app.notes.immediate-minutes`
  entfällt. Der Nachtlauf bleibt bis `app.notes.last-hour` begrenzt.
- Packliste: Die App fragt erst alle 20 s (10 Minuten), danach jede Minute (bis 3 Stunden), solange die Seite offen ist.
  Vorher blieb der Warte-Hinweis nach 10 Minuten stehen, ohne dass noch nachgefragt wurde.
- Kosten: Der Platzhalter hat jetzt denselben Außenabstand wie die Saldo-Karte (`mt-5`); damit entfällt der Restsprung
  (CLS 0,017 → 0 erwartet).
- Log beim Import: Präfix nicht mehr doppelt.
