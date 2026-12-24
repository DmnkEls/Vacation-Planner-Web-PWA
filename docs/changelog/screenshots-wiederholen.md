# Ein Aussetzer beim Fotografieren hält keine Version mehr auf

- Nach dem Merge von PR 94 fehlte im Screenshot-Schritt auf `main` einmal ein Knopf, der Sekunden vorher noch da war. Der
  Lauf wurde rot, und es gab keine neue Version. Die Ursache ließ sich nicht nachstellen (637 Aufrufe ohne Fehler).
- `scripts/screenshots.mjs` wiederholt ein gescheitertes Bild jetzt einmal in einem frischen Browser-Kontext und meldet das
  als Warnung am Lauf. Scheitert auch der zweite Versuch, wird der Lauf wie bisher rot.
- Bei jedem Fehlschlag stehen Adresse, sichtbarer Text und Fehlermeldungen der Seite im Protokoll. Ein Bild davon liegt als
  `_fehler-….png` auf dem Branch `ci-screenshots`.
