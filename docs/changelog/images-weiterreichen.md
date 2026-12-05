# Images werden nach der CI nicht mehr neu gebaut

- Der Smoke-Test baut die drei Images ohnehin und prüft sie im laufenden Stack. Auf `main` legt er sie jetzt als
  `ci-<sha>` in die GitHub Container Registry; „Images veröffentlichen“ setzt danach nur noch die Tags `<sha>` und
  `latest` darauf. Damit landet auf dem NAS genau das geprüfte Image, und ein Neubau entfällt.
- Gebaut wird wie vorher mit frischen Basis-Images, dem Commit für Sentry und dem Quell-Label.
- Gibt es kein `ci-<sha>` (nur Doku geändert) oder läuft der wöchentliche Neubau, wird wie bisher gebaut.
