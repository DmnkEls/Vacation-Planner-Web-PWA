# Prüfung der Commit-Nachrichten entfernt

- **commitlint** entfällt: der GitHub-Job, der Git-Hook, die Konfiguration und die Pakete. Aus den Kürzeln `feat:` und `fix:`
  wird hier nichts erzeugt, und geprüft wurden die einzelnen Commits, nicht der PR-Titel, der beim Squash-Merge bleibt.
- Titel beginnen weiter mit `feat:`, `fix:` …, nur ohne Prüfung. Die Sicherheits-Checks vor dem Commit bleiben.
