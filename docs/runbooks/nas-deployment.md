# Vacation Planner auf dem NAS (Portainer)

Anleitung, um die App als fertigen Stack auf einem NAS mit Portainer zu betreiben.
Es werden nur fertige Images gezogen, auf dem NAS wird nichts gebaut.

## Überblick

Bei jedem Push auf `main` baut der Workflow `publish-images.yml` drei Images für `amd64`
und legt sie in der GitHub Container Registry ab:

| Image | Inhalt |
|---|---|
| `ghcr.io/dmnkels/vacation-planner-backend` | Spring-Boot-Backend |
| `ghcr.io/dmnkels/vacation-planner-frontend` | Vue-PWA und Gateway in einem Image: nginx mit HTTPS (selbst signiert oder Let's Encrypt) und Routing |
| `ghcr.io/dmnkels/vacation-planner-keycloak` | Keycloak mit vorkonfiguriertem Realm |

Tags: `latest` und der Commit-Hash (`<sha>`). Dazu legt die CI auf `main` die im Smoke-Test geprüften Images als `ci-<sha>` ab; „Images veröffentlichen“ setzt darauf nur noch `<sha>` und `latest` (kein zweiter Bau). `ci-<sha>` ist ein Zwischenstand – für das NAS immer `latest` oder `<sha>` nehmen.

Der Stack liegt in `infra/docker/nas/docker-compose.yml`. Er enthält zusätzlich Postgres (App) und
Postgres (Keycloak). Alle Daten liegen in benannten Volumes. Ein echtes Zertifikat holt auf Wunsch
ein sechster Dienst (`certs`), siehe „Echtes Zertifikat von Let's Encrypt“.

## Voraussetzungen

- Docker/Portainer auf dem NAS, mit Internetzugang zu `ghcr.io`.
- CPU-Architektur `amd64` (x86_64), wie bei den meisten aktuellen NAS-Geräten.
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
| `APP_URL` | ja | Vollständige URL wie im Browser, z. B. `https://192.168.1.20:8443` (ohne `/` am Ende). Das Backend nimmt nur Tokens an, deren Aussteller `APP_URL/auth/realms/vacation-planner` ist |
| `DB_PASSWORD` | ja | Passwort der App-Datenbank |
| `KC_DB_PASSWORD` | ja | Passwort der Keycloak-Datenbank |
| `KEYCLOAK_ADMIN_PASSWORD` | ja | Passwort des Keycloak-Admins |
| `GOOGLE_CLIENT_ID` | nein | „Mit Google anmelden“: Client-ID des OAuth-Clients, siehe unten |
| `GOOGLE_CLIENT_SECRET` | nein | „Mit Google anmelden“: zugehöriges Secret |
| `HTTP_PORT` | nein | Standard `8095` |
| `HTTPS_PORT` | nein | Standard `8443` |
| `KEYCLOAK_ADMIN` | nein | Standard `admin` |
| `KEYCLOAK_ADMIN_CONSOLE` | nein | Keycloak-Verwaltung über das Gateway: `lan` (Standard, nur aus privaten Netzen), `off` (gesperrt), `on`. Siehe „Keycloak-Verwaltung absichern“ |
| `IMAGE_PREFIX` | nein | Standard `ghcr.io/dmnkels` |
| `IMAGE_TAG` | nein | Standard `latest`, für feste Versionen den Commit-Hash |
| `COMPOSE_PROFILES` | nein | `acme` schaltet den Zertifikat-Dienst ein, siehe „Echtes Zertifikat“ |
| `CERT_DOMAIN` | nein | Name, für den das Zertifikat gilt, z. B. `mein-name.duckdns.org` |
| `DUCKDNS_TOKEN` | nein | Token des DuckDNS-Kontos |
| `ACME_CA` | nein | Standard `letsencrypt`; `letsencrypt_test` für Versuche ohne Folgen |
| `ACME_ACCOUNT_EMAIL` | nein | E-Mail-Adresse für Erinnerungen von Let's Encrypt vor Ablauf |
| `ACME_DNSSLEEP` | nein | Feste Wartezeit in Sekunden auf den DNS-Eintrag, statt der automatischen Prüfung |

Passwörter erzeugst du mit `openssl rand -base64 24`.

4. „Deploy the stack". Der erste Start dauert einige Minuten, weil Keycloak seinen Realm importiert.

## 3. HTTPS

Die Anmeldung nutzt PKCE im Browser und braucht einen sicheren Kontext, also HTTPS. Drei Wege:

- **Selbst signiertes Zertifikat (Standard):** Das Frontend-Image erzeugt es beim ersten Start für `APP_HOST`
  (gespeichert im Volume `gateway-certs`). Rufe `https://<NAS>:8443` auf und bestätige die Warnung. Auf
  dem Handy muss das Zertifikat ggf. zusätzlich als vertrauenswürdig installiert werden, damit die PWA
  installierbar ist.
- **Reverse-Proxy des NAS (empfohlen für Zugriff von außen):** Proxy leitet auf den HTTP-Port (`8095`)
  weiter und terminiert TLS mit einem echten Zertifikat. `X-Forwarded-Proto` und `X-Forwarded-Host`
  müssen gesetzt sein. `APP_URL` ist dann die öffentliche HTTPS-Adresse, z. B. `https://urlaub.example.de`.
- **Echtes Zertifikat von Let's Encrypt im Stack (für den Zugriff im Heimnetz ohne Portfreigabe):**
  Der Dienst `certs` holt es und prüft den Namen über DNS. Einrichtung im nächsten Abschnitt.

`APP_URL` muss exakt der Adresse im Browser entsprechen, sonst lehnt Keycloak den Login ab
(„Invalid redirect URI"). Nach einer Änderung muss der Keycloak-Container mit neuem Realm-Import laufen,
siehe Abschnitt „Fehlersuche“.

## Echtes Zertifikat von Let's Encrypt (optional)

Ein echtes Zertifikat nimmt jedem Gerät das Installieren ab: App öffnen, installieren, fertig. Der
Dienst `certs` holt es von Let's Encrypt und legt es dort ab, wo das Frontend es erwartet. Erneuert
wird es von selbst, das Frontend übernimmt das neue Zertifikat ohne Neustart. Bis das erste
Zertifikat da ist, läuft das Frontend mit dem selbst signierten weiter. Das NAS braucht dafür
Internetzugang zu Let's Encrypt, DuckDNS und Docker Hub, woher der Dienst sein Zertifikat-Werkzeug
acme.sh bezieht.

Voraussetzung ist ein Name, der auf das NAS zeigt. Hier mit DuckDNS (<https://www.duckdns.org>,
kostenlos, Anmeldung mit GitHub oder Google):

1. **Name anlegen:** „add domain“, z. B. `mein-name`. Den Token oben auf der Seite kopieren.
   Er gilt für das ganze Konto: Wer ihn hat, kann den Namen umleiten. Nur in Portainer eintragen.
2. **Name auf das Heimnetz zeigen lassen:** DuckDNS trägt von selbst die öffentliche
   Internetadresse ein. Für den Zugriff von zu Hause ohne Portfreigabe zeigt der Name auf die
   Adresse des NAS im Heimnetz. Im Browser aufrufen, die Seite antwortet mit `OK`:

   ```
   https://www.duckdns.org/update?domains=mein-name&token=<Token>&ip=192.168.1.20
   ```

   **Keinen DynDNS-Updater einrichten**, auch wenn DSM oder die FritzBox DuckDNS anbieten: Er
   würde die Heimnetzadresse wieder durch die öffentliche Internetadresse ersetzen.
3. **Router:** Die FritzBox verwirft Namen, die auf eine Adresse im Heimnetz zeigen (DNS-Rebind-
   Schutz). Unter **Heimnetz → Netzwerk → Netzwerkeinstellungen** im Abschnitt **DNS-Rebind-Schutz**
   den Namen als Ausnahme eintragen. Die Box antwortet einige Minuten mit der alten, leeren Antwort.
   Andere Router und DNS-Filter wie Pi-hole oder AdGuard Home haben vergleichbare Schutzfunktionen.
4. **Portainer:** Den aktuellen Inhalt von `infra/docker/nas/docker-compose.yml` im Stack unter
   „Editor“ einfügen; ein bestehender Stack kennt den Dienst `certs` noch nicht. Dann unter
   „Environment variables“ setzen und „Update the stack“:

   | Variable | Wert |
   |---|---|
   | `COMPOSE_PROFILES` | `acme` |
   | `CERT_DOMAIN` | `mein-name.duckdns.org` |
   | `DUCKDNS_TOKEN` | der Token |
   | `APP_URL` | `https://mein-name.duckdns.org:8443` |

   `COMPOSE_PROFILES=acme` schaltet den Dienst frei. Steht nach dem Update kein Container `certs`
   in der Liste, wertet deine Portainer-Version die Variable nicht aus: Dann beim Dienst `certs`
   die Zeile `profiles: [acme]` löschen. `APP_HOST` bleibt die NAS-Adresse.
5. **Keycloak:** `APP_URL` wirkt nur beim ersten Start. Läuft der Stack schon, in der
   Keycloak-Verwaltung unter Clients → `vacation-frontend` die neue Adresse eintragen: „Valid
   redirect URIs“, „Valid post logout redirect URIs“ und „Web origins“.
6. **Prüfen:** Nach ein bis zwei Minuten ist `https://mein-name.duckdns.org:8443` ohne
   Warnung erreichbar. Das Log von `certs` in Portainer endet mit „Running Supercronic“.

Über die IP-Adresse zeigt der Browser danach eine Warnung, weil das Zertifikat nur für den Namen
gilt. Die App ist künftig über den Namen erreichbar. Eine auf dem Handy installierte App unter der
alten Adresse entfernen und unter der neuen erneut hinzufügen.

Fehlversuche kosten Kontingent bei Let's Encrypt (fünf fehlgeschlagene Prüfungen pro Stunde und
Name). Zum Ausprobieren `ACME_CA=letsencrypt_test` setzen; dessen Zertifikate zeigen weiter eine
Warnung.

## 4. Erster Start

1. `https://<NAS>:8443` öffnen.
2. Es gibt **keine Testnutzer**. Auf der Login-Seite „Registrieren" wählen und ein Konto anlegen.
3. Die Keycloak-Verwaltung ist unter `https://<NAS>:8443/auth/admin/` erreichbar (Benutzer `KEYCLOAK_ADMIN`) –
   standardmäßig nur aus dem Heimnetz, siehe unten.

Die Anmeldung ist eine einzige Seite im Design der App: Icon, Name und Formular kommen von Keycloak
(Theme `vacation` im Keycloak-Image), die App schickt Unangemeldete direkt dorthin. Im Browser steht
deshalb die Keycloak-Adresse (`/auth/realms/vacation-planner/…`) – so sieht die App die Passwörter nie.

Die Registrierung ist offen. Wenn die App aus dem Internet erreichbar ist, schalte sie in der
Keycloak-Verwaltung ab (Realm `vacation-planner` → Realm settings → Login → „User registration" aus)
und lege Nutzer dort selbst an.

### Angemeldet bleiben

Auf der Anmeldeseite gibt es das Häkchen „Angemeldet bleiben“. Mit Häkchen bleibt ein Gerät 30 Tage ohne
Nutzung angemeldet, höchstens 90 Tage, auch wenn der Browser beendet wird. Ohne Häkchen endet die Anmeldung
nach 30 Minuten ohne Nutzung, spätestens nach 10 Stunden.

**Bestehende Installation, einmalig:** Der Realm wird nur beim ersten Start importiert. In der
Keycloak-Verwaltung unter Realm `vacation-planner` → Realm settings setzen:

1. Login → „Remember me“ einschalten.
2. Sessions → „SSO Session Idle Remember Me“ 30 Tage, „SSO Session Max Remember Me“ 90 Tage → „Save“.

Gerät verloren: Users → Konto → Sessions → „Logout all sessions“ beendet auch Anmeldungen mit Häkchen.

### Anmelden mit Fingerabdruck

Unter „Mehr“ → „Fingerabdruck“ richtet jeder Nutzer sein Gerät ein (technisch ein Passkey, geht auch mit
Gesicht oder Gerätesperre). Auf der Anmeldeseite steht dann „Mit Fingerabdruck anmelden“. Das Passwort gilt
weiter. Ein Passkey gehört zur Adresse der App: Über eine zweite Adresse, etwa die IP, funktioniert er nicht.

**Bestehende Installation, einmalig:** Das neue Keycloak-Image einspielen (Texte und Abstände der
Anmeldeseite), dann in der Keycloak-Verwaltung unter Realm `vacation-planner`:

1. Realm settings → Login → „Enable Passkeys“ einschalten.
2. Authentication → Policies → „Webauthn Passwordless Policy“: „Relying party entity name“ `Vacation Planner`,
   „Discoverable credential“ und „User verification requirement“ auf „Required“, „Avoid same authenticator
   registration“ an → „Save“.

Gerät verloren: Users → Konto → Credentials → den Passkey löschen, dazu Sessions → „Logout all sessions“.

### Keycloak-Verwaltung absichern

Das Gateway reicht die Keycloak-Verwaltung (`/auth/admin/`) und die Admin-Anmeldung (Realm `master`)
nur nach `KEYCLOAK_ADMIN_CONSOLE` durch:

- `lan` (Standard): nur Anfragen aus privaten Netzen (`10.x`, `172.16–31.x`, `192.168.x`, lokal). Aus dem
  Internet gibt es `403`.
- `off`: immer `403`. **Empfohlen, sobald ein Reverse-Proxy des NAS vor der App steht** – dann kommt jede
  Anfrage scheinbar vom NAS, also aus dem Heimnetz, und `lan` schützt nicht mehr. Zum Verwalten kurz auf `lan`
  stellen (Stack neu bereitstellen) und danach wieder auf `off`.
- `on`: ohne Einschränkung (nicht empfohlen).

## Anmeldung mit Google (optional)

Dafür ist ein OAuth-Client bei Google nötig. Das lässt sich nicht umgehen: Google leitet nur zu
Adressen weiter, die für einen dort registrierten Client eingetragen sind. Die Einrichtung ist
einmalig, kostenlos und dauert wenige Minuten.

1. **Google Cloud Console** (<https://console.cloud.google.com>): Projekt wählen oder anlegen, dann
   unter „APIs & Services“ den Zustimmungsbildschirm anlegen (in neuerer Oberfläche „Google Auth
   Platform“): App-Name und Support-E-Mail eintragen, Zielgruppe „Extern“.
2. **OAuth-Client anlegen:** unter „Clients“ bzw. „Credentials“ → „Create client“ → Typ
   „Web application“. Unter „Authorized redirect URIs“ eintragen:

   ```
   https://<NAS-Adresse>:8443/auth/realms/vacation-planner/broker/google/endpoint
   ```

   `<NAS-Adresse>:8443` ist `APP_URL` ohne `https://`. Danach **Client-ID** und **Client-Secret**
   kopieren.
3. **In Portainer eintragen:** am Stack unter „Environment variables“ `GOOGLE_CLIENT_ID` und
   `GOOGLE_CLIENT_SECRET` setzen und neu deployen.

Die beiden Variablen wirken nur, solange der Realm noch nicht existiert, also beim ersten Start.
Läuft der Stack schon, trägst du beides direkt in der Keycloak-Verwaltung ein: Identity Providers →
„Add provider“ → Google. Die Redirect-URI zeigt Keycloak dort ebenfalls an.

Solange die App bei Google auf „Testing“ steht, müssen die Google-Konten der Nutzer unter
„Audience“ → „Test users“ eingetragen sein. Für die hier angefragten Daten (Profil, E-Mail) genügt
„Publish app“, eine Prüfung durch Google ist nicht nötig.

Beim ersten Login mit Google legt Keycloak das Konto an; die E-Mail-Adresse aus dem Google-Konto
gilt als verifiziert.

## 5. Update

**Automatisch mit Watchtower:** Läuft auf dem NAS ein Watchtower-Container und steht `IMAGE_TAG` auf `latest`
(Standard), zieht er neue Images zu seiner eingestellten Zeit und startet die Container neu. Jeder Stand auf `main` hat
vorher Build, Tests und Smoke-Test bestanden. Datenbank-Migrationen laufen dabei ohne Rückfrage mit, deshalb braucht es
regelmäßige Backups (Abschnitt 6). Mit einem festen Commit-Hash in `IMAGE_TAG` gibt es keine automatischen Updates.

**Von Hand:**

1. Portainer → Stacks → `vacation-planner` → „Pull and redeploy" (Option „Re-pull images" aktivieren).
2. Datenbank-Migrationen laufen beim Start des Backends automatisch (Flyway).
3. **Bestehende Installation, einmalig:** Das Anmelde-Design der App (Theme `vacation`) wird einem Realm
   nur beim ersten Start zugewiesen. Einmalig in der Keycloak-Verwaltung setzen: Realm
   `vacation-planner` → Realm settings → Themes → Login theme `vacation`.

Images entstehen erst, wenn die CI auf `main` grün ist (Workflow „Images veröffentlichen“ startet nach
der CI). Jedes Image trägt zwei Tags: `latest` und den vollen Commit-Hash.

**Ohne automatische Updates: feste Version statt `latest`.** Setze `IMAGE_TAG` auf den Commit-Hash eines grünen
Laufs (Actions → „Images veröffentlichen“ → Lauf → Commit, voller Hash). Dann gilt:

- **Update:** `IMAGE_TAG` auf den neuen Hash ändern, „Update the stack“ (Re-pull images).
- **Zurück:** den vorherigen Hash wieder eintragen und neu bereitstellen. Achtung: Datenbank-Migrationen
  laufen nur vorwärts. Ein älteres Backend startet nicht, wenn die neuere Version das Schema schon
  geändert hat (Flyway `validate`) – vor einem Update deshalb ein Backup (Abschnitt 6).

Mit `latest` bekommt das NAS bei jedem „Pull and redeploy“ den neuesten grünen Stand.

## Sprachmodell für Nachtläufe (optional, #46)

Ohne Sprachmodell funktioniert alles; mit ihm liest die App zusätzlich Buchungsbelege, übersetzt Speisekarten (#111)
und englische Kurztexte und wählt die wichtigsten Verhaltensregeln aus. Ollama läuft als **eigener Stack**, damit der
App-Stack und seine Tests unverändert bleiben.

1. Portainer → Stacks → **Add stack** → Name `vp-ollama` → Inhalt von `infra/docker/nas/ollama-stack.yml` → Deploy.
   Beim ersten Start lädt Ollama qwen3.5:4b (~3,3 GB) ins Volume; Fortschritt in den Logs von `ollama`.
2. Stack `vacation-planner`: Ist er per **Web editor** angelegt, fehlen im gespeicherten YAML evtl. die Zeilen, die
   die Variablen ans Backend weitergeben. Dann im Editor unter `backend:` → `environment:` ergänzen:
   ```yaml
         APP_LLM_ENABLED: ${LLM_ENABLED:-false}
         APP_LLM_URL: ${LLM_URL:-http://ollama:11434}
         APP_LLM_MODEL: ${LLM_MODEL:-qwen3.5:4b}
         APP_LLM_CONTEXT: ${LLM_CONTEXT:-4096}
   ```
   Dann Environment variables:
   - `LLM_ENABLED` = `true`
   - `LLM_URL` = `http://<NAS-IP>:11434` (z. B. `http://192.168.1.35:11434`)
   - optional `LLM_MODEL` (Standard `qwen3.5:4b`)
   → **Update the stack**.
3. Speisekarten laufen nachts ab 2:15 Uhr (`APP_MENUS_CRON`). Steckbriefe, Verhaltensregeln und Packvorschläge
   entstehen, sobald jemand sie öffnet; was offen bleibt, kommt nachts ab 3:30 Uhr dran (`APP_NOTES_CRON`). Beide
   Nachtläufe enden spätestens um 6 Uhr. Im Backend-Log steht danach z. B.
   „Nachtlauf: 12 Speisekarten ausgewertet, 9 per Sprachmodell eingeordnet“.

Port 11434 ist nur im Heimnetz erreichbar, solange er im Router nicht freigegeben ist – so lassen. Ein anderes Modell:
in `ollama-stack.yml` unter `OLLAMA_PULL` eintragen, Stack aktualisieren, `LLM_MODEL` im App-Stack setzen. Vorher mit
der Nachtmessung vergleichen (Stack `vp-llm-bench` aus dem Branch `spike/llm-benchmark`, `BENCH_SUITE=nacht`;
vorher `vp-ollama` stoppen – beide nutzen Port 11434).

## 6. Backup

Zu sichern sind die Volumes:

| Volume | Inhalt |
|---|---|
| `app-db` | Reisen, Ausgaben, Packlisten |
| `kc-db` | Nutzer und Keycloak-Konfiguration |
| `gateway-certs` | Zertifikat des Gateways (selbst signiert oder von Let's Encrypt) |
| `acme-state` | Konto und Zeitplan von `certs`; geht verloren, wird beim nächsten Start neu angelegt |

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
| Anmeldeseite sieht nicht wie die App aus | Bestehender Realm: in der Keycloak-Verwaltung das Login-Theme auf `vacation` setzen (Abschnitt 5). |
| „Angemeldet bleiben“ fehlt auf der Anmeldeseite | Bestehender Realm: einmalig einschalten (Abschnitt 4, „Angemeldet bleiben“). |
| „Mit Fingerabdruck anmelden“ fehlt auf der Anmeldeseite | Bestehender Realm: einmalig einschalten (Abschnitt 4, „Anmelden mit Fingerabdruck“). |
| Backend startet nicht | Logs in Portainer prüfen. Meist falsches `DB_PASSWORD` nach nachträglicher Änderung: Das Passwort der bestehenden Datenbank ändert sich dadurch nicht. |
| Port belegt | `HTTP_PORT` und `HTTPS_PORT` anpassen. |
| Name wird zu Hause nicht gefunden, unterwegs schon | DNS-Rebind-Schutz des Routers. Den Namen als Ausnahme eintragen, siehe „Echtes Zertifikat“. |
| Kein Container `certs` nach dem Update | `COMPOSE_PROFILES=acme` fehlt am Stack oder Portainer wertet die Variable nicht aus: die Zeile `profiles: [acme]` in der Compose-Datei des Stacks löschen. |
| `certs` startet immer wieder, im Log `response=KO` | `DUCKDNS_TOKEN` falsch oder `CERT_DOMAIN` gehört nicht zu diesem DuckDNS-Konto. |
| `certs` meldet `Cannot init API` | Das NAS erreicht Let's Encrypt nicht. |
| `certs` meldet `Error checking DNS` | Das NAS erreicht die öffentlichen DNS-Dienste nicht, mit denen acme.sh die Verbreitung prüft. `ACME_DNSSLEEP=120` setzen. |
| `certs` hat Erfolg gemeldet, der Browser warnt weiter | Bis zum ersten Zertifikat läuft das Frontend mit dem selbst signierten. Eine Minute warten, Seite neu laden. |
| Zertifikat neu ausstellen (anderer Name, andere Zertifikatsstelle) | `CERT_DOMAIN` bzw. `ACME_CA` ändern und das Volume `acme-state` löschen, dann den Stack neu starten. `gateway-certs` allein zu löschen reicht nicht: `certs` stellt dann nicht neu aus. |
| „Fehler 403" beim Anlegen oder Ändern, Lesen und Anmeldung gehen | Die Compose-Datei des Stacks stammt von vor der Zeile `APP_CORS_ALLOWED_ORIGINS` beim Backend. Den aktuellen Inhalt von `infra/docker/nas/docker-compose.yml` im Editor einfügen und „Update the stack“. |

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

Das echte Zertifikat hat einen eigenen Test. Er braucht nur das Frontend-Image und außer zum Ziehen
der Images kein Internet: Eine lokale Zertifikatsstelle (Pebble) und ein Nachbau der DuckDNS-
Schnittstelle übernehmen die Rollen von Let's Encrypt und DuckDNS.

```bash
infra/docker/nas/smoke-test-acme.sh
```

Belegte Ports verschieben:
`HTTP_PORT=18095 HTTPS_PORT=18443 SMOKE_PEBBLE_PORT=25000 SMOKE_MOCK_PORT=28080 infra/docker/nas/smoke-test-acme.sh`.

## Was die CI prüft

Der Job „NAS-Stack startet (Smoke-Test)" baut die Images und führt `infra/docker/nas/smoke-test.sh`
aus. Auf `main` läuft er bei jedem Push, in PRs nur, wenn sich der Stack ändert. Schlägt er auf `main` fehl, wird
nichts veröffentlicht:

1. **Erster Start auf leeren Volumes:** Health-Endpoint, Frontend, 401 auf der API ohne Token,
   Keycloak-Issuer (auch hinter einem Reverse-Proxy), Übernahme von `APP_URL` in den Realm,
   Registrierung, Login per PKCE, Trip anlegen. Die schreibende Anfrage nennt ihre Herkunft wie
   ein Browser; sonst erkennt der Test nicht, wenn das Backend Schreib-Anfragen mit 403 ablehnt.
   Dazu einmal über eine Adresse, die nirgends als Herkunft eingetragen ist: Dann muss das Gateway
   sie dem Backend so durchreichen, dass die Anfrage als gleich-original gilt.
2. **Neustart mit erhaltenen Volumes:** Konto, Trip und Zertifikat sind noch da.
3. **Hinter einem Reverse-Proxy:** Anmeldung und API über den HTTP-Port, mit den Headern eines
   solchen Proxys.
4. **Anmeldeseite im Design der App** und, mit Platzhalter-Zugangsdaten, **„Mit Google
   anmelden“**: Button vorhanden und leitet an Google weiter, bis zur Redirect-URI. Der echte
   Login bei Google ist damit nicht geprüft.

Der Job „NAS-Stack mit echtem Zertifikat“ führt `infra/docker/nas/smoke-test-acme.sh` aus, gegen
eine lokale Zertifikatsstelle und einen Nachbau von DuckDNS:

1. **Falscher Token:** `certs` bricht mit Fehler ab, das Frontend läuft mit dem selbst signierten
   Zertifikat weiter.
2. **Korrigierter Token:** Nach dem Neustart stellt `certs` das Zertifikat aus. Der Prüfeintrag wird
   gesetzt und wieder entfernt, das Frontend liefert das Zertifikat mit vollständiger Kette.
3. **Erneuerung** über den Zeitplan des Images: neues Zertifikat, nginx lädt neu.
4. **Unvollständiges Zertifikat:** nginx behält das alte, bis Zertifikat und Schlüssel wieder
   zusammenpassen.
5. **Neustart mit erhaltenen Volumes:** dasselbe Zertifikat, keine erneute Ausstellung.

Die echten Dienste Let's Encrypt und DuckDNS sind damit nicht geprüft.

Die Images dieses Stands werden parallel dazu vom Workflow „Images veröffentlichen" nach GHCR
geschoben. Gebaut wird nur `amd64`.

## Veröffentlichung fehlgeschlagen

Ist die CI auf `main` rot, startet die Veröffentlichung gar nicht. Bei einem roten
Veröffentlichungslauf bleibt `:latest` beim letzten grünen Stand, das NAS zieht also das alte
Image weiter. Steht im Log des Backend-Jobs ein `FileNotFoundException` für
`apache-maven-…-bin.tar.gz`, hat Maven Central die Distribution nicht ausgeliefert: Das
Backend-Image lädt sie über den Wrapper (das Basisimage hat weder curl noch wget), das Dockerfile
versucht es bis zu fünfmal mit 15 Sekunden Pause. Hält der Fehler an, den Lauf unter
*Re-run failed jobs* wiederholen.
