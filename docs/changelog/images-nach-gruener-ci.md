# Images erst nach grüner CI (#78)

- „Images veröffentlichen“ startet per `workflow_run` erst, wenn die CI eines Pushes auf `main` grün ist,
  und baut genau den geprüften Commit (`head_sha`). Vorher liefen beide parallel, ein rotes `main` landete
  trotzdem als `:latest` auf dem NAS.
- Läufe laufen nacheinander (`concurrency`), damit ein älterer Lauf `:latest` nicht überschreibt.
- Der Smoke-Test läuft auf `main` bei jedem Push, nicht nur bei Änderungen am Stack: Jeder grüne Stand landet über
  `latest` und Watchtower auf dem NAS.
- Runbook: feste Versionen über `IMAGE_TAG` = Commit-Hash, Update und Rückweg beschrieben (inkl. Hinweis,
  dass Migrationen nur vorwärts laufen).
- Der wöchentliche Neubau (`weekly.yml`) ruft den Workflow weiter direkt auf, nach seinem eigenen Stack-Test.
