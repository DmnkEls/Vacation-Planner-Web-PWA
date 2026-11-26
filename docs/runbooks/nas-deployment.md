# Vacation Planner auf dem NAS (Portainer)

Anleitung, um die App als fertigen Stack auf einem NAS mit Portainer zu betreiben.
Es werden nur fertige Images gezogen, auf dem NAS wird nichts gebaut.

## Überblick

Bei jedem Push auf `main` baut der Workflow `publish-images.yml` drei Images für `amd64`
und legt sie in der GitHub Container Registry ab:

| Image | Inhalt |
|---|---|
| `ghcr.io/dmnkels/vacation-planner-backend` | Spring-Boot-Backend |
| `ghcr.io/dmnkels/vacation-planner-frontend` | Vue-PWA und Gateway in einem Image: nginx mit HTTPS (selbst signiert) und Routing |
| `ghcr.io/dmnkels/vacation-planner-keycloak` | Keycloak mit vorkonfiguriertem Realm |

Tags: `latest` und der Commit-Hash (`<sha>`).

Der Stack liegt in `infra/docker/nas/docker-compose.yml`. Er enthält zusätzlich Postgres (App) und
Postgres (Keycloak). Alle Daten liegen in benannten Volumes.

## Voraussetzungen

- Docker/Portainer auf dem NAS, mit Internetzugang zu `ghcr.io`.
- CPU-Architektur `amd64` (x86_64), wie bei einer NAS.
- Etwa 2 GB freier RAM (Keycloak ca. 1 GB, Backend ca. 768 MB).

## 1. Images zugänglich machen

GHCR-Pakete sind standardmäßig **privat**. Eine der beiden Möglichkeiten:

- **Pakete öffentlich stellen:** GitHub → Profil → Packages → jedes der vier Pakete → Package settings →
  Change visibility → Public. Danach braucht Portainer keine Zugangsdaten.
- **Zugang in Portainer hinterlegen:** GitHub → Settings → Developer settings → Personal access tokens →
  Token mit Recht `read:packages`. In Portainer unter Registries → Add registry → Custom registry:
  `ghcr.io`, Benutzername = GitHub-Name, Passwort = Token.

Speicher und Datentransfer für Container-Images in GHCR sind derzeit kostenlos, auch bei privaten
Paketen (Stand November 2026; GitHub kündigt eine Abrechnung mindestens einen Monat vorher an).

## 2. Stack anlegen

1. Portainer → Stacks → Add stack → Web editor.
2. Inhalt von `infra/docker/nas/docker-compose.yml` einfügen.
3. Unter „Environment variables" die Werte aus `infra/docker/nas/.env.example` eintragen:

| Variable | Pflicht | Bedeutung |
|---|---|---|
| `APP_HOST` | ja | IP oder Hostname des NAS, z. B. `192.168.1.20` (für das Zertifikat) |
| `APP_URL` | ja | Vollständige URL wie im Browser, z. B. `https://192.168.1.20:8443` |
| `DB_PASSWORD` | ja | Passwort der App-Datenbank |
| `KC_DB_PASSWORD` | ja | Passwort der Keycloak-Datenbank |
| `KEYCLOAK_ADMIN_PASSWORD` | ja | Passwort des Keycloak-Admins |
| `HTTP_PORT` | nein | Standard `8095` |
| `HTTPS_PORT` | nein | Standard `8443` |
| `KEYCLOAK_ADMIN` | nein | Standard `admin` |
| `IMAGE_PREFIX` | nein | Standard `ghcr.io/dmnkels` |
| `IMAGE_TAG` | nein | Standard `latest`, für feste Versionen den Commit-Hash |

Passwörter erzeugst du mit `openssl rand -base64 24`.

4. „Deploy the stack". Der erste Start dauert einige Minuten, weil Keycloak seinen Realm importiert.

## 3. HTTPS

Die Anmeldung nutzt PKCE im Browser und braucht einen sicheren Kontext, also HTTPS. Zwei Wege:

- **Selbst signiertes Zertifikat (Standard):** Das Frontend-Image erzeugt es beim ersten Start für `APP_HOST`
  (gespeichert im Volume `gateway-certs`). Rufe `https://<NAS>:8443` auf und bestätige die Warnung. Auf
  dem Handy muss das Zertifikat ggf. zusätzlich als vertrauenswürdig installiert werden, damit die PWA
  installierbar ist.
- **Reverse-Proxy des NAS (empfohlen für Zugriff von außen):** Proxy leitet auf den HTTP-Port (`8095`)
  weiter und terminiert TLS mit einem echten Zertifikat. `X-Forwarded-Proto` und `X-Forwarded-Host`
  müssen gesetzt sein. `APP_URL` ist dann die öffentliche HTTPS-Adresse, z. B. `https://urlaub.example.de`.

`APP_URL` muss exakt der Adresse im Browser entsprechen, sonst lehnt Keycloak den Login ab
(„Invalid redirect URI"). Nach einer Änderung muss der Keycloak-Container mit neuem Realm-Import laufen,
siehe Abschnitt „Fehlersuche".

## 4. Erster Start

1. `https://<NAS>:8443` öffnen.
2. Es gibt **keine Testnutzer**. Auf der Login-Seite „Registrieren" wählen und ein Konto anlegen.
3. Die Keycloak-Verwaltung ist unter `https://<NAS>:8443/auth/` erreichbar (Benutzer `KEYCLOAK_ADMIN`).

Die Registrierung ist offen. Wenn die App aus dem Internet erreichbar ist, schalte sie in der
Keycloak-Verwaltung ab (Realm `vacation-planner` → Realm settings → Login → „User registration" aus)
und lege Nutzer dort selbst an.

## 5. Update

1. Portainer → Stacks → `vacation-planner` → „Pull and redeploy" (Option „Re-pull images" aktivieren).
2. Datenbank-Migrationen laufen beim Start des Backends automatisch (Flyway).

Für reproduzierbare Stände setze `IMAGE_TAG` auf einen Commit-Hash aus der Actions-Übersicht.

## 6. Backup

Zu sichern sind die Volumes:

| Volume | Inhalt |
|---|---|
| `app-db` | Reisen, Ausgaben, Packlisten |
| `kc-db` | Nutzer und Keycloak-Konfiguration |
| `gateway-certs` | Selbst signiertes Zertifikat |

Datenbank-Dump im laufenden Betrieb (Containernamen in Portainer prüfen):

```sh
docker exec <stack>-app-db-1 pg_dump -U vacation vacation > vacation.sql
docker exec <stack>-kc-db-1 pg_dump -U keycloak keycloak > keycloak.sql
```

## Fehlersuche

| Symptom | Ursache und Abhilfe |
|---|---|
| Image kann nicht gezogen werden (`unauthorized`) | Paket ist privat. Abschnitt 1. |
| Login: „Invalid redirect URI" | `APP_URL` stimmt nicht mit der Browser-Adresse überein. Variable korrigieren. Der Realm wird nur beim ersten Start importiert, daher in der Keycloak-Verwaltung unter Clients → `vacation-frontend` die URIs anpassen oder das Volume `kc-db` löschen (löscht alle Nutzer). |
| Login-Seite lädt nicht / Crypto-Fehler | Seite wird über HTTP aufgerufen. HTTPS verwenden. |
| `exec format error` | Falsche CPU-Architektur. Prüfen, ob das Image Multi-Arch ist (`docker manifest inspect`). |
| Backend startet nicht | Logs in Portainer prüfen. Meist falsches `DB_PASSWORD` nach nachträglicher Änderung: Das Passwort der bestehenden Datenbank ändert sich dadurch nicht. |
| Port belegt | `HTTP_PORT` und `HTTPS_PORT` anpassen. |

## Lokal testen

Dasselbe wie in CI, ohne NAS:

```bash
docker build -t local/vacation-planner-backend:ci apps/backend
docker build -t local/vacation-planner-frontend:ci apps/frontend
docker build -t local/vacation-planner-keycloak:ci infra/docker/keycloak-image
infra/docker/nas/smoke-test.sh
```

`smoke-test.sh` belegt für den Lauf die Ports 8095 und 8443. Sind sie belegt, andere angeben:
`HTTP_PORT=18095 HTTPS_PORT=18443 infra/docker/nas/smoke-test.sh`.

## Was die CI prüft

Der Job „NAS-Stack startet (Smoke-Test)" baut die Images und führt `infra/docker/nas/smoke-test.sh`
aus:

1. **Erster Start auf leeren Volumes:** Health-Endpoint, Frontend, 401 auf der API ohne Token,
   Keycloak-Issuer (auch hinter einem Reverse-Proxy), Übernahme von `APP_URL` in den Realm,
   Registrierung, Login per PKCE, Trip anlegen.
2. **Neustart mit erhaltenen Volumes:** Konto, Trip und Zertifikat sind noch da.
3. **Hinter einem Reverse-Proxy:** Anmeldung und API über den HTTP-Port, mit den Headern eines
   solchen Proxys.

Die Images dieses Stands werden parallel dazu vom Workflow „Images veröffentlichen" nach GHCR
geschoben. Gebaut wird nur `amd64`.
