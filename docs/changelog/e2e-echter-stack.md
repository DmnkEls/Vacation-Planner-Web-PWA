# Ende-zu-Ende-Test gegen den echten Stack (#81)

- `infra/docker/nas/e2e-smoke.mjs` prüft im Browser (Playwright, Chromium) gegen den gestarteten NAS-Stack:
  Anmeldung über die echte Keycloak-Seite, Trip öffnen, Packlisteneintrag anlegen, offline abhaken (Warteschlange),
  wieder online (Sync), neu laden – der Haken kommt vom Server. Dazu: keine JavaScript-Fehler.
- Läuft im CI-Job „NAS-Stack startet“ nach Phase 1 mit dem dort angelegten Testkonto (`SMOKE_E2E=1`). Bei einem
  Fehler hängt ein Screenshot als Artefakt `e2e-fehler` am Lauf.
- Hintergrund: Screenshots und a11y-Prüfung laufen gegen die Mock-API; Abweichungen zwischen Mock und Backend und
  Fehler im Zusammenspiel mit Keycloak fielen bisher erst auf dem NAS auf.

## Gefunden beim ersten Lauf

- **Online Angelegtes ließ sich danach offline nicht ändern.** Erfolgreiche Änderungen mit Verbindung landeten
  nicht im gemerkten Stand (Cache). Wer online einen Packlisteneintrag anlegte und ihn später offline abhakte,
  bekam „Dafür brauchst du eine Internetverbindung“. Jetzt zieht der Client den Cache nach jeder erfolgreichen
  Änderung mit (und ersetzt die Platzhalter-ID durch die vom Server).
