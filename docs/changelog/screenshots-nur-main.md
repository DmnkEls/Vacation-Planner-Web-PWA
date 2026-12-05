# Screenshots und a11y nur noch auf main

- Der Frontend-Job erstellt Screenshots und prüft a11y nur noch nach einem Merge auf `main`. Bei PRs laufen
  Build, API-Typen und Unit-Tests – das spart auf dem NAS rund 15 Minuten je PR.
- Ein Fehler in Screenshots oder a11y fällt damit erst auf `main` auf und wird im nächsten PR behoben.
