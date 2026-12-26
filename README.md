# Vacation Planner

[![CI](https://github.com/DmnkEls/Vacation-Planner-Web-PWA/actions/workflows/ci.yml/badge.svg)](https://github.com/DmnkEls/Vacation-Planner-Web-PWA/actions/workflows/ci.yml)
![Lizenz: proprietär](https://img.shields.io/badge/Lizenz-proprietär-lightgrey)

Urlaub gemeinsam planen – als installierbare App fürs Handy (PWA), selbst betrieben auf dem eigenen NAS.
Die App ist aus einem Lernprojekt zu Software-Architektur (modularer Monolith, ADRs, Outbox) entstanden. Sie wird
bereits im Alltag genutzt und soll bald für einen kleinen, ausgewählten Kreis freigeschaltet werden.

## Was die App kann

**Planen und teilen**
- Reisen von der Idee bis zur Buchung, mögliche Zeiträume abstimmen, per Einladung teilen (Rollen OWNER, EDITOR,
  Betrachter; bewusst ohne Echtzeit-Co-Editing)
- Unterkünfte vergleichen und buchen, An- und Abreise mit Flughafen-Verzeichnis und Ortszeiten, Tagesplan mit
  Aktivitäten
- Packlisten mit Vorlagen, Fristen mit Erinnerung per Push, Urlaubstage und Brückentage

**Geld**
- Budget, Ausgaben, Kostenverteilung („wer schuldet wem“), automatischer Sparplan
- Preise immer in Ortswährung, zusätzlich umgerechnet in eine Wunschwährung (Kurse der EZB)

**Unterwegs**
- Wetter je Reisetag (morgens, mittags, abends), für ferne Tage eine klar gekennzeichnete Schätzung aus Vorjahren
- Restaurants und Unternehmungen in der Nähe mit Filtern, Kurzinfos aus Wikipedia, Reise-Briefing je Land
  (Steckdose, Notruf, Trinkgeld, Wikivoyage)
- Reisekarte: geplante Orte je Tag, Ideen einplanen, Route des Tages mit „In Google Maps öffnen“
- Offline nutzbar: Cache und Warteschlange in IndexedDB, Abgleich beim nächsten Netz

**Mit lokalem Sprachmodell (optional)**
- Speisekarten nach Rubrik mit deutschen Namen, Steckbriefe für Orte, Verhaltensregeln je Land, Packvorschläge
- **Buchung importieren:** Bestätigung für Flug, Bahn, Fähre, Unterkunft, Tickets oder Mietwagen an die App teilen
  (Mail, PDF, Scan, Foto) – nach der Push-Nachricht prüfst Du die Angaben neben dem Beleg, erst dann stehen sie in der Reise
- Läuft nachts bzw. im Hintergrund auf dem NAS (Ollama, qwen3.5:4b). Das Modell liest, ordnet zu und übersetzt; gezeigt
  wird nur, was feste Regeln an der Quelle belegen ([ADR-0029](docs/adr/0029-modell-liest-regeln-belegen.md)). Ohne
  Modell funktioniert alles andere unverändert.

## Screenshots

| Reisen | Reiseübersicht | Kosten |
|:---:|:---:|:---:|
| <img src="docs/screenshots/reisen.png" alt="Reiseliste" width="230"> | <img src="docs/screenshots/reiseuebersicht.png" alt="Reiseübersicht" width="230"> | <img src="docs/screenshots/kosten.png" alt="Kostenübersicht" width="230"> |

<sub>Beispieldaten aus dem Mock-Modus.</sub>

## Stack

| Schicht | Technologie |
|---|---|
| Backend | Java 25 · **Spring Boot 4** (Spring Framework 7, Hibernate 7) · Spring AI 2.0 |
| Frontend | **Vue 3 PWA** (Mobile-First) · Vite · TypeScript · Tailwind v4 |
| Messaging | **Outbox-Pattern**, Zustellung prozessintern (ADR-0014) |
| Auth | **Keycloak** (OIDC, PKCE) |
| DB | **PostgreSQL 18**, ein Schema je Modul |
| Externe Daten | Open-Meteo, EZB, OpenStreetMap (Overpass, Nominatim, Karte über OpenFreeMap/MapLibre), OSRM und Valhalla (Autorouten), Wikidata/Wikipedia/Wikivoyage |
| KI (optional) | Ollama (qwen3.5:4b), Tesseract für Scans |
| Betrieb | Docker Compose als **Portainer-Stack** auf dem NAS · Images in ghcr.io · Web Push · Sentry |

Architektur und Begründungen: [`docs/architecture/overview.md`](docs/architecture/overview.md) und die
[ADRs](docs/adr/README.md).

## Architektur in Kürze

- **Modularer Monolith:** Fachmodule (`trips`, `accommodation`, `itinerary`, `expenses`, `budget`, `costsplit`,
  `savings`, `packing`, `activities`, `deadlines`, `leave`, `collaboration`, `notifications`, `integrations`) als
  Maven-Module mit eigenem DB-Schema.
- **Kopplung nur über `common`:** Ports und Domain-Events (Outbox); ArchUnit prüft, dass sich Module nicht direkt
  kennen.
- **Externe Quellen und Sprachmodell nur im Modul `integrations`**, abgesichert mit Circuit Breaker, Retry, Caches und
  – für Abrufe fremder Websites – einem Schutz, der nie ins Heimnetz greift.
- **Dokumentation zuerst:** Entscheidungen als ADR, jeder PR erklärt das „Warum“.

## Betrieb auf dem NAS

Alles läuft über Portainer-Stacks mit benannten Volumes, nichts wird von Hand auf dem NAS eingerichtet.

- App-Stack: [`infra/docker/nas/docker-compose.yml`](infra/docker/nas/docker-compose.yml)
- Sprachmodell (optional): eigener Stack [`infra/docker/nas/ollama-stack.yml`](infra/docker/nas/ollama-stack.yml),
  im App-Stack `LLM_ENABLED=true` und `LLM_URL=http://<NAS-IP>:11434`
- Updates: neues Image per „Update the stack“ mit „Re-pull image“; die App lädt neue Versionen von selbst
- Anleitung: [`docs/runbooks/nas-deployment.md`](docs/runbooks/nas-deployment.md)

> Stacks aus dem **Web editor** übernehmen Änderungen an der Compose-Datei nicht von selbst – neue Zeilen (z. B.
> Umgebungsvariablen) dort nachtragen.

## Lokal entwickeln

Voraussetzungen: Docker, JDK 25, Node 22.

```bash
# Infra (Postgres, Keycloak, Mailpit)
cp infra/docker/.env.example infra/docker/.env
docker compose --env-file infra/docker/.env -f infra/docker/docker-compose.yml up -d

# Frontend mit Beispieldaten, ohne Backend
cd apps/frontend && npm install && VITE_AUTH_MODE=mock npm run dev

# Doku-Site
npm install && npm run docs:serve
```

Details: [`docs/runbooks/local-setup.md`](docs/runbooks/local-setup.md).

## Repository

```
apps/      backend (Maven-Multi-Module) · frontend (Vue PWA)
infra/     docker (Compose, NAS-Stacks, Keycloak) · runner-nas (CI-Runner)
docs/      architecture · adr · modules · runbooks · changelog (mkdocs-Site)
.github/   CI/CD · PR-Template · CODEOWNERS
```

## Entwicklung und Konventionen

- **Conventional Commits** (`feat:`, `fix:`, `docs:` …) für den PR-Titel, er wird beim Squash-Merge zur Commit-Nachricht
- **Ein PR je zusammenhängendem Feature**, Squash-Merge; jeder PR mit „Warum“-Abschnitt
  ([PR-Template](.github/pull_request_template.md))
- **CI:** Backend-Tests und Integrationstests (Testcontainers), Frontend-Tests, Smoke-Test des NAS-Stacks; auf `main`
  zusätzlich Screenshots und Barrierefreiheit (axe). Nur geprüfte Images werden veröffentlicht.
- **OpenAPI** (`apps/backend/openapi.json`) muss exakt zum Backend passen; Frontend-Typen per `npm run gen:api`

## Status

Die App läuft auf dem eigenen NAS und wird im Alltag genutzt. Als Nächstes folgt eine Freigabe für einen kleinen,
ausgewählten Nutzerkreis. Weiterentwicklung über GitHub-Issues; Änderungen je Feature unter
[`docs/changelog/`](docs/changelog/).

## Lizenz

Proprietär. Alle Rechte vorbehalten, siehe [LICENSE](LICENSE). Der Quellcode dient der Dokumentation und dem
Einblick; eine Nutzung, Vervielfältigung oder Weitergabe braucht die ausdrückliche Zustimmung des Urhebers.
