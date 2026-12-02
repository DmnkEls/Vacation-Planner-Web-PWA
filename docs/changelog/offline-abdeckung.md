# Mehr Änderungen offline (#76, Teil 1)

- **Aktivitäten** lassen sich offline anlegen, bearbeiten und löschen. Die lokale Antwort ergänzt, was sonst der
  Server ableitet: Position, Reisewährung, Betrag in Reisewährung (Betrag × Kurs).
- **Strecken** lassen sich offline anlegen, bearbeiten und löschen. Abfahrts- und Ankunftstag kommen aus den
  Zeitpunkten (Ortszeit), die Kosten stehen wie beim Server als eigenes Objekt; die Liste bleibt nach Abfahrt sortiert.
- **Unterkunfts-Optionen** lassen sich offline löschen. Anlegen und Bearbeiten brauchen weiter eine Verbindung,
  weil der Server Preise je Nacht und Summen rechnet.
- Noch nicht: Kostenpositionen (die Antwort enthält Summen der ganzen Reise) und der Wechsel des Speichers von
  `localStorage` zu IndexedDB – beides bleibt in #76 offen.
