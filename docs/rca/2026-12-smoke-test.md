# RCA: „NAS-Stack startet (Smoke-Test)“ schlägt immer wieder fehl

**Zeitraum:** 05.–07.12.2026 · **Fehlschläge:** 10 · **Stand:** Maßnahmen umgesetzt (siehe unten)

## Was der Test tut

Baut die Images genau wie veröffentlicht, startet den NAS-Stack, wartet per `docker compose up --wait` auf alle
Healthchecks und prüft dann HTTP-Antworten, Anmeldung und einen Ende-zu-Ende-Lauf im Browser – auch nach Neustart.
Er ist damit der einzige Job, der Backend-Build, Keycloak, Frontend und Browser zusammen sieht; deshalb landen dort
sehr unterschiedliche Fehler.

## Die 10 Fehlschläge nach Ursache

| # | Ursache | Anzahl | Echter Fehler? |
|---|---|---|---|
| A | Kompilierfehler im Backend (Lambda erfasst nicht effektiv finale Variable) – das Image baut nicht | 2 | ja, im Code |
| B | Keycloak 26.8 meldet „gesund“, obwohl er noch startet → Prüfungen bekommen 503 „Bootstrap in progress“ | 2 | ja, im Healthcheck |
| C | Neuer Readiness-Healthcheck fragt den falschen Pfad (`/health/ready` statt `/auth/health/ready`) → nie gesund, Abbruch nach 5 min | 1 | ja, im Healthcheck |
| D | Ende-zu-Ende „Eintrag anlegen“ / „Offline abhaken“: Zähler bzw. Online-Status zu früh gelesen | 3 | ja, im Frontend (vor #127) |
| E | Readiness-Healthcheck prüft nur „Antwort enthält `"UP"`“ – das steht auch in der Down-Antwort (Unterprüfung „Graceful Shutdown“) → zu früh gesund, erneut 503 | 1 | ja, im Healthcheck |
| F | Erste Korrektur dazu vergleicht `^{"status":"UP"` am Zeilenanfang – die Antwort steht aber mehrzeilig mit Leerzeichen (`"status": "UP"` in eigener Zeile) → nie gesund, Abbruch nach 5 min | 1 | ja, im Healthcheck |

Keiner der Fehlschläge war Zufall der Infrastruktur (Netz, Speicher, Runner). Der Test hat jedes Mal einen echten
Fehler gefunden – nur zeigt er ihn schlecht: Bei A steht ein Build-Fehler mitten im Log, bei B/C/E/F nur
„application not healthy“ bzw. „Status 503“.

## Ursachen dahinter

1. **Healthcheck prüfte „Port offen“ statt „bereit“ (B).** Bis Keycloak 26.0 öffnete der Port erst, wenn alles fertig
   war; seit 26.8 öffnet er früh und antwortet bis zum Ende des Bootstraps mit 503. Der Fehler lag also schon immer im
   Healthcheck und wurde durch das Update sichtbar.
2. **Annahme über den Management-Pfad ungeprüft (C).** `KC_HTTP_RELATIVE_PATH=/auth` gilt auch für den
   Management-Port. Lokal ließ sich das nicht ausprobieren (kein Docker-Daemon, kein Zugriff auf quay.io).
3. **Code ging ungetestet in den PR (A, C).** In der Arbeitsumgebung von Claude ist Maven Central gesperrt; das Backend
   lässt sich dort nicht bauen. Kompilierfehler fallen erst in der CI auf – und weil der Backend-Job auf dem NAS in der
   Warteschlange steht, zuerst im Smoke-Test auf ubuntu.
4. **E2E-Tests lasen Zustand, bevor er feststand (D).** In #127 behoben (Zähler bei Start und Ende, Online-Status nach
   jeder Antwort); seitdem nicht wieder aufgetreten.
5. **Zweimal am falschen Antwortformat geprüft (E, F).** `grep '"UP"'` trifft auch die Down-Antwort, weil
   „Graceful Shutdown“ dort „UP“ ist. Die erste Korrektur suchte `^{"status":"UP"` am Zeilenanfang; die Antwort steht
   aber mehrzeilig mit Leerzeichen (`"status": "UP"` in eigener Zeile). Beides war nur an einem nachgebauten Dienst
   geprüft. Jetzt zählt die Statuszeile (200 statt 503), nachgestellt am echten Keycloak 26.8.2 mit Docker-Healthcheck:
   die alte Zeile meldet gesund, sobald der Management-Port öffnet (im Smoke-Test 15 s vor dem Ende des Bootstraps),
   die neue erst danach.

## Maßnahmen

| Maßnahme | Wirkung | Status |
|---|---|---|
| Keycloak-Healthcheck fragt `/auth/health/ready` (Rückfall `/health/ready`) und wertet nur die Statuszeile aus (200 = bereit) | B, C, E, F | umgesetzt |
| Healthchecks am echten Image prüfen (lokal im Docker, als echter Docker-Healthcheck), nicht an einem nachgebauten Dienst | E, F | Arbeitsregel |
| Smoke-Test gibt bei Abbruch die letzten Healthcheck-Ergebnisse jedes Containers aus | schnellere Diagnose | umgesetzt |
| Annahmen über fremde Software (Pfade, Startverhalten) vor dem PR in der Doku der Version nachlesen und im Commit nennen | C | Arbeitsregel |
| Kompilierprüfung früh: `mvn -q -o compile` als schneller Schritt vor dem Image-Build bzw. ein kleiner Compile-Job auf ubuntu | A wird in Minuten statt in einer Stunde sichtbar, mit klarer Meldung | vorgeschlagen, Entscheidung offen |
| Portainer-Stacks im Web-Editor: Änderungen an Healthchecks dem Betreiber als Block zum Einfügen mitgeben | B auch auf dem NAS | bei jedem Merge |
